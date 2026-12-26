package com.example.hisaabkitaab.feature

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.delay
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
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
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.domain.scale.*
import androidx.compose.ui.semantics.clearAndSetSemantics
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
    Scaffold(topBar = { Column { Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(LocalAccents.current.sign)); Awning() } }, snackbarHost = { SnackbarHost(snack) }) { inner ->
        Column(Modifier.padding(inner).imePadding().fillMaxSize()) {
            if (step > 0 || statement != null) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (step > 0 || statement != null) IconButton({ if (statement != null) data.statement.value = null else prefs.setSetupStep(step - 1) }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
                Text(stringResource(R.string.setup_step, step + 1, 3), Modifier.weight(1f).padding(start = if (step == 0) 16.dp else 0.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (step == 1 && statement == null) TextButton({ prefs.setSetupStep(2) }) { Text(stringResource(R.string.skip)) }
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
private fun ColumnScope.Welcome(start: () -> Unit, restore: () -> Unit) = Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
    val a = LocalAccents.current
    // The app's own instrument, with something being put on it.
    Column(Modifier.fillMaxWidth().background(a.air).padding(top = 28.dp).clearAndSetSemantics { }) {
        val scale = remember { Tarazu() }; val period = remember { com.example.hisaabkitaab.core.time.Period.monthly(LocalDate.now()) }
        var n by rememberSaveable { mutableIntStateOf(0) }
        LaunchedEffect(Unit) { while (n < Sample.size) { delay(if (n == 0) 350 else 520); n++ } }
        Scale(scale, remember(n) { period to Sample.take(n) }, null, false, null, "") { }
        Box(Modifier.fillMaxWidth().height(14.dp).background(a.bar))
    }
    Column(Modifier.padding(24.dp), Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.welcome_title), Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.welcome_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Button(start, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.start_fresh)) }
        TextButton(restore, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.restore)) }
    }
}
private val Sample = listOf(Weight("a", Side.INCOME, 6_000_000, "a"), Weight("b", Side.SPENDING, 3_500_000, "b"), Weight("c", Side.SPENDING, 1_800_000, "c"), Weight("d", Side.INCOME, 1_500_000, "d"))

@Composable
private fun ColumnScope.Accounts(vm: LedgerViewModel, onStatement: () -> Unit, next: () -> Unit) {
    val overview by vm.overview.collectAsStateWithLifecycle(); val detected by vm.detected.collectAsStateWithLifecycle(); val drafts by vm.drafts.collectAsStateWithLifecycle()
    val existing = overview?.accounts.orEmpty()
    val today = LocalDate.now().toEpochDay()
    val list = rememberSaveable(saver = AccountsSaver) { mutableStateListOf() }
    var key by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var open by rememberSaveable { mutableIntStateOf(-1) } // One at a time, so the list stays a list.
    var details by rememberSaveable { mutableStateOf(false) }
    var using by remember { mutableStateOf<ReportedBalance?>(null) }
    var saving by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<Int?>(null) }
    fun taken(i: Int) = list[i].name.trim().lowercase().let { n -> existing.any { it.name.trim().lowercase() == n } || list.withIndex().any { (k, a) -> k < i && a.name.trim().lowercase() == n } }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.my_accounts), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        InstitutionChips(list.map { it.name }.toSet()) { i -> list += SetupAccount(i?.let { x -> freeName(x.name, existing.map { it.name } + list.map { it.name }) } ?: "", i?.kind ?: AccountKind.BANK, "", today); open = list.lastIndex; details = i == null }
        if (existing.isNotEmpty() || list.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).animateContentSize()) {
            existing.forEach { a -> SetupRow(a.name, a.kind, if (a.known) money(a.balanceMinor) else null, null) { } }
            list.forEachIndexed { i, a ->
                val on = open == i
                SetupRow(a.name.ifBlank { stringResource(R.string.other_bank) }, a.kind, minor(a)?.let { money(Math.abs(it)) }, on) { open = if (on) -1 else i; details = false }
                if (on) Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
                    val focus = remember { FocusRequester() }
                    if (details) {
                        OutlinedTextField(a.name, { list[i] = list[i].copy(name = it.take(60)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.account_name)) }, singleLine = true, isError = taken(i), supportingText = if (taken(i)) ({ Text(stringResource(R.string.name_taken)) }) else null)
                        if (a.kind != AccountKind.CASH) Picker(stringResource(R.string.account_type), listOf(AccountKind.BANK, AccountKind.DIGITAL_WALLET, AccountKind.CREDIT_CARD), a.kind, { kindLabel(it) }, false) { list[i] = list[i].copy(kind = it) }
                    }
                    OutlinedTextField(a.balance, { list[i] = list[i].copy(balance = it.take(24)) }, Modifier.fillMaxWidth().focusRequester(focus), prefix = { Text("Rs. ") }, singleLine = true, isError = wrong(a), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { open = -1 },
                        label = { Text(stringResource(if (a.kind == AccountKind.CREDIT_CARD) R.string.amount_owed_now else R.string.balance_now)) }, supportingText = { Text(stringResource(if (wrong(a)) R.string.err_amount_invalid_zero else R.string.balance_unknown_help)) })
                    LaunchedEffect(i) { if (!details) focus.requestFocus() }
                    if (details && a.balance.isNotBlank()) DateButton(stringResource(R.string.balance_on, dayLabel(a.day)), a.day, today) { list[i] = list[i].copy(day = it) }
                    Row { if (!details) TextButton({ details = true }) { Text(stringResource(R.string.details_label)) }; TextButton({ open = -1; list.removeAt(i) }) { Text(stringResource(R.string.remove)) } }
                }
            }
        }
        detected.take(3).forEach { r -> FilledTonalButton({ using = r }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.use_detected, stringResource(balanceName(r.draft.balanceType), money(r.draft.balanceMinor!!)) + (r.draft.accountHint?.let { " ••$it" } ?: ""))) } }
        TextButton(onStatement) { Text(stringResource(R.string.import_statement)) }
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    }
    // Worked out the same way as on Home, before anything is saved.
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(horizontal = 20.dp, vertical = 12.dp)) {
        val holdings = existing.map { Holding(it.kind, it.balanceMinor) } + list.mapNotNull { a -> minor(a)?.let { Holding(a.kind, it) } }
        LabelledAmount(stringResource(R.string.combined_balance), money(Figures.combined(holdings)), MaterialTheme.typography.titleMedium)
        val unknown = list.count { it.balance.isBlank() } + existing.count { !it.known }
        if (unknown > 0) Text(pluralStringResource(R.plurals.balances_unknown, unknown, unknown), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button({ if (list.isEmpty()) next() else { saving = true; error = null
            vm.createAccounts(list.map { NewAccount(it.name.trim(), it.kind, minor(it), LocalDate.ofEpochDay(if (it.balance.isBlank()) today else it.day)) }, key) { r -> saving = false; if (r is CommandResult.Success) { list.clear(); key = UUID.randomUUID().toString(); next() } else error = failure(r) } } },
            Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 52.dp), enabled = !saving && list.indices.all { list[it].name.isNotBlank() && !taken(it) && !wrong(list[it]) } && (list.isNotEmpty() || existing.isNotEmpty())) { Text(stringResource(R.string.continue_label)) }
    }
    using?.let { r -> ReportedBalanceDialog(vm, r, existing, drafts.orEmpty(), { _, _ -> }) { using = null } }
}

