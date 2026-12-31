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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.border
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
data class SetupAccount(val name: String, val kind: AccountKind, val balance: String, val day: Long, /** The place it was chosen from, so that place shows as chosen even after a rename. */ val place: String = "", /** Set once it has been saved, so coming back changes it instead of adding it again. */ val id: String = "", val uid: String = UUID.randomUUID().toString())
private val AccountsSaver = listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<SetupAccount>, String>({ l -> l.flatMap { listOf(it.name, it.kind.name, it.balance, "${it.day}", it.place, it.id, it.uid) } }, { s -> mutableStateListOf<SetupAccount>().also { l -> s.chunked(7).forEach { l += SetupAccount(it[0], AccountKind.valueOf(it[1]), it[2], it[3].toLong(), it[4], it[5], it[6]) } } })

private fun minor(a: SetupAccount): Long? = (Money.parseSigned(a.balance) as? Money.ParseResult.Ok)?.minor?.let { if (a.kind == AccountKind.CREDIT_CARD) -it else it }
private fun wrong(a: SetupAccount) = a.balance.isNotBlank() && (minor(a) == null || (a.kind == AccountKind.CASH || a.kind == AccountKind.DIGITAL_WALLET) && minor(a)!! < 0)

/** First launch in three short steps. Only the accounts matter for recording something, and even those can wait. */
@Composable
internal fun SetupScreen(vm: LedgerViewModel, data: DataViewModel, prefs: UiPrefs, capture: CaptureSettings, reminders: ReminderPermission, offerPrompts: Boolean, done: () -> Unit) {
    val step by prefs.setupStep.collectAsStateWithLifecycle()
    // Keep the chosen institution when an account is renamed, and pass it to capture
    // directly on save rather than waiting for the ledger overview to refresh.
    var selectedPlaces by rememberSaveable { mutableStateOf<Map<String, String>?>(null) }
    val statement by data.statement.collectAsStateWithLifecycle(); val overview by vm.overview.collectAsStateWithLifecycle()
    val restore by data.pendingRestore.collectAsStateWithLifecycle(); val busy by data.busy.collectAsStateWithLifecycle(); val message by data.message.collectAsStateWithLifecycle()
    var passphrase by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }; val res = LocalResources.current
    val open = rememberLauncherForActivityResult(OpenDocument()) { if (it == null) data.passphrase = null else data.openBackup(it) }
    val csv = rememberLauncherForActivityResult(OpenDocument()) { it?.let(data::openCsv) }
    LaunchedEffect(message) { message?.let { m -> if (m.text == R.string.msg_restored) { data.message.value = null; done(); return@LaunchedEffect }; snack.showSnackbar(if (m.arg != null) res.getString(m.text, m.arg) else res.getString(m.text)); data.message.value = null } }
    var modified by remember(step, statement) { mutableStateOf(false) }
    val leave = guardDiscard(modified) { if (statement != null) data.statement.value = null else prefs.setSetupStep(step - 1) }
    val skip = guardDiscard(modified) { prefs.setSetupStep(2) }
    BackHandler(step > 0 || statement != null, leave)
    Scaffold(topBar = { Column { Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(LocalAccents.current.sign)); Awning() } }, snackbarHost = { SnackbarHost(snack) }) { inner ->
        Column(Modifier.padding(inner).consumeWindowInsets(inner).imePadding().fillMaxSize()) {
            // The pages about alerts have their own way back and their own dots.
            if (statement != null || step == 1 || step > 1 && !BuildConfig.CAPTURE) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(leave) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
                Text(stringResource(R.string.setup_step, step + 1, 3), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (step == 1 && statement == null) TextButton(skip) { Text(stringResource(R.string.skip)) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val file = statement
            if (file != null) Column(Modifier.verticalScroll(rememberScrollState())) { StatementForm(data, file, overview?.accounts?.filter { !it.archived }.orEmpty(), busy) { modified = it } }
            else when (step) {
                0 -> Welcome({ prefs.setSetupStep(1) }) { passphrase = true }
                1 -> Accounts(vm, selectedPlaces.orEmpty(), { csv.launch(StatementTypes) }, { modified = true }) { places ->
                    selectedPlaces = places
                    prefs.setSetupStep(2)
                }
                else -> {
                    val banks = selectedPlaces?.map { (name, place) -> place.ifEmpty { name } }
                        ?: overview?.accounts?.filter { !it.archived && it.kind != AccountKind.CASH }?.map { it.name }
                    CaptureStep(capture, reminders, banks, offerPrompts, { prefs.setSetupStep(1) }, done)
                }
            }
        }
    }
    PdfDialogs(data)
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

/** Tap every place money is kept, then type the balances down the list. Nothing has to be opened for that. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.Accounts(vm: LedgerViewModel, selectedPlaces: Map<String, String>, onStatement: () -> Unit, modified: () -> Unit, next: (Map<String, String>) -> Unit) {
    val overview by vm.overview.collectAsStateWithLifecycle(); val detected by vm.detected.collectAsStateWithLifecycle(); val drafts by vm.drafts.collectAsStateWithLifecycle()
    val saved = overview?.accounts.orEmpty().filter { !it.archived }
    val today = LocalDate.now().toEpochDay()
    val list = rememberSaveable(saver = AccountsSaver) { mutableStateListOf() }
    val removed = rememberSaveable(saver = listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<String>, String>({ it.toList() }, { mutableStateListOf<String>().apply { addAll(it) } })) { mutableStateListOf() }
    var key by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var using by remember { mutableStateOf<ReportedBalance?>(null) }
    var saving by remember { mutableStateOf(false) }; var tried by rememberSaveable { mutableStateOf(false) }; var error by remember { mutableStateOf<Int?>(null) }
    val focus = LocalFocusManager.current; val h = haptics(); val typing = WindowInsets.isImeVisible
    val cash = stringResource(R.string.kind_cash); val places = listOf(Institution(cash, AccountKind.CASH, "")) + Institutions
    // What was saved a moment ago, or made from a statement, can be changed here like the rest.
    LaunchedEffect(saved) { saved.filter { a -> a.id !in removed && list.none { it.id == a.id } }.forEach { a -> list += SetupAccount(a.name, a.kind, if (a.known) Money.toInput(Math.abs(a.balanceMinor)).let { if (a.balanceMinor < 0 && a.kind == AccountKind.BANK) "-$it" else it } else "", today, selectedPlaces[a.name] ?: places.find { p -> a.name.startsWith(p.name, true) }?.name.orEmpty(), a.id) } }
    fun taken(i: Int) = list[i].name.trim().lowercase().let { n -> n.isNotEmpty() && list.withIndex().any { (k, a) -> k < i && a.name.trim().lowercase() == n } }
    fun edit(i: Int, change: SetupAccount.() -> SetupAccount) { modified(); list[i] = list[i].change() }
    fun add(p: Institution?) { modified(); val a = SetupAccount(p?.let { freeName(it.name, list.map { x -> x.name }) } ?: "", p?.kind ?: AccountKind.BANK, "", today, p?.name.orEmpty()); list += a; if (p == null) open = a.uid }
    fun drop(i: Int) { modified(); list[i].id.takeIf { it.isNotEmpty() }?.let { removed += it }; if (open == list[i].uid) open = null; list.removeAt(i) }
    val scroll = rememberScrollState()
    Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.where_money), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        (places + null).chunked(3).forEach { row -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) { row.forEach { p ->
            val on = p != null && list.any { it.place == p.name }
            // A second tap takes it off again, unless a balance was already typed: that is only removed on purpose, from its row.
            PlaceTile(p?.name ?: stringResource(R.string.other_bank), p?.kind, on, Modifier.weight(1f)) { h.pick(); if (!on) add(p) else list.indexOfLast { it.place == p!!.name }.let { i -> if (list[i].balance.isBlank()) drop(i) else open = list[i].uid } }
        } } }
        if (list.isNotEmpty()) {
            Text(stringResource(R.string.selected_accounts), Modifier.padding(top = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            BoxWithConstraints { val narrow = maxWidth - 264.dp < 100.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest)) { list.forEachIndexed { i, a -> key(a.uid) {
                val on = open == a.uid; val noName = tried && a.name.isBlank()
                Column {
                    // On a narrow screen, or with large text, the balance goes under the name, which would otherwise be left a letter wide.
                    @Composable fun balance(modifier: Modifier) {
                        val label = a.name + ", " + stringResource(if (a.kind == AccountKind.CREDIT_CARD) R.string.amount_owed_now else R.string.balance_now)
                        OutlinedTextField(a.balance, { v -> edit(i) { copy(balance = v.amountInput()) } }, modifier.semantics { contentDescription = label }, placeholder = { Text(stringResource(if (a.kind == AccountKind.CREDIT_CARD) R.string.owed else R.string.account_hint)) }, prefix = { Text("Rs. ") }, singleLine = true, isError = wrong(a), shape = RoundedCornerShape(12.dp),
                            visualTransformation = AmountGrouping, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = if (i < list.lastIndex) ImeAction.Next else ImeAction.Done), keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }, onDone = { focus.clearFocus() }))
                    }
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 6.dp, bottom = if (narrow) 0.dp else 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        InstitutionIcon(a.name, a.kind)
                        Text(a.name.ifBlank { stringResource(R.string.other_bank) }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (!narrow) balance(Modifier.width(138.dp))
                        IconButton({ open = if (on) null else a.uid }) { Icon(if (on) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, stringResource(R.string.edit_named, a.name)) }
                    }
                    if (narrow) balance(Modifier.fillMaxWidth().padding(start = 58.dp, end = 14.dp, bottom = 10.dp))
                    if (wrong(a)) Text(stringResource(R.string.err_amount_invalid_zero), Modifier.padding(start = 58.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    if (on || noName || taken(i)) Column(Modifier.padding(start = 58.dp, end = 14.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
                        val name = remember { FocusRequester() }; LaunchedEffect(on) { if (on && a.name.isBlank()) name.requestFocus() }
                        OutlinedTextField(a.name, { v -> edit(i) { copy(name = v.take(60)) } }, Modifier.fillMaxWidth().focusRequester(name), label = { Text(stringResource(R.string.account_name)) }, singleLine = true, isError = taken(i) || noName, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { focus.clearFocus() },
                            supportingText = if (taken(i)) ({ Text(stringResource(R.string.name_taken)) }) else if (noName) ({ Text(stringResource(R.string.name_needed)) }) else null)
                        if (a.kind != AccountKind.CASH && a.id.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(AccountKind.BANK, AccountKind.DIGITAL_WALLET, AccountKind.CREDIT_CARD).forEach { k -> FilterChip(a.kind == k, { edit(i) { copy(kind = k) } }, { Text(kindLabel(k)) }) } }
                        if (a.balance.isNotBlank()) DateButton(stringResource(R.string.balance_on, dayLabel(a.day)), a.day, today) { d -> edit(i) { copy(day = d) } }
                        FlowRow { places.find { it.name == a.place && it.kind != AccountKind.CASH }?.let { p -> TextButton({ add(p) }) { Text(stringResource(R.string.add_same_again, p.name)) } }; ConfirmRemoval(R.string.remove, R.string.remove_setup_account) { drop(i) } }
                    }
                }
            } } } }
        }
        detected.take(3).forEach { r -> FilledTonalButton({ using = r }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.use_detected, stringResource(balanceName(r.draft.balanceType), money(r.draft.balanceMinor!!)) + (r.draft.accountHint?.let { " ••$it" } ?: ""))) } }
        TextButton(onStatement) { Icon(Icons.Outlined.UploadFile, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.import_statement)) }
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(8.dp))
    }
    // Worked out the same way as on Home, before anything is saved. While typing it is one line, so the list keeps the room.
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(horizontal = 20.dp, vertical = if (typing) 8.dp else 12.dp)) {
        LabelledAmount(stringResource(R.string.combined_balance), money(Figures.combined(list.mapNotNull { a -> minor(a)?.let { Holding(a.kind, it) } })), MaterialTheme.typography.titleMedium)
        val unknown = list.count { it.balance.isBlank() }
        if (!typing && unknown > 0) Text(pluralStringResource(R.plurals.balances_unknown, unknown, unknown), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!typing) Button({ tried = true; error = null
            val bad = list.indices.firstOrNull { list[it].name.isBlank() || taken(it) || wrong(list[it]) }
            if (bad != null) open = list[bad].uid
            else { saving = true
                fun of(a: SetupAccount) = NewAccount(a.name.trim(), a.kind, minor(a), LocalDate.ofEpochDay(if (a.balance.isBlank()) today else a.day))
                val changed = list.filter { a -> a.id.isNotEmpty() && saved.find { it.id == a.id }?.let { it.name != a.name.trim() || minor(a) != null && (!it.known || it.balanceMinor != minor(a)) } == true }
                val chosen = list.filter { it.kind != AccountKind.CASH }.associate { it.name.trim() to it.place }
                vm.saveSetup(list.filter { it.id.isEmpty() }.map(::of), changed.map { it.id to of(it) }, removed.mapNotNull { id -> saved.find { it.id == id }?.let { id to it.name } }, key) { r ->
                    saving = false
                    if (r is CommandResult.Success) {
                        key = UUID.randomUUID().toString()
                        list.clear()
                        removed.clear()
                        next(chosen)
                    } else error = failure(r)
                }
            } },
            Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 52.dp), enabled = !saving) { Text(stringResource(R.string.continue_label)) }
    }
    using?.let { r -> ReportedBalanceDialog(vm, r, overview?.accounts.orEmpty(), drafts.orEmpty(), { _, _ -> }) { using = null } }
}

/** One place to keep money. Chosen ones are filled and ticked, so it never depends on colour alone. */
@Composable
private fun PlaceTile(name: String, kind: AccountKind?, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Box(modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest).then(if (on) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier).toggleable(on, role = Role.Checkbox) { onClick() }.heightIn(min = 84.dp).padding(8.dp), Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (kind == null) Box(Modifier.size(36.dp), Alignment.Center) { Icon(Icons.Outlined.Add, null) } else InstitutionIcon(name, kind)
        Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, textAlign = TextAlign.Center)
    }
    if (on) Icon(Icons.Outlined.CheckCircle, null, Modifier.align(Alignment.TopEnd).size(18.dp), MaterialTheme.colorScheme.primary)
}

@Composable
private fun ColumnScope.CaptureStep(capture: CaptureSettings, reminders: ReminderPermission, accounts: List<String>?, offerPrompts: Boolean, back: () -> Unit, done: () -> Unit) {
    // Without the accounts it would look as if none of the banks had an app.
    if (accounts == null) return Box(Modifier.weight(1f)) { Loading() }
    if (BuildConfig.CAPTURE) return CaptureSetup(capture, accounts, reminders, offerPrompts, back, done)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text(stringResource(R.string.no_capture_title), Modifier.padding(horizontal = 20.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        listOf(Icons.Outlined.ContentPaste to R.string.no_capture_paste, Icons.Outlined.Share to R.string.no_capture_share, Icons.Outlined.Add to R.string.no_capture_hand).forEach { (icon, text) ->
            Row(Modifier.padding(horizontal = 20.dp).heightIn(min = 56.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant); Text(stringResource(text), style = MaterialTheme.typography.bodyLarge) } }
        CaptureDemo()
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
