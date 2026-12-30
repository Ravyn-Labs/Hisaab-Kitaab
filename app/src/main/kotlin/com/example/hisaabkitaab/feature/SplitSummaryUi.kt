package com.example.hisaabkitaab.feature

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.data.local.AccountBalance
import com.example.hisaabkitaab.data.local.CaptureDraftEntity
import com.example.hisaabkitaab.data.local.SameEntry
import com.example.hisaabkitaab.data.local.bank
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.data.repository.DraftMatch
import com.example.hisaabkitaab.data.repository.SplitPayment
import com.example.hisaabkitaab.data.repository.SplitRepaymentRequest
import com.example.hisaabkitaab.data.repository.SplitShare
import com.example.hisaabkitaab.data.repository.splitRepaymentMinor
import com.example.hisaabkitaab.platform.notifications.ReviewNotifier
import java.time.LocalDate
import java.util.UUID

internal fun shareFile(context: Context, file: ShareFile): Boolean = try {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = file.mime
        putExtra(Intent.EXTRA_STREAM, file.uri)
        clipData = ClipData.newRawUri(context.getString(file.label), file.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
    true
} catch (_: android.content.ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SplitSummarySheet(
    vm: LedgerViewModel, data: DataViewModel, id: String, accounts: List<AccountBalance>,
    drafts: List<CaptureDraftEntity>, close: () -> Unit, edit: (SplitPayment) -> Unit,
) {
    var revision by remember(id) { mutableIntStateOf(0) }
    var settling by remember(id) { mutableStateOf<SplitShare?>(null) }
    var useAlert by remember(id) { mutableStateOf(false) }
    var loaded by remember(id) { mutableStateOf(false) }
    val payment by produceState<SplitPayment?>(null, id, revision) {
        value = vm.splitPayment(id)?.takeIf { it.isSplit }
        loaded = true
    }
    val context = LocalContext.current
    val busy by data.busy.collectAsStateWithLifecycle()
    val image by data.splitImage.collectAsStateWithLifecycle()
    var shareFailed by remember(id) { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(CreateDocument("image/png")) { uri ->
        if (uri != null) data.saveSplitImage(context.applicationContext, id, uri)
    }

    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.staysInside().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.split_view), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                TextButton(close) { Text(stringResource(R.string.close)) }
            }
            val bill = payment
            if (!loaded) {
                Loading()
            } else if (bill == null) {
                Text(stringResource(R.string.err_split_unavailable))
            } else {
                if (bill.title.isNotBlank()) Text(bill.title, style = MaterialTheme.typography.titleLarge)
                Text(dayLabel(bill.day.toEpochDay()), color = MaterialTheme.colorScheme.onSurfaceVariant)
                LabelledAmount(stringResource(R.string.total_bill), money(bill.total))
                HorizontalDivider()
                LabelledAmount(stringResource(R.string.split_you), money(bill.ownShare))
                bill.shares.forEach { share ->
                    Column {
                        LabelledAmount(share.name, money(share.originalMinor))
                        val status = when {
                            share.remaining == 0L -> stringResource(R.string.paid)
                            share.paidMinor == 0L -> stringResource(R.string.split_share_remaining, money(share.remaining))
                            else -> stringResource(R.string.split_share_partly_paid, money(share.paidMinor), money(share.remaining))
                        }
                        Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (share.remaining > 0) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton({ settling = share; useAlert = false }) { Text(stringResource(R.string.split_mark_paid)) }
                                TextButton({ settling = share; useAlert = true }) { Text(stringResource(R.string.split_link_alert)) }
                            }
                        }
                    }
                }
                if (bill.shares.isEmpty()) Text(stringResource(R.string.split_add_later_help))
                OutlinedButton({ edit(bill) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(if (bill.people.isEmpty()) R.string.split_add_people else R.string.split_edit_people))
                }
                Button({
                    shareFailed = false
                    if (Build.VERSION.SDK_INT >= 29) data.saveSplitImage(context.applicationContext, id)
                    else pick.launch("hisaab-kitaab-split-${bill.day}.png")
                }, Modifier.fillMaxWidth(), enabled = !busy) {
                    Text(stringResource(if (Build.VERSION.SDK_INT >= 29) R.string.split_save_gallery else R.string.split_save_image))
                }
                image?.takeIf { it.entryId == id }?.let { result ->
                    if (result.file == null) Text(stringResource(R.string.err_file), color = MaterialTheme.colorScheme.error)
                    else {
                        Text(stringResource(R.string.split_image_saved))
                        TextButton({ shareFailed = !shareFile(context, result.file) }) { Text(stringResource(R.string.split_share_image)) }
                    }
                }
                if (shareFailed) Text(stringResource(R.string.err_share_file), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    val bill = payment
    val share = settling
    if (bill != null && share != null) {
        SplitRepaymentDialog(vm, bill, share, accounts.filter { it.kind.isLiquid }, drafts, useAlert, { settling = null }) {
            settling = null
            revision++
        }
    }
}

private data class RepaymentAlert(
    val draft: CaptureDraftEntity, val recordedEntryId: String? = null, val accountId: String? = null,
    val possibleMatches: List<SameEntry> = emptyList(),
)

@Composable
private fun SplitRepaymentDialog(
    vm: LedgerViewModel, bill: SplitPayment, share: SplitShare, accounts: List<AccountBalance>,
    drafts: List<CaptureDraftEntity>, useAlert: Boolean, close: () -> Unit, saved: () -> Unit,
) {
    val context = LocalContext.current
    val start = bill.day.toEpochDay()
    val matches by vm.matches.collectAsStateWithLifecycle()
    val recorded by produceState<List<RepaymentAlert>?>(if (useAlert) null else emptyList(), bill.entryId, share.receivableId, useAlert) {
        if (useAlert) value = vm.recordedSplitAlerts(share, start).map { (draft, match) ->
            RepaymentAlert(draft, match.entryId, match.accountId)
        }
    }
    val pending = if (!useAlert) emptyList() else drafts.mapNotNull { draft ->
        if (draft.splitRepaymentMinor()?.let { it <= share.remaining } != true ||
            draft.epochDay < start || matches[draft.id]?.twin != null
        ) return@mapNotNull null
        val match = matches[draft.id] ?: DraftMatch()
        RepaymentAlert(draft, accountId = match.usualAccount, possibleMatches = match.entries)
    }
    val options = (pending + recorded.orEmpty()).sortedWith(compareBy<RepaymentAlert> { it.draft.splitRepaymentMinor() != share.remaining }
        .thenByDescending { it.draft.receivedAt })
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val alert = options.find { it.draft.id == selected }
    var paymentChoice by rememberSaveable { mutableStateOf<String?>(null) }
    val matchedEntry = alert?.possibleMatches?.find { it.id == paymentChoice }
    val recordedEntryId = alert?.recordedEntryId ?: matchedEntry?.id
    val needsChoice = alert?.possibleMatches.orEmpty().isNotEmpty() && paymentChoice == null
    var accountId by rememberSaveable { mutableStateOf(accounts.singleOrNull()?.id) }
    var amount by rememberSaveable { mutableStateOf(Money.toInput(share.remaining)) }
    var day by rememberSaveable { mutableLongStateOf(maxOf(start, LocalDate.now().toEpochDay())) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val key = rememberSaveable { UUID.randomUUID().toString() }
    val draft = alert?.draft
    val minor = if (useAlert) draft?.splitRepaymentMinor() else (Money.parse(amount) as? Money.ParseResult.Ok)?.minor
    val destination = when {
        matchedEntry != null -> matchedEntry.accountId
        alert?.recordedEntryId != null -> alert.accountId
        else -> accountId
    }
    val confirmedDate = draft?.epochDay ?: day
    val leaveForm = guardEdits(close, selected, paymentChoice, amount, accountId, day)
    AlertDialog(
        onDismissRequest = { if (!saving) leaveForm() },
        title = { Text(stringResource(if (useAlert) R.string.split_link_alert else R.string.split_mark_paid)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LabelledAmount(share.name, money(share.remaining))
                if (useAlert) {
                    if (recorded == null && options.isEmpty()) Loading()
                    else if (options.isEmpty()) Text(stringResource(R.string.split_no_matching_alert))
                    else Picker(stringResource(R.string.split_choose_alert), options, alert, { option ->
                        val d = option.draft
                        listOfNotNull(d.party(), d.bank?.name ?: d.accountHint, money(d.splitRepaymentMinor()!!), shortDate(d.epochDay))
                            .joinToString(" · ")
                    }, false) { option ->
                        selected = option.draft.id
                        paymentChoice = null
                        accountId = option.accountId?.takeIf { id -> accounts.any { it.id == id } } ?: accounts.singleOrNull()?.id
                        error = null
                    }
                } else {
                    OutlinedTextField(amount, { amount = it.amountInput(); error = null }, label = { Text(stringResource(R.string.amount)) },
                        visualTransformation = AmountGrouping, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true,
                        isError = minor != null && minor > share.remaining, enabled = !saving)
                    DateButton(stringResource(R.string.date_value, shortDate(day)), day, min = start) { day = it }
                }
                if (alert != null && alert.possibleMatches.isNotEmpty()) {
                    Text(stringResource(R.string.split_alert_possible_match))
                    val choices = listOf("new") + alert.possibleMatches.map { it.id }
                    Picker(stringResource(R.string.split_repayment_to_use), choices, paymentChoice, { choice ->
                        if (choice == "new") stringResource(R.string.split_new_repayment)
                        else alert.possibleMatches.first { it.id == choice }.let { entry ->
                            listOf(entry.title.ifBlank { stringResource(R.string.split_existing_repayment) },
                                entry.accountName, shortDate(entry.epochDay)).joinToString(" · ")
                        }
                    }, false) { paymentChoice = it; error = null }
                }
                if ((!useAlert || draft != null) && recordedEntryId == null && !needsChoice) {
                    Picker(stringResource(R.string.split_received_in), accounts, accounts.find { it.id == accountId },
                        { it.name }, false) { accountId = it.id }
                }
                if (recordedEntryId != null) Text(stringResource(R.string.split_alert_existing))
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({
                if (destination != null && minor != null) {
                    saving = true
                    vm.repaySplit(SplitRepaymentRequest(bill.entryId, share.receivableId, destination, minor,
                        LocalDate.ofEpochDay(confirmedDate), key, draft?.id, recordedEntryId)) { result ->
                        saving = false
                        if (result is CommandResult.Success) {
                            draft?.let { ReviewNotifier.cancel(context, it.id) }
                            saved()
                        } else {
                            error = if (useAlert && result == CommandResult.Conflict) R.string.split_alert_unavailable else failure(result)
                        }
                    }
                }
            }, enabled = !saving && !needsChoice && destination != null && minor != null && minor in 1..share.remaining) {
                Text(stringResource(if (useAlert) R.string.split_link_alert else R.string.save))
            }
        },
        dismissButton = { TextButton(leaveForm, enabled = !saving) { Text(stringResource(R.string.cancel)) } },
    )
}
