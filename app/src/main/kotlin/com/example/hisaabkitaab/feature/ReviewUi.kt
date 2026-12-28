package com.example.hisaabkitaab.feature

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.ImeAction
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.platform.notifications.CaptureLink
import com.example.hisaabkitaab.platform.notifications.CaptureStatus
import com.example.hisaabkitaab.data.local.AccountBalance
import com.example.hisaabkitaab.data.local.CaptureDraftEntity
import com.example.hisaabkitaab.data.local.Channel
import com.example.hisaabkitaab.data.local.SameEntry
import com.example.hisaabkitaab.data.repository.DraftMatch
import com.example.hisaabkitaab.domain.capture.AlertKind
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.hisaabkitaab.data.local.CategoryEntity
import com.example.hisaabkitaab.data.local.DueItem
import com.example.hisaabkitaab.data.local.RuleEngine
import com.example.hisaabkitaab.data.local.RuleEntity
import com.example.hisaabkitaab.data.local.RuleField
import com.example.hisaabkitaab.data.local.RuleInput
import com.example.hisaabkitaab.data.local.PersonBalance
import com.example.hisaabkitaab.data.local.RuleSuggestion
import com.example.hisaabkitaab.data.local.bank
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.domain.capture.AccountPick
import com.example.hisaabkitaab.domain.capture.AccountQuestion
import com.example.hisaabkitaab.domain.capture.AccountResolver
import com.example.hisaabkitaab.domain.capture.Place
import com.example.hisaabkitaab.domain.capture.RuledAccount
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.example.hisaabkitaab.domain.capture.BankSender
import com.example.hisaabkitaab.domain.capture.BankSenders
import com.example.hisaabkitaab.domain.capture.Proof
import com.example.hisaabkitaab.domain.capture.Direction
import com.example.hisaabkitaab.domain.capture.ReviewReason
import com.example.hisaabkitaab.domain.capture.SmsSender
import com.example.hisaabkitaab.platform.notifications.CaptureSettings
import com.example.hisaabkitaab.platform.notifications.SourceApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private fun reasonText(r: ReviewReason) = when (r) {
    ReviewReason.UNVERIFIED_FORMAT -> null
    ReviewReason.SEVERAL_AMOUNTS -> R.string.why_several; ReviewReason.UNREADABLE_AMOUNT -> R.string.why_unreadable
    ReviewReason.OTHER_CURRENCY -> R.string.why_currency; ReviewReason.UNCLEAR_DIRECTION -> R.string.why_direction
    ReviewReason.REFUND_OR_REVERSAL -> R.string.why_refund; ReviewReason.POSSIBLE_DUPLICATE -> R.string.why_duplicate
    ReviewReason.UNCLEAR_DATE -> R.string.why_date; ReviewReason.SOURCES_DISAGREE -> R.string.why_disagree; ReviewReason.IGNORED_BEFORE -> R.string.why_ignored_before
}

/** What can be done with an alert. */
class ReviewActions(
    val review: (CaptureDraftEntity) -> Unit,
    val split: (CaptureDraftEntity, DueItem?) -> Unit, val splitRecorded: (CaptureDraftEntity, String) -> Unit,
    val openCapture: () -> Unit, val ignore: (CaptureDraftEntity) -> Unit, val settle: (CaptureDraftEntity, PersonBalance) -> Unit, val due: (CaptureDraftEntity, DueItem) -> Unit,
    val link: (CaptureDraftEntity, SameEntry) -> Unit, val merge: (CaptureDraftEntity, CaptureDraftEntity) -> Unit, val pair: (CaptureDraftEntity, CaptureDraftEntity) -> Unit, /** The entry it undoes, when that is known. */ val refund: (CaptureDraftEntity, String?) -> Unit, val cancelOut: (CaptureDraftEntity, CaptureDraftEntity) -> Unit,
    val cash: (CaptureDraftEntity) -> Unit, /** Records a clear alert as shown. */ val record: (CaptureDraftEntity, String, String) -> Unit, val card: (CaptureDraftEntity, String) -> Unit, val manual: () -> Unit, val balance: (ReportedBalance) -> Unit, val paste: () -> Unit, /** Opens the form for an account at this bank. */ val addAccount: (String) -> Unit,
)