/** [balance] is null while it is not known, which never looks like zero. [open] is null for one that is already saved. */
@Composable
private fun SetupRow(name: String, kind: AccountKind, balance: String?, open: Boolean?, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().then(if (open != null) Modifier.clickableRow(onClick) else Modifier).heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        InstitutionIcon(name, kind)
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(balance ?: stringResource(R.string.add_balance), style = MaterialTheme.typography.titleMedium.merge(Tabular), color = if (balance == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        if (open != null) Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }

@Composable
private fun ColumnScope.CaptureStep(capture: CaptureSettings, done: () -> Unit) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text(stringResource(R.string.auto_capture), Modifier.padding(horizontal = 20.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        CaptureDemo()
        if (BuildConfig.CAPTURE) CaptureSection(capture) else Text(stringResource(R.string.auto_capture_share), Modifier.padding(horizontal = 20.dp))
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant); Text(stringResource(R.string.auto_capture_promise), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    Button(done, Modifier.fillMaxWidth().padding(20.dp).heightIn(min = 52.dp)) { Text(stringResource(R.string.finish_setup)) }
}

/** An invented alert, read by the same parser as a real one and then thrown away. */
@Composable
private fun CaptureDemo() {
    val text = stringResource(R.string.example_alert)
    val found = remember(text) { (AlertParser.parse(text) as? ParseResult.Candidate)?.observation } ?: return
    var step by rememberSaveable { mutableIntStateOf(0) }; var run by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(run) { if (run > 0 && step < 2) { delay(350); step = 1; delay(800); step = 2 } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        Stage(R.string.demo_alert, true, false) {
            Text("Meezan Bank", fontWeight = FontWeight.SemiBold); Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Stage(R.string.demo_found, step >= 1, false) { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Column { Text(found.merchant.orEmpty(), fontWeight = FontWeight.SemiBold); Text("Meezan Bank ••${found.accountHint}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text("−" + money(found.amountMinor ?: 0), style = MaterialTheme.typography.titleMedium.merge(Tabular), fontWeight = FontWeight.SemiBold) } }
        Stage(R.string.demo_ready, step >= 2, true) { }
        FilledTonalButton({ step = 0; run++ }, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp)) { Text(stringResource(if (step == 2) R.string.replay_demo else R.string.try_example)) }
    }
}

@Composable
private fun Stage(label: Int, reached: Boolean, last: Boolean, content: @Composable ColumnScope.() -> Unit) = Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
    val ink by animateColorAsState(if (reached) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "stage")
    Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(if (last && reached) Icons.Outlined.CheckCircle else Icons.Outlined.Circle, null, Modifier.size(18.dp), ink); if (!last) Box(Modifier.width(2.dp).weight(1f).background(ink)) }
    Column(Modifier.weight(1f).padding(bottom = if (last) 4.dp else 14.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, fontWeight = if (last && reached) FontWeight.SemiBold else FontWeight.Medium, color = if (last && reached) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        AnimatedVisibility(reached, enter = fadeIn(tween(220)) + expandVertically(tween(220))) { Column(Modifier.padding(top = 4.dp), content = content) }
    }
}
