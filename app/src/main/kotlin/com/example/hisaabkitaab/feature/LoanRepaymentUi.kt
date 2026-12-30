package com.example.hisaabkitaab.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.people.Loan
import com.example.hisaabkitaab.platform.notifications.ReviewNotifier
import java.time.LocalDate
import java.util.UUID

@Composable
internal fun LoanPaymentPanel(vm: LedgerViewModel, person: PersonBalance, loan: Loan, mine: Boolean) {
    val debtId = if (mine) person.receivableId else person.payableId
    val records by remember(debtId) { vm.repaymentAccounts(debtId) }.collectAsStateWithLifecycle(null)
    val accounts = records?.associateBy { it.id }.orEmpty()
    var linking by rememberSaveable(loan.id) { mutableStateOf<Boolean?>(null) }
    Text(person.name, style = MaterialTheme.typography.titleMedium)
    LabelledAmount(stringResource(if (mine) R.string.loan_lent_total else R.string.loan_borrowed_total), money(loan.amount))
    val paid = loan.history.filter { it.id in accounts }.sumOf { -it.change }
    if (records != null) {
        LabelledAmount(stringResource(if (mine) R.string.loan_received else R.string.loan_repaid), money(paid))
        val waived = loan.amount - loan.left - paid
        if (waived > 0) LabelledAmount(stringResource(R.string.loan_waived), money(waived))
    }
    if (loan.left == 0L) Text(stringResource(R.string.settled), color = LocalAccents.current.income, fontWeight = FontWeight.Bold)
    else LabelledAmount(stringResource(R.string.loan_remaining), money(loan.left), MaterialTheme.typography.titleMedium)
    if (loan.history.isNotEmpty() && records != null) {
        HorizontalDivider()
        Text(stringResource(R.string.loan_history), style = MaterialTheme.typography.labelLarge)
        loan.history.forEach { payment ->
            val record = accounts[payment.id]
            val detail = record?.accountName ?: stringResource(R.string.loan_waived)
            val linked = if (record?.linked == true) " · " + stringResource(R.string.linked) else ""
            LabelledAmount(shortDate(payment.day.toEpochDay()) + " · " + detail + linked,
                money(-payment.change), MaterialTheme.typography.bodySmall)
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (loan.left > 0) FilledTonalButton({ linking = false }) { Text(stringResource(R.string.loan_record)) }
        if (loan.left > 0 || loan.history.any { accounts[it.id]?.linked == false }) {
            TextButton({ linking = true }, enabled = records != null) { Text(stringResource(R.string.split_link_alert)) }
        }
    }
    linking?.let { alert ->
        LoanPaymentDialog(vm, person, loan, mine, accounts, alert) { linking = null }
    }
}

@Composable
private fun LoanPaymentDialog(vm: LedgerViewModel, person: PersonBalance, loan: Loan, mine: Boolean,
    history: Map<String, RepaymentAccount>, linking: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val overview by vm.overview.collectAsStateWithLifecycle()
    val accounts = overview?.accounts.orEmpty().filter { !it.archived && it.kind.isLiquid }
    val drafts by vm.drafts.collectAsStateWithLifecycle()
    val matches by vm.matches.collectAsStateWithLifecycle()
    val manual = loan.history.filter { history[it.id]?.linked == false }
    val options = drafts.orEmpty().filter { d ->
        val amount = d.loanAmount(mine) ?: return@filter false
        d.epochDay >= loan.day.toEpochDay() && matches[d.id]?.twin == null &&
            (amount <= loan.left || manual.any { -it.change == amount })
    }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var choice by rememberSaveable { mutableStateOf<String?>(null) }
    var account by rememberSaveable { mutableStateOf(accounts.singleOrNull()?.id) }
    val hidden = LocalHideAmounts.current
    var text by rememberSaveable { mutableStateOf(if (hidden) "" else Money.toInput(loan.left)) }
    var day by rememberSaveable { mutableLongStateOf(maxOf(LocalDate.now(), loan.day).toEpochDay()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val key = rememberSaveable { UUID.randomUUID().toString() }
    val draft = options.find { it.id == selected }
    val amount = if (linking) draft?.loanAmount(mine) else (Money.parse(text) as? Money.ParseResult.Ok)?.minor
    val candidates = manual.filter { -it.change == amount && linking }
    val existing = candidates.find { it.id == choice }
    val destination = history[existing?.id]?.accountId ?: accounts.find { it.id == account }?.id
    val within = amount != null && amount in 1..loan.left
    val ready = existing != null || (within && (candidates.isEmpty() || choice == "new"))
    val leave = guardEdits(close, selected, choice, account, text, day)
    AlertDialog(onDismissRequest = { if (!saving) leave() },
        title = { Text(stringResource(if (linking) R.string.split_link_alert else R.string.loan_record)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(person.name, fontWeight = FontWeight.SemiBold)
                LabelledAmount(stringResource(R.string.loan_remaining), money(loan.left))
                if (linking) {
                    if (options.isEmpty()) Text(stringResource(R.string.loan_no_alert))
                    else Picker(stringResource(if (mine) R.string.split_choose_alert else R.string.loan_outgoing),
                        options, draft, { d -> listOfNotNull(d.party(), d.bank?.name, d.accountHint,
                            money(d.loanAmount(mine)!!), shortDate(d.epochDay)).joinToString(" · ") }, false) { d ->
                        selected = d.id
                        choice = null
                        account = matches[d.id]?.usualAccount?.takeIf { id -> accounts.any { it.id == id } } ?: accounts.singleOrNull()?.id
                        error = null
                    }
                    if (candidates.isNotEmpty()) {
                        Text(stringResource(R.string.loan_match))
                        val ids = candidates.map { it.id } + if (within) listOf("new") else emptyList()
                        Picker(stringResource(R.string.split_repayment_to_use), ids, choice, { id ->
                            if (id == "new") stringResource(R.string.split_new_repayment)
                            else candidates.first { it.id == id }.let { shortDate(it.day.toEpochDay()) + " · " + history[id]?.accountName }
                        }, false) { choice = it; error = null }
                    }
                } else {
                    OutlinedTextField(text, { text = it.amountInput(); error = null }, Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.amount)) }, visualTransformation = AmountGrouping,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, isError = text.isNotEmpty() && !within)
                    if (!within && text.isNotEmpty()) Text(amountProblem(text) ?: stringResource(R.string.loan_limit), color = MaterialTheme.colorScheme.error)
                    else if (within) LabelledAmount(stringResource(R.string.loan_after), money(loan.left - amount!!))
                    TextButton({ text = Money.toInput(loan.left) }) { Text(stringResource(R.string.loan_full)) }
                    DateButton(stringResource(R.string.date_value, shortDate(day)), day, min = loan.day.toEpochDay()) { day = it }
                }
                if (existing != null) Text(stringResource(R.string.split_alert_existing))
                else if (!linking || draft != null && (candidates.isEmpty() || choice == "new")) {
                    Picker(stringResource(if (mine) R.string.received_in else R.string.paid_from), accounts,
                        accounts.find { it.id == account }, { it.name }, false) { account = it.id; error = null }
                }
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({
                if (destination != null && amount != null) {
                    saving = true
                    vm.repayLoan(LoanRepaymentRequest(person.id, loan.id, mine, destination, amount,
                        LocalDate.ofEpochDay(draft?.epochDay ?: day), key, draft?.id, existing?.id)) { result ->
                        saving = false
                        if (result is CommandResult.Success) {
                            draft?.let { ReviewNotifier.cancel(context, it.id) }
                            close()
                        } else error = failure(result)
                    }
                }
            }, enabled = !saving && ready && destination != null) {
                Text(stringResource(if (linking) R.string.split_link_alert else R.string.save))
            }
        }, dismissButton = { TextButton(leave, enabled = !saving) { Text(stringResource(R.string.cancel)) } })
}
