package com.example.hisaabkitaab.feature

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.capture.*
import com.example.hisaabkitaab.domain.ledger.AccountKind
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** What the app fills in from an alert. All of it can be changed before anything is recorded. */
object AlertDefaults {
    /** The user's account an alert is about: one they confirmed before, or the only one named after that bank. */
    fun account(d: CaptureDraftEntity, accounts: List<AccountBalance>, rules: List<RuleEntity>): String? {
        val open = accounts.filter { !it.archived }
        val learned = RuleEngine.suggest(rules, RuleInput(d.merchant, d.direction == Direction.CREDIT, d.amountMinor, d.accountHint, d.source))[RuleField.ACCOUNT]
        if (learned != null) return learned.takeIf { id -> open.any { it.id == id } }
        val bank = Banks.byId(d.bank) ?: return null
        return open.filter { it.kind != AccountKind.CASH && bank.words.containsMatchIn(it.name) }.singleOrNull()?.id
    }
    private fun cash(accounts: List<AccountBalance>) = accounts.filter { !it.archived && it.kind == AccountKind.CASH }.singleOrNull()?.id

    /** Cash from a machine or over the counter, and paying a card, move the user's own money. They are neither spending nor income. */
    fun isOwnMove(d: CaptureDraftEntity) = d.kind == AlertKind.ATM && d.direction == Direction.DEBIT || d.kind == AlertKind.DEPOSIT && d.direction == Direction.CREDIT || d.kind == AlertKind.CARD_BILL && d.direction == Direction.DEBIT
    fun from(d: CaptureDraftEntity, transfer: Boolean, accounts: List<AccountBalance>, rules: List<RuleEntity>) = if (transfer && d.direction == Direction.CREDIT) cash(accounts).takeIf { d.kind == AlertKind.DEPOSIT } else account(d, accounts, rules)
    /** [pair] is the alert about the same money arriving. */
    fun to(d: CaptureDraftEntity, pair: CaptureDraftEntity?, accounts: List<AccountBalance>, rules: List<RuleEntity>) = when {
        pair != null -> account(pair, accounts, rules); d.direction == Direction.CREDIT -> account(d, accounts, rules); d.kind == AlertKind.ATM -> cash(accounts)
        d.kind == AlertKind.CARD_BILL -> accounts.filter { !it.archived && it.kind == AccountKind.CREDIT_CARD }.singleOrNull()?.id; else -> null }
    fun category(d: CaptureDraftEntity) = Purpose.category(d.kind, d.merchant, d.direction == Direction.CREDIT)

    /** The two waiting alerts about one move between the user's own accounts, money out first. Null when more than one could fit. */
    fun ownMove(d: CaptureDraftEntity, all: List<CaptureDraftEntity>): Pair<CaptureDraftEntity, CaptureDraftEntity>? {
        if (d.amountMinor == null || d.direction == null) return null
        fun halves(x: CaptureDraftEntity) = all.filter { it.direction != null && it.direction != x.direction && it.amountMinor == x.amountMinor && Math.abs((it.occurredAt ?: it.receivedAt) - (x.occurredAt ?: x.receivedAt)) < 900_000 }
        val other = halves(d).singleOrNull()?.takeIf { halves(it).size == 1 } ?: return null
        return if (d.direction == Direction.DEBIT) d to other else other to d
    }
}

private fun kindText(k: AlertKind) = when (k) {
    AlertKind.PAYMENT -> null; AlertKind.PURCHASE -> R.string.kind_purchase; AlertKind.TRANSFER -> R.string.kind_transfer; AlertKind.ATM -> R.string.kind_atm; AlertKind.BILL -> R.string.kind_bill
    AlertKind.TOPUP -> R.string.kind_topup; AlertKind.SALARY -> R.string.kind_salary; AlertKind.PROFIT -> R.string.kind_profit; AlertKind.DEPOSIT -> R.string.kind_deposit; AlertKind.REFUND -> R.string.kind_refund
    AlertKind.FEE -> R.string.kind_fee; AlertKind.LOAN -> R.string.kind_loan; AlertKind.CARD_BILL -> R.string.kind_card_bill
}
private fun place(bank: String?, hint: String?) = listOfNotNull(Banks.byId(bank)?.name, hint?.let { "($it)" }).joinToString(" ").ifEmpty { null }
@Composable private fun how(d: CaptureDraftEntity) = listOfNotNull(kindText(d.kind)?.let { stringResource(it) }, d.via?.takeIf { d.kind != AlertKind.ATM }).joinToString(", ").ifEmpty { null }

/** A line for the notes of the entry, so where the money went is not lost with the alert. */
@Composable fun alertNote(d: CaptureDraftEntity): String = listOfNotNull(how(d), place(d.partyBank, d.partyHint)?.let { stringResource(if (d.direction == Direction.CREDIT) R.string.note_from else R.string.note_to, it) },
    d.feeMinor?.let { stringResource(R.string.note_fee, money(it)) }).joinToString(" · ")

@Composable private fun Row2(label: Int, value: String) = Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, Arrangement.spacedBy(12.dp)) {
    Text(stringResource(label), Modifier.width(92.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
}

/** Everything the message said, one fact to a line. A fact that was not found is left out. */
@Composable fun AlertFacts(d: CaptureDraftEntity) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val credit = d.direction == Direction.CREDIT
    listOfNotNull(d.merchant, place(d.partyBank, d.partyHint)).joinToString(", ").ifEmpty { null }?.let { Row2(if (credit) R.string.fact_from else R.string.fact_to, it) }
    place(d.bank, d.accountHint)?.let { Row2(if (credit) R.string.fact_into else R.string.fact_paid_from, it) }
    how(d)?.let { Row2(R.string.fact_how, it) }
    d.feeMinor?.let { Row2(R.string.fact_fee, money(it)) }
    val zone = ZoneId.systemDefault()
    Row2(R.string.fact_when, d.occurredAt?.let { Instant.ofEpochMilli(it).atZone(zone).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)) }
        ?: shortDate(d.epochDay).takeIf { Instant.ofEpochMilli(d.receivedAt).atZone(zone).toLocalDate().toEpochDay() != d.epochDay } ?: Instant.ofEpochMilli(d.receivedAt).atZone(zone).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)))
    d.balanceMinor?.let { Row2(R.string.fact_balance, money(it)) }
}
