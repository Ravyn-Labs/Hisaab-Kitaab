package com.example.hisaabkitaab.feature

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.BuildConfig
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.UiPrefs
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.data.repository.NewAccount
import com.example.hisaabkitaab.domain.capture.*
import com.example.hisaabkitaab.domain.ledger.AccountKind
import com.example.hisaabkitaab.domain.ledger.Figures
import com.example.hisaabkitaab.domain.ledger.Holding
import com.example.hisaabkitaab.platform.notifications.CaptureSettings
import java.time.LocalDate
import java.util.UUID

/** One account being set up. An empty [balance] means "not known yet" and is saved as that, never as zero. */
data class SetupAccount(val name: String, val kind: AccountKind, val balance: String, val day: Long)
private val AccountsSaver = listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<SetupAccount>, String>({ l -> l.flatMap { listOf(it.name, it.kind.name, it.balance, "${it.day}") } }, { s -> mutableStateListOf<SetupAccount>().also { l -> s.chunked(4).forEach { l += SetupAccount(it[0], AccountKind.valueOf(it[1]), it[2], it[3].toLong()) } } })

private fun minor(a: SetupAccount): Long? = (Money.parseSigned(a.balance) as? Money.ParseResult.Ok)?.minor?.let { if (a.kind == AccountKind.CREDIT_CARD) -it else it }
private fun wrong(a: SetupAccount) = a.balance.isNotBlank() && (minor(a) == null || (a.kind == AccountKind.CASH || a.kind == AccountKind.DIGITAL_WALLET) && minor(a)!! < 0)

