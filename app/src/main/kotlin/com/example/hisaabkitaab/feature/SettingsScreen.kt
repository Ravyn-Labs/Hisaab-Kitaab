package com.example.hisaabkitaab.feature

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.hisaabkitaab.core.ui.LocalAccents
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.AppLock
import com.example.hisaabkitaab.app.ThemeMode
import com.example.hisaabkitaab.app.UiPrefs
import com.example.hisaabkitaab.data.importexport.ColumnMapping
import com.example.hisaabkitaab.data.repository.AddType
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.core.security.BackupCrypto
import com.example.hisaabkitaab.data.importexport.DateStyle
import com.example.hisaabkitaab.data.importexport.ImportPlanner
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.platform.notifications.CaptureSettings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun LockScreen(unlock: () -> Unit) = Surface(Modifier.fillMaxSize()) {
    Column(Modifier.safeDrawingPadding().padding(24.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text(stringResource(R.string.locked_title), style = MaterialTheme.typography.titleLarge)
        Button(unlock) { Text(stringResource(R.string.unlock)) }
        LaunchedEffect(Unit) { unlock() }
    }
}

@Composable
internal fun SettingRow(title: Int, help: Int?, enabled: Boolean = true, trailing: @Composable (() -> Unit)? = null, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) = ListItem(
    { Text(stringResource(title)) }, Modifier.then(if (enabled) Modifier.clickableRow(onClick) else Modifier),
    supportingContent = help?.let { { Text(stringResource(it)) } }, leadingContent = icon?.let { { Icon(it, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) } }, trailingContent = trailing, colors = ListItemDefaults.colors(MaterialTheme.colorScheme.background))

enum class SettingsDestination { CAPTURE, WIDGET }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(vm: DataViewModel, lock: AppLock, capture: CaptureSettings, prefs: UiPrefs, reminders: ReminderPermission, accounts: List<AccountBalance>, categories: List<CategoryEntity>, onCategories: () -> Unit, onRegular: () -> Unit, onRules: () -> Unit, onDeleteAll: () -> Unit, destination: SettingsDestination? = null, back: () -> Unit) {
    val activity = LocalActivity.current as FragmentActivity
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val csv by vm.csv.collectAsStateWithLifecycle()
    val imported by vm.imported.collectAsStateWithLifecycle()
    val restore by vm.pendingRestore.collectAsStateWithLifecycle()
    val locked by lock.enabled.collectAsStateWithLifecycle()
    var passphraseFor by remember { mutableStateOf<Boolean?>(null) } // true = create, false = open
    var deleting by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val res = LocalResources.current
    val export = rememberLauncherForActivityResult(CreateDocument("text/csv")) { it?.let(vm::export) }
    val backup = rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { if (it == null) vm.passphrase = null else vm.backup(it) }
    val openBackup = rememberLauncherForActivityResult(OpenDocument()) { if (it == null) vm.passphrase = null else vm.openBackup(it) }
    val openCsv = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::openCsv) }
    fun protect(action: () -> Unit) = if (locked) lock.authenticate(activity, action) else action()
    val statement by vm.statement.collectAsStateWithLifecycle()
    val finishPage = { if (csv != null) vm.csv.value = null else if (statement != null) vm.statement.value = null else back() }
    var modified by remember(csv, statement) { mutableStateOf(false) }
    val leave = guardDiscard(modified, finishPage)
    BackHandler(onBack = leave)
    LaunchedEffect(message) { message?.let { m ->
        snack.showSnackbar(if (m.arg != null) res.getString(m.text, m.arg) else res.getString(m.text)); vm.message.value = null } }

    val scroll = rememberScrollState()
    var destinationY by remember(destination) { mutableIntStateOf(-1) }
    LaunchedEffect(destinationY) { if (destinationY >= 0) scroll.scrollTo(destinationY) }
    fun Modifier.focusDestination(section: SettingsDestination): Modifier = if (destination == section) onGloballyPositioned {
        if (destinationY < 0) it.parentLayoutCoordinates?.localPositionOf(it, Offset.Zero)?.y?.let { y ->
            destinationY = y.toInt().coerceAtLeast(0)
        }
    } else this

    Scaffold(topBar = { ShopBar({ Text(csv?.let { if (it.rows.size == 1) stringResource(R.string.one_import) else stringResource(R.string.import_title, it.rows.size) } ?: stringResource(if (statement != null) R.string.import_statement else R.string.settings)) },
        navigationIcon = { IconButton(leave) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } }) }, snackbarHost = { SnackbarHost(snack) }) { inner ->
        Column(Modifier.padding(inner).verticalScroll(scroll).padding(bottom = 24.dp)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val file = csv
            if (file != null) { ImportForm(vm, file, accounts, categories, busy) { modified = it }; return@Column }
            statement?.let { StatementForm(vm, it, accounts, busy) { changed -> modified = changed }; return@Column }
            PendingUpdateRow()
            imported?.let { r ->
                Card(Modifier.fillMaxWidth().padding(16.dp)) { Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.import_done, r.added, r.present, r.invalid))
                    if (r.added > 0 || r.adjusted) TextButton({ vm.undoImport(r.batchId) }, enabled = !busy) { Text(stringResource(R.string.import_undo)) }
                } }
            }
            @Composable fun group(title: Int) = Box(Modifier.padding(horizontal = 16.dp)) { SectionTitle(stringResource(title)) }
            val theme by prefs.theme.collectAsStateWithLifecycle(); val startDay by prefs.startDay.collectAsStateWithLifecycle()
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
                SectionTitle(stringResource(R.string.preferences))
                Picker(stringResource(R.string.appearance), listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM), theme, { stringResource(when (it) { ThemeMode.SYSTEM -> R.string.theme_system; ThemeMode.LIGHT -> R.string.theme_light; ThemeMode.DARK -> R.string.theme_dark }) }, false) { prefs.setTheme(it) }
                Picker(stringResource(R.string.month_starts), (1..28).toList(), startDay, { it.toString() }, false) { prefs.setStartDay(it) }
            }
            group(R.string.accounts_and_categories)
            SettingRow(R.string.categories, null, icon = Icons.Outlined.Category, onClick = onCategories)
            SettingRow(R.string.regular, null, icon = Icons.Outlined.EventRepeat, onClick = onRegular)
            SettingRow(R.string.rules, null, icon = Icons.Outlined.AutoFixHigh, onClick = onRules)
            if (com.example.hisaabkitaab.BuildConfig.CAPTURE) {
                Column(Modifier.focusDestination(SettingsDestination.CAPTURE)) {
                    group(R.string.capture_section)
                    CaptureSection(capture, accounts.filter { !it.archived }.map { it.name }, reminders, startConsent = destination == SettingsDestination.CAPTURE)
                }
            }
            group(R.string.privacy)
            val hidden by prefs.hideAmounts.collectAsStateWithLifecycle()
            SettingRow(R.string.hide_amounts, null, trailing = { Switch(hidden, null) }, icon = Icons.Outlined.VisibilityOff) { prefs.setHideAmounts(!hidden) }
            val widget by prefs.widgetAmounts.collectAsStateWithLifecycle()
            Column(Modifier.focusDestination(SettingsDestination.WIDGET)) {
                SettingRow(R.string.widget_amounts, if (locked) R.string.widget_locked else R.string.widget_amounts_help, !locked, trailing = { Switch(widget && !locked, null, enabled = !locked) }, icon = Icons.Outlined.Widgets) { prefs.setWidgetAmounts(!widget) }
            }
            val canLock = remember { lock.available() } || locked
            SettingRow(R.string.app_lock, if (canLock) R.string.app_lock_help else R.string.app_lock_unavailable, canLock,
                { Switch(locked, null, enabled = canLock) }, Icons.Outlined.Fingerprint) { lock.setEnabled(activity, !locked) }
            group(R.string.your_data)
            SettingRow(R.string.import_csv, R.string.import_help, !busy, icon = Icons.Outlined.UploadFile) { openCsv.launch(StatementTypes) }
            SettingRow(R.string.export_csv, R.string.export_help, !busy, icon = Icons.Outlined.FileDownload) { protect { export.launch("hisaab-kitaab-${LocalDate.now()}.csv") } }
            val every by prefs.backupEvery.collectAsStateWithLifecycle(); val lastBackup by prefs.lastBackup.collectAsStateWithLifecycle()
            SettingRow(R.string.backup, R.string.backup_help, !busy, icon = Icons.Outlined.EnhancedEncryption) { protect { passphraseFor = true } }
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                val days = ((System.currentTimeMillis() - lastBackup) / 86_400_000L).toInt().coerceAtLeast(0)
                val age = if (days == 0) android.text.format.DateUtils.getRelativeTimeSpanString(lastBackup,
                    System.currentTimeMillis().coerceAtLeast(lastBackup), 60000L).toString()
                    else pluralStringResource(R.plurals.age_days, days, days)
                Text(if (lastBackup == 0L) stringResource(R.string.never_backed_up) else stringResource(R.string.backup_age, age),
                    style = MaterialTheme.typography.bodyMedium)
                if (prefs.backupDue() != null) Text(stringResource(R.string.overdue_backup), color = MaterialTheme.colorScheme.error)
                Picker(stringResource(R.string.backup_reminder), listOf(0, 7, 14, 30, 90), every, { if (it == 0) stringResource(R.string.never) else pluralStringResource(R.plurals.every_days, it, it) }, false) { prefs.setBackupEvery(it) } }
            SettingRow(R.string.restore, null, !busy, icon = Icons.Outlined.SettingsBackupRestore) { protect { passphraseFor = false } }
            group(R.string.help)
            CheckUpdatesRow()
            var about by rememberSaveable { mutableStateOf(false) }
            SettingRow(R.string.about_app, null, icon = Icons.Outlined.Info) { about = true }
            if (about) AlertDialog({ about = false }, { TextButton({ about = false }) { Text(stringResource(R.string.close)) } }, title = { Text(stringResource(R.string.app_name)) },
                icon = { Box(Modifier.size(64.dp).background(LocalAccents.current.sign, androidx.compose.foundation.shape.RoundedCornerShape(16.dp)), androidx.compose.ui.Alignment.Center) { androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(96.dp)) } },
                text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(stringResource(R.string.version, com.example.hisaabkitaab.BuildConfig.VERSION_NAME)); Text(stringResource(R.string.about_privacy)); Text(stringResource(if (com.example.hisaabkitaab.BuildConfig.CAPTURE) R.string.build_with_capture else R.string.build_without_capture)); Text(stringResource(R.string.received_about)) } })
            // Apart from the rest, and the only thing here that cannot be taken back.
            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), color = LocalAccents.current.rule)
            Row(Modifier.fillMaxWidth().then(if (busy) Modifier else Modifier.clickableRow { protect { deleting = true } }).heightIn(min = 56.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp), androidx.compose.ui.Alignment.CenterVertically) {
                Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error); Text(stringResource(R.string.delete_all), color = MaterialTheme.colorScheme.error) }
        }
    }
    PdfDialogs(vm)
    passphraseFor?.let { create ->
        PassphraseDialog(create, { passphraseFor = null }) {
            vm.passphrase = it; passphraseFor = null
            if (create) backup.launch("hisaab-kitaab-${LocalDate.now()}.hkbk") else openBackup.launch(arrayOf("*/*"))
        }
    }
    restore?.let { c -> RestoreDialog(c, busy, { vm.pendingRestore.value = null }) { vm.confirmRestore() } }
    if (deleting) {
        var typed by remember { mutableStateOf("") }
        AlertDialog({ deleting = false }, { TextButton({ deleting = false; onDeleteAll() }, enabled = typed == "DELETE") { Text(stringResource(R.string.delete_all), color = androidx.compose.material3.MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ deleting = false }) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.delete_all), color = androidx.compose.material3.MaterialTheme.colorScheme.error) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(stringResource(R.string.delete_help)); Text(stringResource(R.string.delete_confirm))
                OutlinedTextField(typed, { typed = it }, singleLine = true) } })
    }
}

