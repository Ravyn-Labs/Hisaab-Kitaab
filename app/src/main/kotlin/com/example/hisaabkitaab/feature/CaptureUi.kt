package com.example.hisaabkitaab.feature

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.domain.capture.BankSender
import com.example.hisaabkitaab.domain.capture.BankSenders
import com.example.hisaabkitaab.domain.capture.Proof
import com.example.hisaabkitaab.domain.capture.SmsSender
import com.example.hisaabkitaab.domain.ledger.AccountKind
import com.example.hisaabkitaab.platform.notifications.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Names of apps on this phone. */
object AppFaces {
    fun label(context: Context, name: String): String? = try { context.packageManager.run { getApplicationLabel(getApplicationInfo(name, 0)).toString() } } catch (_: PackageManager.NameNotFoundException) { null }
}

/** The app's own icon when it is on this phone, else the bank's initials, else a plain sign. */
@Composable
fun SourceIcon(bank: BankSender?, app: String?) { val context = LocalContext.current
    val icon by produceState(null as ImageBitmap?, bank, app) { value = withContext(Dispatchers.IO) { BankFace.of(context, bank, app)?.asImageBitmap() } }
    val shown = icon
    if (shown != null) Image(shown, null, Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)))
    else if (bank != null) InstitutionIcon(bank.name, AccountKind.BANK)
    else Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(LocalAccents.current.tile), Alignment.Center) { Icon(Icons.Outlined.Sms, null, Modifier.size(20.dp)) }
}

/** Opens a system screen. False where the phone has none. */
private fun Context.go(vararg intents: Intent): Boolean = intents.any { try { startActivity(it); true } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false } }
private fun Context.openAccess() = go(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), Intent(Settings.ACTION_SETTINGS))
private fun Context.openAppSettings() = go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)), Intent(Settings.ACTION_SETTINGS))

/** Everything the two places that show capture need: what is installed, what is ticked, and how it is going. */
@Stable
class CaptureView(val apps: List<SourceApp>?, val banks: List<BankSender>, val sources: Sources, val status: CaptureStatus)

@Composable
private fun captureView(settings: CaptureSettings, accounts: List<String>): CaptureView {
    val enabled by settings.enabled.collectAsStateWithLifecycle(); val packages by settings.packages.collectAsStateWithLifecycle(); val senders by settings.senders.collectAsStateWithLifecycle(); val declined by settings.declined.collectAsStateWithLifecycle()
    val link by CaptureLink.state.collectAsStateWithLifecycle(); val context = LocalContext.current
    var access by remember { mutableStateOf(settings.hasAccess()) }; var visit by remember { mutableIntStateOf(0) }
    // Coming back from Android's settings, or from installing an app, may have changed both.
    LifecycleResumeEffect(Unit) { access = settings.hasAccess(); visit++; CaptureLink.reconnect(context); onPauseOrDispose { } }
    val apps by produceState<List<SourceApp>?>(null, visit) { value = withContext(Dispatchers.IO) { settings.installedApps() } }
    val banks = remember(accounts) { BankSenders.among(accounts) }
    val sources = remember(apps, banks, packages, senders, declined, enabled) { settings.sources(banks, apps.orEmpty().map { it.packageName }.toSet()) }
    return CaptureView(apps, banks, sources, CaptureLink.status(enabled, access, sources.any, link))
}