@Composable
fun ReviewScreen(vm: LedgerViewModel, capture: CaptureSettings, drafts: List<CaptureDraftEntity>, accounts: List<AccountBalance>, rules: List<RuleEntity>, categories: List<CategoryEntity>, people: List<PersonBalance>, due: List<DueItem>, hidden: Boolean, onHiddenSeen: () -> Unit, act: ReviewActions) {
    val matches by vm.matches.collectAsStateWithLifecycle()
    val reported by vm.reported.collectAsStateWithLifecycle()
    val last by vm.lastBankAlert.collectAsStateWithLifecycle(initialValue = null)
    val enabled by capture.enabled.collectAsStateWithLifecycle()
    val packages by capture.packages.collectAsStateWithLifecycle()
    val senders by capture.senders.collectAsStateWithLifecycle()
    val link by CaptureLink.state.collectAsStateWithLifecycle()
    var access by remember { mutableStateOf(capture.hasAccess()) }
    LifecycleResumeEffect(capture) { access = capture.hasAccess(); onPauseOrDispose { } }
    val status = CaptureLink.status(enabled, access, packages.isNotEmpty() || senders.isNotEmpty(), link)
    val waiting = drafts.filter { it.kind != AlertKind.BALANCE }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "capture-status") {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.capture), style = MaterialTheme.typography.titleSmall)
                    Text(statusText(status), style = MaterialTheme.typography.bodyMedium)
                    Text(last?.let {
                        val date = Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
                        stringResource(R.string.review_last_alert, date.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)))
                    } ?: stringResource(R.string.review_no_alerts_received), style = MaterialTheme.typography.bodySmall)
                    if (status != CaptureStatus.ON) {
                        TextButton(act.openCapture) { Text(stringResource(R.string.review_capture_settings)) }
                    }
                }
            }
        }
        if (hidden) item(key = "hidden") { Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest)) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.VisibilityOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant); Column { Text(stringResource(R.string.hidden_title), style = MaterialTheme.typography.titleMedium); Text(stringResource(R.string.hidden_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilledTonalButton({ act.paste() }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.paste_it)) }; TextButton(onHiddenSeen, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.dismiss)) } } } } }
        if (waiting.isEmpty() && reported.isEmpty() && !hidden) item(key = "empty") { Empty(stringResource(if (status == CaptureStatus.ON) R.string.review_empty else R.string.review_empty_capture_off), balanced = true) }
        items(waiting, key = { it.id }) { d -> AlertCard(d, matches[d.id] ?: DraftMatch(), accounts, rules, categories, people, due, act) }
        if (reported.isNotEmpty()) item(key = "reported") { SectionTitle(stringResource(R.string.balances_reported)) }
        items(reported, key = { "b" + it.draft.id }) { r -> ReportedCard(vm, r, accounts, act.balance) }
        item(key = "paste") { FilledTonalButton(act.paste, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Icon(Icons.Outlined.ContentPaste, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.paste_alert)) } }
        item(key = "manual") { TextButton(act.manual, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Icon(Icons.Outlined.Edit, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.add_by_hand)) } }
    }
}

/** The account and category an alert is suggested for. The card, the form and the one-tap button all use this. */
class Suggested(val pick: AccountPick, val categoryId: String?, val rule: RuleSuggestion)
fun suggest(d: CaptureDraftEntity, m: DraftMatch, accounts: List<AccountBalance>, rules: List<RuleEntity>, credit: Boolean? = d.direction?.let { it == Direction.CREDIT }): Suggested {
    val s = if (d.direction == null) RuleSuggestion() else RuleEngine.suggest(rules, RuleInput(d.merchant, credit == true, d.amountMinor, d.accountHint, d.source))
    val rule = s[RuleField.ACCOUNT]?.let { id -> RuledAccount(id, s.by[RuleField.ACCOUNT]?.let { it.accountHint != null || it.source != null } == true) }
    return Suggested(AccountResolver.resolve(d.bank, credit, d.accountHint, accounts.map { Place(it.id, it.name, it.kind, it.archived, it.masked) }, m.usualAccount, rule), s[RuleField.CATEGORY] ?: m.usualCategory, s)
}