@Composable
internal fun RestoreDialog(c: com.example.hisaabkitaab.data.importexport.BackupContents, busy: Boolean, close: () -> Unit, confirm: () -> Unit) = AlertDialog(close, { TextButton(confirm, enabled = !busy) { Text(stringResource(R.string.replace), color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.restore)) },
    text = { val reversed = c.entries.mapNotNull { it.reversesId }.toSet()
        Text(stringResource(R.string.restore_confirm, shortDate(Instant.ofEpochMilli(c.createdAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()),
            c.accounts.count { it.kind.isUserAccount }.let { pluralStringResource(R.plurals.restore_accounts, it, it) },
            c.entries.count { it.reversesId == null && it.id !in reversed }.let { pluralStringResource(R.plurals.event_entries, it, it) })) })

@Composable
internal fun PassphraseDialog(create: Boolean, close: () -> Unit, done: (CharArray) -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    val error = when { create && a.length < BackupCrypto.MIN_PASSPHRASE -> R.string.err_passphrase_short; create && a != b -> R.string.err_passphrase_match; else -> null }
    val keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
    val leavePassphrase = guardDiscard(a.isNotEmpty() || b.isNotEmpty(), close)
    AlertDialog(leavePassphrase, { TextButton({ tried = true; if (error == null && a.isNotEmpty()) done(a.toCharArray()) }) { Text(stringResource(R.string.continue_label)) } },
        dismissButton = { TextButton(leavePassphrase) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(if (create) R.string.backup else R.string.restore)) },
        properties = androidx.compose.ui.window.DialogProperties(securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn),
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(a, { a = it }, label = { Text(stringResource(R.string.passphrase)) }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = keyboard, singleLine = true)
            if (create) OutlinedTextField(b, { b = it }, label = { Text(stringResource(R.string.passphrase_again)) }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = keyboard, singleLine = true)
            if (tried && error != null) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
            if (create) Text(stringResource(R.string.passphrase_note), style = MaterialTheme.typography.bodySmall)
        } })
}