/** Tick boxes for the apps of the user's own banks, any other app, and the SMS senders. The same in first launch and in Settings. */
@Composable
private fun SourcePicker(settings: CaptureSettings, v: CaptureView) {
    var choosing by rememberSaveable { mutableStateOf(false) }; var senders by rememberSaveable { mutableStateOf(false) }
    val declined by settings.declined.collectAsStateWithLifecycle()
    val soft = MaterialTheme.colorScheme.onSurfaceVariant; val installed = v.apps?.associateBy { it.packageName }.orEmpty()
    @Composable fun tick(bank: BankSender?, app: String?, name: String, note: String?, on: Boolean, enabled: Boolean, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().toggleable(on, enabled, Role.Checkbox) { set(it) }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        SourceIcon(bank, app)
        Column(Modifier.weight(1f)) { Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = if (enabled) MaterialTheme.colorScheme.onSurface else soft); if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = soft) }
        if (enabled) Checkbox(on, null, colors = CheckboxDefaults.colors(LocalAccents.current.income, checkmarkColor = LocalAccents.current.onIncome))
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(vertical = 8.dp)) {
        Text(stringResource(R.string.capture_apps), Modifier.padding(horizontal = 16.dp, vertical = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        val own = v.banks.flatMap { b -> b.packages.filter { it in installed || it in v.sources.apps }.ifEmpty { b.packages.take(1) }.map { b to it } } // One bank may have an old and a new app.
        if (v.apps == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
        else {
            own.forEach { (b, p) -> val here = p in installed; val on = p in v.sources.apps
                tick(b, p, b.name, if (!here) stringResource(R.string.app_not_here) else if (!on && settings.settled && "app:$p" !in declined) stringResource(R.string.app_new) else null, on && here, here) { settings.setPackage(p, it) } }
            // Anything else the user chose by hand.
            (v.sources.apps - own.map { it.second }.toSet()).sortedBy { installed[it]?.label ?: it }.forEach { p -> tick(null, p, installed[p]?.label ?: p, if (p !in installed) stringResource(R.string.app_not_here) else null, true, true) { settings.setPackage(p, it) } }
            Row(Modifier.fillMaxWidth().clickableRow { choosing = true }.heightIn(min = 48.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Icons.Outlined.Add, null, Modifier.padding(horizontal = 8.dp).size(20.dp), MaterialTheme.colorScheme.primary); Text(stringResource(R.string.more_apps), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold) }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = LocalAccents.current.rule)
        Row(Modifier.fillMaxWidth().clickableRow { senders = true }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(stringResource(R.string.capture_senders), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val names = v.sources.senders.map { s -> BankSenders.ofSender(s)?.name ?: s }.distinct().sorted()
                Text(if (names.isEmpty()) stringResource(R.string.senders_none) else names.joinToString(), style = MaterialTheme.typography.bodyMedium, color = soft) }
            Text(stringResource(R.string.review), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
    }
    if (senders) SendersDialog(v.sources.senders, v.banks, settings::setBank, settings::addSender, settings::removeSender) { senders = false }
    if (choosing) AlertDialog({ choosing = false }, { TextButton({ choosing = false }) { Text(stringResource(R.string.close)) } }, title = { Text(stringResource(R.string.capture_apps)) }, text = {
        Column { Text(stringResource(R.string.capture_unverified), style = MaterialTheme.typography.bodyMedium)
            LazyColumn(Modifier.heightIn(max = 360.dp)) { items(v.apps.orEmpty(), key = { it.packageName }) { a -> val on = a.packageName in v.sources.apps
                ListItem({ Text(a.label) }, Modifier.toggleable(on, role = Role.Checkbox) { settings.setPackage(a.packageName, it) }, trailingContent = { Checkbox(on, null) }, colors = ListItemDefaults.colors(MaterialTheme.colorScheme.surfaceContainerHigh)) } } }
    })
}

/** The last thing shown before Android's own question: exactly what will be read and what happens to it. */
@Composable
private fun Agreement() = Text(stringResource(R.string.capture_agree), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun statusText(s: CaptureStatus) = stringResource(when (s) { CaptureStatus.OFF -> R.string.capture_off; CaptureStatus.NEEDS_ACCESS -> R.string.capture_no_access; CaptureStatus.NO_SOURCES -> R.string.capture_no_apps
    CaptureStatus.CONNECTING -> R.string.status_connecting; CaptureStatus.CONNECTED -> R.string.status_connected; CaptureStatus.NEEDS_ATTENTION -> R.string.status_attention })

/** What to do next when it is on but not working yet. Nothing here is needed to use the rest of the app. */
@Composable
private fun StatusHelp(settings: CaptureSettings, v: CaptureView) { val context = LocalContext.current
    if (v.status == CaptureStatus.NEEDS_ACCESS) SettingRow(R.string.capture_access, R.string.capture_access_help, icon = Icons.Outlined.Key) { context.openAccess() }
    if (v.status == CaptureStatus.NEEDS_ATTENTION) {
        SettingRow(R.string.check_again, R.string.status_attention_help, icon = Icons.Outlined.Refresh) { CaptureLink.stop(); CaptureLink.reconnect(context) }
        SettingRow(R.string.phone_settings, null, icon = Icons.Outlined.PhoneAndroid) { context.openAppSettings() }
    }
    if (v.status != CaptureStatus.OFF && v.status != CaptureStatus.NEEDS_ACCESS) { var open by rememberSaveable { mutableStateOf(false) }
        val steps = careSteps(settings); val left = steps.count { !it.done }
        // Shown by itself once, right after access was given: that is when it is easiest to finish.
        LaunchedEffect(steps.isNotEmpty()) { if (left > 0 && !settings.careLater.value && settings.cared.value.isEmpty()) open = true }
        if (steps.isNotEmpty()) ListItem({ Text(stringResource(R.string.care_title)) }, Modifier.clickableRow { open = true }, supportingContent = { Text(if (steps.all { it.answer == Answer.ON }) stringResource(R.string.care_all) else if (left == 0) stringResource(R.string.care_silent) else androidx.compose.ui.res.pluralStringResource(R.plurals.care_left, left, left)) },
            leadingContent = { Icon(if (left == 0) Icons.Outlined.CheckCircle else Icons.Outlined.BatteryAlert, null, tint = if (left == 0) LocalAccents.current.income else MaterialTheme.colorScheme.error) }, colors = ListItemDefaults.colors(MaterialTheme.colorScheme.background))
        if (open) CareDialog(settings) { open = false } }
}

/** The settings this phone needs, looked at again each time the app comes back from them. */
@Composable
fun careSteps(settings: CaptureSettings): List<CareStep> { val context = LocalContext.current; val said by settings.cared.collectAsStateWithLifecycle(); var visit by remember { mutableIntStateOf(0) }
    var again by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { again++; visit++; onPauseOrDispose { } }
    LaunchedEffect(again) { kotlinx.coroutines.delay(1_200); visit++ } // Xiaomi may write the change down a moment later.
    return remember(said, visit) { PhoneCare.steps(context, said) } }

/** Something on this phone may stop alerts and the user has not said to leave it. */
@Composable
fun careNeeded(settings: CaptureSettings): Boolean { val on by settings.enabled.collectAsStateWithLifecycle(); val later by settings.careLater.collectAsStateWithLifecycle(); val steps = careSteps(settings)
    return com.example.hisaabkitaab.BuildConfig.CAPTURE && on && settings.hasAccess() && !later && steps.any { !it.done } }

/** One setting after the other, each with a button to its page. The phone is asked how each is set, so there is nothing to confirm. */
@Composable
fun CareDialog(settings: CaptureSettings, close: () -> Unit) { val context = LocalContext.current; val steps = careSteps(settings); val left = steps.any { !it.done }
    AlertDialog(close, { TextButton({ if (left) settings.setCareLater(true); close() }) { Text(stringResource(if (left) R.string.care_later else R.string.done)) } },
        title = { Text(stringResource(R.string.care_title)) }, text = { Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(20.dp)) {
            Text(stringResource(R.string.care_intro))
            steps.forEachIndexed { i, s -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (s.answer == Answer.ON) Icon(Icons.Outlined.CheckCircle, null, tint = LocalAccents.current.income) else Text("${i + 1}", Modifier.width(24.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text(stringResource(s.title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (s.answer != Answer.UNKNOWN) Text(stringResource(if (s.answer == Answer.ON) R.string.care_on else R.string.care_off), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontWeight = FontWeight.SemiBold, color = if (s.answer == Answer.ON) LocalAccents.current.income else MaterialTheme.colorScheme.error) }
                if (s.answer != Answer.ON) { Text(stringResource(s.text)); if (s.done) Text(stringResource(R.string.care_silent), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button({ if (context.go(*s.open.toTypedArray())) settings.careOpened(s.id) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.open_settings)) } }
            } }
            Text(stringResource(R.string.care_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } })
}

/** Being reminded is separate from reading alerts, and is asked for by itself. Without it alerts simply wait in Review. */
@Composable
private fun Reminders() { val context = LocalContext.current
    fun allowed() = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
    var on by remember { mutableStateOf(allowed()) }; LifecycleResumeEffect(Unit) { on = allowed(); onPauseOrDispose { } }
    fun settings() = context.go(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName), Intent(Settings.ACTION_SETTINGS))
    val ask = rememberLauncherForActivityResult(RequestPermission()) { ok -> on = allowed(); if (!ok) settings() }
    SettingRow(R.string.capture_prompts, if (on) R.string.reminders_on else R.string.reminders_off, icon = Icons.Outlined.MarkChatUnread) {
        if (!on && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else settings() }
}

/** The part of Settings about capture. */
@Composable
fun CaptureSection(settings: CaptureSettings, accounts: List<String>) { val context = LocalContext.current
    val v = captureView(settings, accounts); val on = v.status != CaptureStatus.OFF
    var agreeing by rememberSaveable { mutableStateOf(false) }
    ListItem({ Text(stringResource(R.string.capture)) }, Modifier.clickableRow { if (on) settings.setEnabled(false) else agreeing = !agreeing }, supportingContent = { Text(statusText(v.status), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) },
        leadingContent = { Icon(Icons.Outlined.NotificationsActive, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }, trailingContent = { Switch(on, null) }, colors = ListItemDefaults.colors(MaterialTheme.colorScheme.background))
    if (on) { StatusHelp(settings, v); SourcePicker(settings, v); Reminders() }
    else if (agreeing) Column(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(12.dp)) {
        SourcePicker(settings, v); Agreement()
        AgreeButtons(v, { agreeing = false }) { agreeing = false; settings.agree(v.sources); if (!settings.hasAccess()) context.openAccess() }
    }
}

@Composable
private fun AgreeButtons(v: CaptureView, no: () -> Unit, yes: () -> Unit) = Column(Modifier.padding(horizontal = 20.dp)) {
    Button(yes, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = v.apps != null && v.sources.any) { Text(stringResource(if (v.apps == null || v.sources.any) R.string.to_access else R.string.pick_one)) }
    TextButton(no, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.not_now)) }
}

/** The last step of first launch. Everything on it can be skipped. */
@Composable
fun ColumnScope.CaptureSetup(settings: CaptureSettings, accounts: List<String>, demo: @Composable () -> Unit, done: () -> Unit) { val context = LocalContext.current
    val v = captureView(settings, accounts); val on = v.status != CaptureStatus.OFF
    Column(Modifier.weight(1f).verticalScrollable(), Arrangement.spacedBy(12.dp)) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(stringResource(if (on) R.string.auto_capture else R.string.check_sources), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(if (on) statusText(v.status) else stringResource(if (v.sources.apps.isNotEmpty()) R.string.sources_found else R.string.sources_none), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (on) StatusHelp(settings, v)
        SourcePicker(settings, v)
        if (on) Reminders() else Agreement()
        demo()
    }
    Column(Modifier.padding(vertical = 8.dp)) {
        if (on) Button(done, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).heightIn(min = 52.dp)) { Text(stringResource(R.string.finish_setup)) }
        else AgreeButtons(v, done) { settings.agree(v.sources); if (!settings.hasAccess()) context.openAccess() }
    }
}

@Composable private fun Modifier.verticalScrollable() = this.then(Modifier.verticalScroll(rememberScrollState()))

@Composable
private fun SendersDialog(senders: Set<String>, yours: List<BankSender>, set: (BankSender, Boolean) -> Unit, add: (String) -> Boolean, remove: (String) -> Unit, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val usable = SmsSender.normalize(name).isNotEmpty(); val known = SmsSender.matches(name, senders)
    val submit = { if (add(name)) name = "" }
    // Closing with a sender still typed would lose it unnoticed, so the button adds it first.
    AlertDialog({ if (!usable || known) close() }, { if (usable && !known) TextButton(submit) { Text(stringResource(R.string.add)) } else TextButton(close) { Text(stringResource(R.string.close)) } },
        dismissButton = { if (usable && !known) TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.capture_senders)) }, text = {
        // One list, so everything can be scrolled to when the keyboard leaves little room.
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("name") { OutlinedTextField(name, { name = it.take(SmsSender.MAX) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.capture_sender)) }, singleLine = true, isError = known,
                supportingText = if (known) { { Text(stringResource(R.string.capture_sender_known)) } } else null, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { submit() })) }
            items(senders.filter { BankSenders.ofSender(it) == null }.sortedBy { it.lowercase() }, key = { "s$it" }) { s ->
                ListItem({ Text(s) }, trailingContent = { TextButton({ remove(s) }) { Text(stringResource(R.string.remove)) } }, colors = ListItemDefaults.colors(MaterialTheme.colorScheme.surfaceContainerHigh)) }
            item("explain") { Text(stringResource(R.string.capture_senders_explain), style = MaterialTheme.typography.bodySmall) }
            fun banks(title: Int, list: List<BankSender>) { if (list.isEmpty()) return
                item("t$title") { Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall) }
                items(list, key = { it.name }) { b -> val on = b.senders.any { SmsSender.matches(it, senders) }
                    val note = when (b.proof) { Proof.ALERTS -> null; Proof.OWN_NUMBER -> stringResource(R.string.sender_own); Proof.LISTED -> stringResource(R.string.sender_listed) }
                    ListItem({ Text(b.name) }, Modifier.toggleable(on, role = Role.Checkbox) { set(b, it) }, supportingContent = { Text(listOfNotNull(b.senders.joinToString(), note).joinToString("\n")) }, trailingContent = { Checkbox(on, null) }, colors = ListItemDefaults.colors(MaterialTheme.colorScheme.surfaceContainerHigh)) } }
            banks(R.string.sender_yours, yours.filter { it.senders.isNotEmpty() }); banks(R.string.sender_banks, BankSenders.all.filter { it.senders.isNotEmpty() } - yours.toSet())
        }
    })
}