/** First launch in three short steps. Only the accounts matter for recording something, and even those can wait. */
@Composable
fun SetupScreen(vm: LedgerViewModel, data: DataViewModel, prefs: UiPrefs, capture: CaptureSettings, done: () -> Unit) {
    val step by prefs.setupStep.collectAsStateWithLifecycle()
    val statement by data.statement.collectAsStateWithLifecycle(); val overview by vm.overview.collectAsStateWithLifecycle()
    val restore by data.pendingRestore.collectAsStateWithLifecycle(); val busy by data.busy.collectAsStateWithLifecycle(); val message by data.message.collectAsStateWithLifecycle()
    var passphrase by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }; val res = LocalResources.current
    val open = rememberLauncherForActivityResult(OpenDocument()) { it?.let(data::openBackup) }
    val csv = rememberLauncherForActivityResult(OpenDocument()) { it?.let(data::openCsv) }
    LaunchedEffect(message) { message?.let { m -> if (m.text == R.string.msg_restored) { data.message.value = null; done(); return@LaunchedEffect }; snack.showSnackbar(if (m.arg != null) res.getString(m.text, m.arg) else res.getString(m.text)); data.message.value = null } }
    BackHandler(step > 0 || statement != null) { if (statement != null) data.statement.value = null else prefs.setSetupStep(step - 1) }
    Scaffold(snackbarHost = { SnackbarHost(snack) }) { inner ->
        Column(Modifier.padding(inner).imePadding().fillMaxSize()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (step > 0 || statement != null) IconButton({ if (statement != null) data.statement.value = null else prefs.setSetupStep(step - 1) }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
                Text(stringResource(R.string.setup_step, step + 1, 3), Modifier.weight(1f).padding(start = if (step == 0) 16.dp else 0.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (step > 0 && statement == null) TextButton({ if (step == 1) prefs.setSetupStep(2) else done() }) { Text(stringResource(R.string.skip)) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val file = statement
            if (file != null) Column(Modifier.verticalScroll(rememberScrollState())) { StatementForm(data, file, overview?.accounts?.filter { !it.archived }.orEmpty(), busy) }
            else when (step) {
                0 -> Welcome({ prefs.setSetupStep(1) }) { passphrase = true }
                1 -> Accounts(vm, { csv.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel")) }) { prefs.setSetupStep(2) }
                else -> CaptureStep(capture, done)
            }
        }
    }
    if (passphrase) PassphraseDialog(false, { passphrase = false }) { data.passphrase = it; passphrase = false; open.launch(arrayOf("*/*")) }
    restore?.let { c -> RestoreDialog(c, busy, { data.pendingRestore.value = null }) { data.confirmRestore() } }
}

@Composable
private fun ColumnScope.Welcome(start: () -> Unit, restore: () -> Unit) = Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(16.dp)) {
    Spacer(Modifier.weight(1f).heightIn(min = 40.dp))
    Text(stringResource(R.string.welcome_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
    Text(stringResource(R.string.welcome_body), style = MaterialTheme.typography.bodyLarge)
    Spacer(Modifier.height(16.dp))
    Button(start, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.start_fresh)) }
    OutlinedButton(restore, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.restore)) }
}

@Composable
private fun ColumnScope.Accounts(vm: LedgerViewModel, onStatement: () -> Unit, next: () -> Unit) {
    val overview by vm.overview.collectAsStateWithLifecycle(); val detected by vm.detected.collectAsStateWithLifecycle(); val drafts by vm.drafts.collectAsStateWithLifecycle()
    val existing = overview?.accounts.orEmpty()
    val today = LocalDate.now().toEpochDay()
    val list = rememberSaveable(saver = AccountsSaver) { mutableStateListOf() }
    val key = rememberSaveable { UUID.randomUUID().toString() }
    var using by remember { mutableStateOf<ReportedBalance?>(null) }
    var saving by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<Int?>(null) }
    val cash = stringResource(R.string.kind_cash)
    // A second account at the same place gets a number, so two are never mixed up.
    fun free(name: String): String { val used = (existing.map { it.name } + list.map { it.name }).map { it.trim().lowercase() }; return if (name.lowercase() !in used) name else (2..99).map { "$name $it" }.first { it.lowercase() !in used } }
    fun taken(i: Int) = list[i].name.trim().lowercase().let { n -> existing.any { it.name.trim().lowercase() == n } || list.withIndex().any { (k, a) -> k < i && a.name.trim().lowercase() == n } }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.my_accounts), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.my_accounts_body))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            listOf(cash to AccountKind.CASH, "Meezan Bank" to AccountKind.BANK, "JazzCash" to AccountKind.DIGITAL_WALLET, "Easypaisa" to AccountKind.DIGITAL_WALLET, "SadaPay" to AccountKind.DIGITAL_WALLET).forEach { (n, k) ->
                FilterChip(list.any { it.name == n }, { list.add(0, SetupAccount(free(n), k, "", today)) }, { Text(n) }, Modifier.heightIn(min = 48.dp)) }
            FilterChip(false, { list.add(0, SetupAccount("", AccountKind.BANK, "", today)) }, { Text(stringResource(R.string.other_bank)) }, Modifier.heightIn(min = 48.dp))
        }
        if (existing.isNotEmpty()) Text(pluralStringResource(R.plurals.accounts_ready, existing.size, existing.size), color = MaterialTheme.colorScheme.secondary)
        list.forEachIndexed { i, a -> key(i, list.size) { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(14.dp), Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                OutlinedTextField(a.name, { list[i] = list[i].copy(name = it.take(60)) }, Modifier.weight(1f), label = { Text(stringResource(R.string.account_name)) }, singleLine = true, isError = taken(i), supportingText = if (taken(i)) ({ Text(stringResource(R.string.name_taken)) }) else null)
                IconButton({ list.removeAt(i) }) { Icon(Icons.Outlined.Close, stringResource(R.string.remove_named, a.name)) }
            }
            if (a.kind != AccountKind.CASH) Picker(stringResource(R.string.account_type), listOf(AccountKind.BANK, AccountKind.DIGITAL_WALLET, AccountKind.CREDIT_CARD), a.kind, { kindLabel(it) }, false) { list[i] = list[i].copy(kind = it) }
            OutlinedTextField(a.balance, { list[i] = list[i].copy(balance = it.take(24)) }, Modifier.fillMaxWidth(), prefix = { Text("Rs. ") }, singleLine = true, isError = wrong(a), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = { Text(stringResource(if (a.kind == AccountKind.CREDIT_CARD) R.string.amount_owed_now else R.string.balance_now)) }, supportingText = { Text(stringResource(if (wrong(a)) R.string.err_amount_invalid_zero else R.string.balance_unknown_help)) })
            if (a.balance.isNotBlank()) DateButton(stringResource(R.string.balance_on, dayLabel(a.day)), a.day, today) { list[i] = list[i].copy(day = it) }
        } } }
        detected.take(3).forEach { r -> FilledTonalButton({ using = r }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.use_detected, stringResource(balanceName(r.draft.balanceType), money(r.draft.balanceMinor!!)) + (r.draft.accountHint?.let { " ••$it" } ?: ""))) } }
        TextButton(onStatement) { Text(stringResource(R.string.import_statement)) }
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(8.dp))
    }
    // Worked out the same way as on Home, before anything is saved.
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(6.dp)) {
        val holdings = existing.map { Holding(it.kind, it.balanceMinor) } + list.mapNotNull { a -> minor(a)?.let { Holding(a.kind, it) } }
        LabelledAmount(stringResource(R.string.combined_balance), money(Figures.combined(holdings)), MaterialTheme.typography.titleMedium)
        val unknown = list.count { it.balance.isBlank() } + existing.count { !it.known }
        if (unknown > 0) Text(pluralStringResource(R.plurals.balances_unknown, unknown, unknown), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button({ if (list.isEmpty()) next() else { saving = true; error = null
            vm.createAccounts(list.map { NewAccount(it.name.trim(), it.kind, minor(it), LocalDate.ofEpochDay(if (it.balance.isBlank()) today else it.day)) }, key) { r -> saving = false; if (r is CommandResult.Success) { list.clear(); next() } else error = failure(r) } } },
            Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !saving && list.indices.all { list[it].name.isNotBlank() && !taken(it) && !wrong(list[it]) } && (list.isNotEmpty() || existing.isNotEmpty())) {
            Text(if (list.isEmpty()) stringResource(R.string.continue_label) else pluralStringResource(R.plurals.save_accounts, list.size, list.size)) }
    }
    using?.let { r -> ReportedBalanceDialog(vm, r, existing, drafts.orEmpty(), { _, _ -> }) { using = null } }
}