@Composable
private fun ImportForm(vm: DataViewModel, file: CsvFile, accounts: List<AccountBalance>, categories: List<CategoryEntity>, busy: Boolean, dirty: (Boolean) -> Unit = {}) {
    var type by remember(file) { mutableStateOf(AddType.EXPENSE) }
    val m = file.mapping
    var amountCol by remember(file) { mutableStateOf(m?.amount) }
    var dateCol by remember(file) { mutableStateOf(m?.date) }
    var titleCol by remember(file) { mutableStateOf(m?.title) }
    var categoryCol by remember(file) { mutableStateOf(m?.category) }
    var accountCol by remember(file) { mutableStateOf(m?.account) }
    var notesCol by remember(file) { mutableStateOf(m?.notes) }
    var showColumns by remember(file) { mutableStateOf(m == null) }
    val styles = remember(file, dateCol) { dateCol?.let { ImportPlanner.dateStyles(file.rows, it) }.orEmpty() }
    var style by remember(file, dateCol) { mutableStateOf(styles.singleOrNull()) }
    val a = amountCol; val d = dateCol
    val mapping = if (a != null && d != null) ColumnMapping(a, d, titleCol, categoryCol, accountCol, notesCol) else null
    val chosen = remember(file) { mutableStateMapOf<String?, String>() }
    val selections = listOf(type, amountCol, dateCol, titleCol, categoryCol, accountCol, notesCol, style, chosen.toMap())
    val original = remember(file) { selections }
    androidx.compose.runtime.SideEffect { dirty(selections != original) }
    val plan = remember(file, type, style, mapping) { mapping?.let { map -> style?.let { ImportPlanner.plan(file.rows, map, it, type.name) } } }
    val usable = accounts.filter { type != AddType.INCOME || it.kind.isLiquid }
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.import_as))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(type == AddType.EXPENSE, { type = AddType.EXPENSE }, { Text(stringResource(R.string.import_expenses)) })
            FilterChip(type == AddType.INCOME, { type = AddType.INCOME; chosen.clear() }, { Text(stringResource(R.string.import_income)) })
        }
        TextButton({ showColumns = !showColumns }) { Text(stringResource(if (showColumns) R.string.hide_columns else R.string.choose_columns)) }
        if (showColumns) {
            val none = stringResource(R.string.not_used)
            val columns = file.header.indices.toList()
            val name: @Composable (Int?) -> String = { i -> if (i == null) none else file.header[i].ifBlank { "${i + 1}" } }
            Picker(stringResource(R.string.amount), columns, amountCol, { name(it) }, amountCol == null) { amountCol = it }
            Picker(stringResource(R.string.date), columns, dateCol, { name(it) }, dateCol == null) { dateCol = it }
            Picker(stringResource(R.string.column_title), listOf<Int?>(null) + columns, titleCol, name, false) { titleCol = it }
            Picker(stringResource(R.string.category), listOf<Int?>(null) + columns, categoryCol, name, false) { categoryCol = it }
            Picker(stringResource(R.string.account), listOf<Int?>(null) + columns, accountCol, name, false) { accountCol = it; chosen.clear() }
            Picker(stringResource(R.string.notes), listOf<Int?>(null) + columns, notesCol, name, false) { notesCol = it }
        }
        if (d != null && styles.isEmpty()) Text(stringResource(R.string.date_none), color = MaterialTheme.colorScheme.error)
        if (d != null && styles.size > 1) {
            Text(stringResource(R.string.date_ambiguous, file.rows.firstNotNullOf { it.getOrNull(d)?.takeIf(String::isNotBlank) }))
            Picker(stringResource(R.string.date_format), styles, style, { stringResource(when (it) { DateStyle.ISO -> R.string.style_iso
                DateStyle.LONG -> R.string.style_long; DateStyle.DAY_FIRST -> R.string.style_day; DateStyle.MONTH_FIRST -> R.string.style_month }) }, false) { style = it }
        }
        if (plan == null) return@Column
        val labels = plan.valid.map { it.account }.distinct()
        labels.forEach { label -> Picker(label?.let { stringResource(R.string.account_for, it) } ?: stringResource(R.string.default_account), usable, usable.find { it.id == chosen[label] }, { it.name }, false) { chosen[label] = it.id } }
        if (plan.valid.isNotEmpty()) {
            Text(stringResource(R.string.import_preview, plan.valid.size, formatPkr(plan.valid.sumOf { it.amountMinor }), plan.valid.minOf { it.date }.toString(), plan.valid.maxOf { it.date }.toString()), style = MaterialTheme.typography.titleMedium)
            plan.valid.take(5).forEach { Text("${it.date}  ${it.title}  ${formatPkr(it.amountMinor)}", style = MaterialTheme.typography.bodyMedium) }
        }
        if (plan.invalid.isNotEmpty()) Text(stringResource(R.string.import_invalid, plan.invalid.size, plan.invalid.take(10).joinToString { it.first.toString() } + if (plan.invalid.size > 10) "…" else ""), color = MaterialTheme.colorScheme.error)
        val direction = if (type == AddType.INCOME) CategoryDirection.INCOME else CategoryDirection.EXPENSE
        val known = categories.filter { it.direction == direction }.map { it.name.lowercase() }.toSet()
        val fresh = plan.valid.mapNotNull { it.category }.distinctBy { it.lowercase() }.filter { it.lowercase() !in known }
        if (fresh.isNotEmpty()) Text(stringResource(R.string.import_new_categories, fresh.joinToString()))
        val rules by vm.rules.collectAsStateWithLifecycle()
        val blank = plan.valid.filter { it.category == null }
        val byRule = blank.count { vm.ruleCategory(rules, it, type, categories) != null }
        if (byRule > 0) Text(pluralStringResource(R.plurals.import_by_rule, byRule, byRule))
        if (blank.size > byRule) Text(stringResource(R.string.import_no_category))
        Text(stringResource(R.string.import_balance_note), style = MaterialTheme.typography.bodySmall)
        Button({ vm.import(plan, type, chosen.toMap()) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy && plan.valid.isNotEmpty() && labels.all { it in chosen }) { Text(stringResource(R.string.import_now)) }
    }
}