/** A person's name as people write it. Banks send it in capitals. Shops keep theirs, because "PSO" is not "Pso". */
fun CaptureDraftEntity.party(): String? = merchant?.let { n -> if ((direction == Direction.CREDIT || kind == AlertKind.TRANSFER) && n == n.uppercase()) n.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar(Char::uppercase) } else n }

/** Who is speaking: the bank when it is certain, else the app that posted it, else only that it was a bank message. */
@Composable
private fun sourceName(d: CaptureDraftEntity): String { val context = LocalContext.current
    return d.bank?.name ?: if (d.channel == Channel.NOTIFICATION) produceState<String?>(null, d.source) { value = withContext(Dispatchers.IO) { AppFaces.label(context, d.source) } }.value ?: stringResource(R.string.unknown_source) else stringResource(R.string.unknown_source) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertCard(d: CaptureDraftEntity, m: DraftMatch, accounts: List<AccountBalance>, rules: List<RuleEntity>, categories: List<CategoryEntity>, people: List<PersonBalance>, due: List<DueItem>, act: ReviewActions) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant; val accents = LocalAccents.current
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            val name = sourceName(d)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SourceIcon(d.bank, d.source.takeIf { d.channel == Channel.NOTIFICATION })
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(if (d.channel != Channel.SHARED && m.also.any { it != Channel.SHARED }) R.string.from_both else channelName(d.channel)), style = MaterialTheme.typography.bodyMedium, color = soft)
                }
                Text(alertTime(d), Modifier.widthIn(max = 120.dp), style = MaterialTheme.typography.bodyMedium, color = soft, textAlign = TextAlign.End)
            }
            val amount = d.amountMinor?.let { money(it) }; val credit = d.direction == Direction.CREDIT
            val what = when (d.kind) { AlertKind.ATM -> if (credit) R.string.alert_cash_in else R.string.alert_atm; AlertKind.SALARY -> R.string.alert_salary; AlertKind.REFUND -> R.string.alert_refund; AlertKind.FEE -> R.string.alert_fee; AlertKind.CARD_BILL -> R.string.alert_card_bill; AlertKind.BROKER -> R.string.alert_broker; else -> null }
            Text(if (amount == null) stringResource(R.string.amount_unknown) else if (d.direction == null) amount else stringResource(if (credit) R.string.received_amount else R.string.paid_amount, amount),
                style = MaterialTheme.typography.titleLarge.merge(Tabular), fontWeight = FontWeight.SemiBold, color = if (d.direction == null) MaterialTheme.colorScheme.onSurface else if (credit) accents.income else accents.spending)
            val party = d.party()?.let { stringResource(if (credit) R.string.party_from else if (d.kind == AlertKind.TRANSFER) R.string.party_to else R.string.party_at, it) }
            listOfNotNull(party, what?.let { stringResource(it) } ?: if (d.direction == null) stringResource(R.string.movement_detected) else null).takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(" · "), style = MaterialTheme.typography.bodyLarge) }

            val s = remember(rules, d, m, accounts) { suggest(d, m, accounts, rules) }; val account = accounts.find { it.id == s.pick.accountId }; val category = categories.find { it.id == s.categoryId } ?: d.direction?.let { x -> categories.find { it.id == usualOther(x == Direction.CREDIT, categories) } }
            if (account != null) Text(stringResource(if (credit) R.string.goes_into else R.string.comes_from, account.name) + (d.accountHint?.let { " ••$it" } ?: ""), style = MaterialTheme.typography.bodyMedium, color = soft)
            else if (d.direction != null) Text(d.bank?.let { stringResource(if (s.pick.question == AccountQuestion.NONE) R.string.no_bank_account else R.string.which_bank_account, it.name) } ?: stringResource(R.string.which_account), style = MaterialTheme.typography.bodyMedium, color = soft)
            if (s.categoryId != null && category != null) Text(stringResource(R.string.suggested_category, category.name), style = MaterialTheme.typography.bodyMedium, color = soft)
            WhySuggested(s.rule, setOf(RuleField.CATEGORY) + if (s.pick.accountId != null && s.pick.accountId == s.rule[RuleField.ACCOUNT]) setOf(RuleField.ACCOUNT) else emptySet())
            d.feeMinor?.let { Text(stringResource(R.string.fee_noted, money(it)), style = MaterialTheme.typography.bodyMedium) }
            d.balanceMinor?.let { b -> Text(stringResource(balanceName(d.balanceType), money(b)), style = MaterialTheme.typography.bodyMedium) }
            d.reasons.split(',').mapNotNull { n -> ReviewReason.entries.find { it.name == n } }.filter { it != ReviewReason.POSSIBLE_DUPLICATE || m.twin == null && m.entries.isEmpty() }.mapNotNull(::reasonText)
                .forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }

            val reasons = d.reasons.split(',')
            // Everything is known and nothing else could be meant, so one tap is enough. It is still the user who taps.
            val clear = m.undoes == null && account != null && category != null && d.amountMinor != null && d.direction != null && d.feeMinor == null && m.twin == null && m.entries.isEmpty() && m.pair == null && reasons.all { it == ReviewReason.UNVERIFIED_FORMAT.name || it.isEmpty() }
                && d.kind in setOf(AlertKind.PAYMENT, AlertKind.SALARY, AlertKind.FEE, AlertKind.TRANSFER) && (d.direction == Direction.DEBIT || account.kind.isLiquid)

            // Each of these is only offered. An equal amount is a hint, and the user says whether it is the same payment.
            @Composable fun offer(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Outlined.Link, onClick: () -> Unit) = FilledTonalButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(10.dp)); Text(text, Modifier.weight(1f)) }
            m.twin?.let { t -> offer(stringResource(R.string.same_alert, t.bank?.name ?: stringResource(channelName(t.channel)), alertTime(t))) { act.merge(d, t) } }
            m.entries.take(2).forEach { e ->
                val title = e.title.ifBlank { e.accountName }
                offer(stringResource(R.string.alert_recorded, title, dayLabel(e.epochDay))) { act.link(d, e) }
                if (d.canSplit && e.expense) {
                    TextButton({ act.splitRecorded(d, e.id) }) { Text(stringResource(R.string.split_recorded, title)) }
                }
            }
            m.pair?.let { p -> if (d.direction == Direction.DEBIT || m.twin == null) offer(stringResource(R.string.own_transfer, alertTime(p)), Icons.Outlined.SwapHoriz) { if (d.direction == Direction.DEBIT) act.pair(d, p) else act.pair(p, d) } }
            if (d.kind == AlertKind.ATM && d.direction == Direction.CREDIT && accounts.any { it.kind == com.example.hisaabkitaab.domain.ledger.AccountKind.CASH }) offer(stringResource(R.string.cash_paid_in), Icons.Outlined.LocalAtm) { act.cash(d) }
            if (d.kind == AlertKind.ATM && d.direction != Direction.CREDIT && accounts.any { it.kind == com.example.hisaabkitaab.domain.ledger.AccountKind.CASH }) offer(stringResource(R.string.atm_to_cash), Icons.Outlined.LocalAtm) { act.cash(d) }
            if (d.kind == AlertKind.CARD_BILL) accounts.filter { it.kind == com.example.hisaabkitaab.domain.ledger.AccountKind.CREDIT_CARD }.take(2).forEach { c -> offer(stringResource(R.string.card_paid, c.name), Icons.Outlined.CreditCard) { act.card(d, c.id) } }
            m.undoes?.let { p -> offer(stringResource(R.string.taken_back, p.merchant ?: money(p.amountMinor!!)), Icons.Outlined.DoneAll) { act.cancelOut(d, p) } }
            if (d.kind == AlertKind.REFUND && d.direction != Direction.DEBIT && m.undoes == null) offer(stringResource(if (m.undoesEntry != null) R.string.refund_that else R.string.find_purchase), Icons.Outlined.Search) { act.refund(d, m.undoesEntry) }
            people.filter { d.amountMinor != null && (if (d.direction == Direction.CREDIT) it.owesMe else if (d.direction == Direction.DEBIT) it.iOwe else 0L) == d.amountMinor }.take(2).forEach { p ->
                offer(stringResource(if (d.direction == Direction.CREDIT) R.string.maybe_from else R.string.maybe_to, p.name)) { act.settle(d, p) } }
            due.filter { x -> x.item.amountMinor == d.amountMinor && Math.abs(x.dueDay - d.epochDay) <= 10 && d.direction == (if (x.item.income) Direction.CREDIT else Direction.DEBIT) }.take(2).forEach { x ->
                offer(stringResource(R.string.maybe_due, x.item.title)) { act.due(d, x) }
                if (d.canSplit && !x.item.income && m.entries.isEmpty() && m.twin == null) {
                    TextButton({ act.split(d, x) }) { Text(stringResource(R.string.split_due, x.item.title)) }
                }
            }
            if (s.pick.question == AccountQuestion.NONE) d.bank?.let { b -> offer(stringResource(R.string.add_bank_account, b.name), Icons.Outlined.Add) { act.addAccount(b.name) } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ act.review(d) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.review)) }
                if (clear) { var sent by remember { mutableStateOf(false) }
                    FilledTonalButton({ sent = true; act.record(d, account!!.id, category!!.id) }, Modifier.heightIn(min = 48.dp), enabled = !sent) { Text(stringResource(R.string.record_it)) } }
                if (d.canSplit && m.entries.isEmpty() && m.twin == null) {
                    TextButton({ act.split(d, null) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.split_bill)) }
                }
                TextButton({ act.ignore(d) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.ignore)) }
            }
        }
    }
}