@Composable
private fun ColumnScope.CaptureStep(capture: CaptureSettings, done: () -> Unit) {
    var tried by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.auto_capture), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(if (BuildConfig.CAPTURE) R.string.auto_capture_on else R.string.auto_capture_share))
            Text(stringResource(R.string.auto_capture_promise))
            // Read by the same parser as a real alert, and then thrown away.
            OutlinedButton({ tried = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.try_example)) }
            if (tried) { val text = stringResource(R.string.example_alert); val o = remember(text) { (AlertParser.parse(text) as? ParseResult.Candidate)?.observation }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(16.dp), Arrangement.spacedBy(6.dp)) {
                    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (o != null) { Text("−" + money(o.amountMinor ?: 0), style = MaterialTheme.typography.titleLarge.merge(Tabular), fontWeight = FontWeight.SemiBold); Text(listOfNotNull(o.merchant, o.accountHint?.let { "••$it" }).joinToString(", ")) }
                    Text(stringResource(R.string.example_note), style = MaterialTheme.typography.bodyMedium)
                } }
        }
        Spacer(Modifier.height(12.dp))
        if (BuildConfig.CAPTURE) CaptureSection(capture)
    }
    Button(done, Modifier.fillMaxWidth().padding(20.dp).heightIn(min = 52.dp)) { Text(stringResource(R.string.finish_setup)) }
}