internal val CaptureDraftEntity.canSplit: Boolean
    get() = direction == Direction.DEBIT && amountMinor != null &&
        kind !in setOf(AlertKind.ATM, AlertKind.CARD_BILL, AlertKind.BALANCE, AlertKind.REFUND, AlertKind.BROKER)

internal fun channelName(c: Channel) = when (c) { Channel.NOTIFICATION -> R.string.from_notification; Channel.SMS -> R.string.from_sms; Channel.SHARED -> R.string.from_shared }

/** The moment the message gives, else the day. A shared message says nothing about when it was sent. */
@Composable
internal fun alertTime(d: CaptureDraftEntity): String = d.occurredAt?.let { (if (d.epochDay == java.time.LocalDate.now().toEpochDay()) "" else dayLabel(d.epochDay) + ", ") + Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) } ?: dayLabel(d.epochDay)

/** Two alerts, one movement between the user's own accounts: neither income nor spending. */
@Composable
fun OwnTransferDialog(vm: LedgerViewModel, out: CaptureDraftEntity, into: CaptureDraftEntity, accounts: List<AccountBalance>, rules: List<RuleEntity>, close: () -> Unit, saved: (String) -> Unit) {
    val m = vm.matches.collectAsStateWithLifecycle().value
    var from by rememberSaveable { mutableStateOf(suggest(out, m[out.id] ?: DraftMatch(), accounts, rules).pick.accountId) }
    var to by rememberSaveable { mutableStateOf(suggest(into, m[into.id] ?: DraftMatch(), accounts, rules).pick.accountId) }
    var error by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    val fee = (out.amountMinor!! - into.amountMinor!!).takeIf { it > 0 } ?: out.feeMinor ?: 0
    AlertDialog(close, { TextButton({ saving = true; vm.confirmTransfer(out.id, into.id, from!!, to!!) { r -> saving = false; if (r is com.example.hisaabkitaab.data.repository.CommandResult.Success) saved(r.entryId) else error = failure(r) } }, enabled = !saving && from != null && to != null && from != to) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.own_transfer_title)) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(money(into.amountMinor), style = MaterialTheme.typography.titleLarge.merge(Tabular))
                Text(stringResource(R.string.own_transfer_help)); if (fee > 0) Text(stringResource(R.string.fee_value, money(fee)))
                Picker(stringResource(R.string.from_account), accounts, accounts.find { it.id == from }, { it.name + (out.accountHint?.takeIf { _ -> it.id == from }?.let { h -> " ••$h" } ?: "") }, false) { from = it.id }
                Picker(stringResource(R.string.to_account), accounts.filter { it.id != from }, accounts.find { it.id == to }, { it.name }, false) { to = it.id }
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        })
}

@Composable
fun PasteDialog(initial: String, close: () -> Unit, submit: (String) -> Unit) {
    var text by remember(initial) { mutableStateOf(initial.take(4000)) }
    AlertDialog(close, { TextButton({ submit(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.read_alert)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.paste_alert)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(stringResource(R.string.paste_help)); OutlinedTextField(text, { text = it.take(4000) }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8) } })
}
