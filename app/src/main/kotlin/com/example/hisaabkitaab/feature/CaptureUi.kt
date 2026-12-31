package com.example.hisaabkitaab.feature

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.NotificationPrompt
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
fun SourceIcon(bank: BankSender?, app: String?, size: androidx.compose.ui.unit.Dp = 36.dp) { val context = LocalContext.current
    val icon by produceState(null as ImageBitmap?, bank, app) { value = withContext(Dispatchers.IO) { BankFace.of(context, bank, app)?.asImageBitmap() } }
    val shown = icon
    if (shown != null) Image(shown, null, Modifier.size(size).clip(RoundedCornerShape(size * .28f)))
    else if (bank != null) InstitutionIcon(bank.name, AccountKind.BANK, size)
    else Box(Modifier.size(size).clip(RoundedCornerShape(size * .28f)).background(LocalAccents.current.tile), Alignment.Center) { Icon(Icons.Outlined.Sms, null, Modifier.size(size * .55f)) }
}

/** Opens a system screen. False where the phone has none. */
private fun Context.go(vararg intents: Intent): Boolean = intents.any { try { startActivity(it); true } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false } }
private fun Context.openAccess() {
    if (Build.VERSION.SDK_INT >= 30 && go(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, CaptureSettings.component(this).flattenToString()))) return
    go(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), Intent(Settings.ACTION_SETTINGS))
}
internal fun Context.openAppSettings() = go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)), Intent(Settings.ACTION_SETTINGS))

/** Everything the two places that show capture need: what is installed, what is ticked, and how it is going. */
@Stable
class CaptureView(val apps: List<SourceApp>?, val banks: List<BankSender>, val sources: Sources, val status: CaptureStatus)

@Composable
private fun captureView(settings: CaptureSettings, accounts: List<String>, setup: Boolean = false): CaptureView {
    val enabled by settings.enabled.collectAsStateWithLifecycle(); val packages by settings.packages.collectAsStateWithLifecycle(); val senders by settings.senders.collectAsStateWithLifecycle()
    val link by CaptureLink.state.collectAsStateWithLifecycle(); val context = LocalContext.current
    var access by remember { mutableStateOf(settings.hasAccess()) }; var visit by remember { mutableIntStateOf(0) }
    // Coming back from Android's settings, or from installing an app, may have changed both.
    LifecycleResumeEffect(Unit) { access = settings.hasAccess(); visit++; CaptureLink.reconnect(context); onPauseOrDispose { } }
    val apps by produceState<List<SourceApp>?>(null, visit) { value = withContext(Dispatchers.IO) { settings.installedApps() } }
    val banks = remember(accounts, apps, setup) {
        // Installed banks remain available through Add a bank without joining the initial selection.
        if (setup) BankSenders.among(accounts)
        else BankSenders.among(accounts, apps.orEmpty().map { it.packageName }.toSet())
    }
    val saved = Sources(packages, senders)
    val sources = if (setup && !enabled && !settings.settled) {
        val declined by settings.declined.collectAsStateWithLifecycle()
        saved.withInitialSms(banks, declined)
    } else saved
    return CaptureView(apps, banks, sources, CaptureLink.status(enabled, access, sources.any, link))
}

/** In Settings every source is explicit, even if the user skipped notification setup. */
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
                tick(b, p, b.name, if (!here) stringResource(R.string.app_not_here) else if (!on && settings.settled && "app:$p" !in declined) stringResource(R.string.app_new) else null, on, here || on) { settings.setPackage(p, it) } }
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
        for (bank in v.banks) for (sender in bank.senders) {
            tick(bank, bank.packages.firstOrNull { it in installed }, bank.name, senderNote(bank, sender),
                SmsSender.matches(sender, v.sources.senders), true) { settings.setSender(sender, it) }
        }
    }
    if (senders) SendersDialog(v.sources.senders, v.banks, settings::setSender, settings::addSender, settings::removeSender) { senders = false }
    if (choosing) AppsDialog(settings, v) { choosing = false }
}

@Composable
private fun AppsDialog(settings: CaptureSettings, v: CaptureView, close: () -> Unit) = AlertDialog(close, { TextButton(close) { Text(stringResource(R.string.close)) } }, title = { Text(stringResource(R.string.capture_apps)) }, text = {
    // Banks, microfinance banks and wallets only. Their packages are known exactly, so no other app can be read by mistake.
    val found = v.apps.orEmpty().mapNotNull { x -> BankSenders.ofPackage(x.packageName)?.let { it to x } }.sortedBy { it.first.name.lowercase() }
    if (found.isEmpty()) Text(stringResource(R.string.no_bank_apps))
    else LazyColumn(Modifier.heightIn(max = 420.dp)) { items(found, key = { it.second.packageName }) { (b, x) -> val on = x.packageName in v.sources.apps
        ListItem({ Text(b.name) }, Modifier.toggleable(on, role = Role.Checkbox) { settings.setPackage(x.packageName, it) }, supportingContent = if (x.label != b.name) ({ Text(x.label) }) else null, leadingContent = { SourceIcon(b, x.packageName) }, trailingContent = { Checkbox(on, null) }, colors = ListItemDefaults.colors(MaterialTheme.colorScheme.surfaceContainerHigh)) } }
})

/** The last thing shown before Android's own question: exactly what will be read and what happens to it. */
@Composable
private fun Agreement() = Text(stringResource(R.string.capture_agree), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun statusText(s: CaptureStatus) = stringResource(when (s) { CaptureStatus.OFF -> R.string.capture_off; CaptureStatus.NEEDS_ACCESS -> R.string.capture_no_access; CaptureStatus.NO_SOURCES -> R.string.capture_no_apps
    CaptureStatus.ON -> R.string.capture_on; CaptureStatus.NOT_PASSED -> R.string.capture_not_passed })

/** What to do next when it is on but not working yet. Nothing here is needed to use the rest of the app. */
@Composable
private fun StatusHelp(settings: CaptureSettings, v: CaptureView, autoCare: Boolean) { val context = LocalContext.current
    if (v.status == CaptureStatus.NEEDS_ACCESS) {
        SettingRow(R.string.capture_access, R.string.capture_access_help, icon = Icons.Outlined.Key) { context.openAccess() }
        Column(Modifier.padding(horizontal = 20.dp)) { RestrictedSettingsHelp() }
    }
    if (v.status != CaptureStatus.OFF && v.status != CaptureStatus.NEEDS_ACCESS) { var open by rememberSaveable { mutableStateOf(false) }
        val steps = careSteps(settings); val left = steps.count { !it.done }
        // Shown by itself once, right after access was given: that is when it is easiest to finish.
        LaunchedEffect(steps.isNotEmpty(), autoCare) { if (autoCare && left > 0 && !settings.careLater.value && settings.cared.value.isEmpty()) open = true }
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

@Composable
private fun RestrictedSettingsHelp() {
    if (Build.VERSION.SDK_INT < 33) return
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.capture_restricted_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.capture_restricted_help), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton({ context.openAppSettings() }) { Text(stringResource(R.string.capture_app_info)) }
    }
}

@Composable
private fun CapturePermissions(settings: CaptureSettings, v: CaptureView, reminders: ReminderPermission, offerPrompts: Boolean = true) {
    val ready = v.status != CaptureStatus.NEEDS_ACCESS && v.status != CaptureStatus.OFF
    val offerReminders = offerPrompts && ready && reminders.offer
    if (offerReminders) NotificationChoice(NotificationPrompt.REMINDERS, reminders.open, reminders.defer)
    StatusHelp(settings, v, autoCare = offerPrompts && !offerReminders && !reminders.opening)
}

@Composable
private fun Reminders(reminders: ReminderPermission) {
    SettingRow(R.string.capture_prompts, if (reminders.allowed) R.string.reminders_on else R.string.reminders_off,
        enabled = !reminders.opening, icon = Icons.Outlined.MarkChatUnread, onClick = reminders.open)
}

/** The part of Settings about capture. */
@Composable
internal fun CaptureSection(settings: CaptureSettings, accounts: List<String>, reminders: ReminderPermission, startConsent: Boolean = false) { val context = LocalContext.current
    val v = captureView(settings, accounts)
    val active = v.status != CaptureStatus.OFF && v.status != CaptureStatus.NEEDS_ACCESS
    var agreeing by rememberSaveable { mutableStateOf(false) }
    var requested by rememberSaveable { mutableStateOf(startConsent) }

    fun enable() {
        if (!settings.settled || !v.sources.any) {
            agreeing = true
            return
        }
        if (!settings.enabled.value) settings.setEnabled(true)
        if (!settings.hasAccess()) context.openAccess()
    }

    // Consume the Home prompt once. Returning from Android without granting must not reopen it.
    LaunchedEffect(requested) {
        if (requested) {
            requested = false
            if (!active) enable()
        }
    }
    ListItem(
        { Text(stringResource(R.string.capture)) },
        Modifier.toggleable(active, role = Role.Switch) { if (it) enable() else settings.setEnabled(false) },
        supportingContent = { Text(statusText(v.status), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) },
        leadingContent = { Icon(Icons.Outlined.NotificationsActive, null, tint = if (v.status == CaptureStatus.ON || v.status == CaptureStatus.OFF) MaterialTheme.colorScheme.onSurfaceVariant else androidx.compose.ui.graphics.Color(0xFFD58A00)) },
        trailingContent = { Switch(active, null) },
        colors = ListItemDefaults.colors(MaterialTheme.colorScheme.background)
    )
    if (v.status != CaptureStatus.OFF) {
        CapturePermissions(settings, v, reminders)
        if (!active) {
            TextButton({ settings.setEnabled(false) }, Modifier.padding(horizontal = 12.dp)) {
                Text(stringResource(R.string.capture_stop))
            }
        }
        SourcePicker(settings, v)
    }
    if (agreeing) {
        val canContinue = v.apps != null && v.sources.any
        AlertDialog(
            onDismissRequest = { agreeing = false },
            title = { Text(stringResource(R.string.prompt_capture_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Agreement()
                    SourcePicker(settings, v)
                }
            },
            confirmButton = {
                TextButton({
                    agreeing = false
                    settings.agree(v.sources)
                    if (!settings.hasAccess()) context.openAccess()
                }, enabled = canContinue) {
                    Text(stringResource(when {
                        v.apps != null && !v.sources.any -> R.string.pick_one
                        settings.hasAccess() -> R.string.prompt_turn_on
                        else -> R.string.switch_open
                    }))
                }
            },
            dismissButton = { TextButton({ agreeing = false }) { Text(stringResource(R.string.not_now)) } }
        )
    }
    Reminders(reminders)
}

/** The last step of first launch: what it does, whose alerts, and the one switch in Android. One question on each page, and all of it can be left for later. */
@Composable
internal fun ColumnScope.CaptureSetup(settings: CaptureSettings, accounts: List<String>, reminders: ReminderPermission, offerPrompts: Boolean, back: () -> Unit, done: () -> Unit) { val context = LocalContext.current
    val v = captureView(settings, accounts, setup = true); val on = v.status != CaptureStatus.OFF; val missing = v.status == CaptureStatus.NEEDS_ACCESS
    var page by rememberSaveable { mutableIntStateOf(if (missing) 2 else 0) }
    BackHandler(page > 0 && (!on || missing)) { page-- }
    if (on && !missing) {
        Column(Modifier.weight(1f).verticalScrollable(), Arrangement.spacedBy(12.dp)) {
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 20.dp), Arrangement.spacedBy(6.dp)) {
                if (v.status == CaptureStatus.ON) Icon(Icons.Outlined.CheckCircle, null, Modifier.lands().size(44.dp), LocalAccents.current.income)
                PageText(stringResource(if (v.status == CaptureStatus.ON) R.string.all_set else R.string.auto_capture), statusText(v.status)) }
            CapturePermissions(settings, v, reminders, offerPrompts); Reminders(reminders)
        }
        return PageButtons(R.string.finish_setup, true, done, null) { }
    }
    // The next page comes from the side it lies on, and the one before goes back the way it came.
    AnimatedContent(page, Modifier.weight(1f), { val way = if (targetState > initialState) 1 else -1
        slideInHorizontally(tween(240)) { way * it / 10 } + fadeIn(tween(200)) togetherWith slideOutHorizontally(tween(160)) { -way * it / 10 } + fadeOut(tween(120)) }, label = "page") { page ->
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(16.dp)) {
        if (page == 0) IconButton(back, Modifier.offset(x = (-12).dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } else Spacer(Modifier.height(32.dp))
        when (page) {
            0 -> { PageText(stringResource(R.string.intro_title), stringResource(R.string.intro_body)); Example()
                Point(Icons.Outlined.Check, R.string.intro_approve, R.string.intro_approve_help); Point(Icons.Outlined.Lock, R.string.intro_private, R.string.intro_private_help); Point(Icons.Outlined.PowerSettingsNew, R.string.intro_off, R.string.intro_off_help) }
            1 -> { PageText(stringResource(R.string.banks_title), stringResource(R.string.banks_body)); BankSwitches(settings, v) }
            else -> {
                PageText(stringResource(R.string.switch_title), stringResource(R.string.switch_body))
                ExampleSwitch()
                Text(stringResource(R.string.switch_explain), color = MaterialTheme.colorScheme.onSurfaceVariant)
                RestrictedSettingsHelp()
            }
        }
        Spacer(Modifier.height(4.dp))
    } }
    val at = stringResource(R.string.page_of, page + 1, 3)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clearAndSetSemantics { contentDescription = at; liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        repeat(3) { i -> val wide by animateDpAsState(if (i == page) 20.dp else 6.dp, tween(200), label = "dot"); Box(Modifier.size(wide, 6.dp).background(if (i == page) LocalAccents.current.go else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(3.dp))) } }
    when (page) {
        0 -> PageButtons(R.string.intro_set_up, true, { page = 1 }, R.string.not_now, done)
        1 -> PageButtons(if (v.apps == null || v.sources.any) R.string.continue_label else R.string.pick_one, v.apps != null && v.sources.any, { page = 2 }, R.string.back) { page = 0 }
        // Consent is given here, on the page that says what Android opens up and what is done with it.
        else -> PageButtons(R.string.switch_open, v.apps != null && v.sources.any, { if (!on) settings.agree(v.sources); if (!settings.hasAccess()) context.openAccess() }, if (missing) R.string.not_now else R.string.back) { if (missing) done() else page = 1 }
    }
}

@Composable
private fun PageText(title: String, text: String) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PageButtons(label: Int, enabled: Boolean, go: () -> Unit, other: Int?, onOther: () -> Unit) = Column(Modifier.padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 8.dp)) {
    GoButton(stringResource(label), enabled, onClick = go); if (other != null) TextButton(onOther, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(other), fontWeight = FontWeight.SemiBold) } }

@Composable
private fun Point(icon: androidx.compose.ui.graphics.vector.ImageVector, title: Int, text: Int) = Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Box(Modifier.size(40.dp).background(LocalAccents.current.tile, RoundedCornerShape(12.dp)), Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), LocalAccents.current.go) }
    Column(Modifier.weight(1f)) { Text(stringResource(title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold); Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }

/** What an alert looks like once it is here. Invented, and nothing is recorded. */
@Composable
private fun Example() { val example = stringResource(R.string.example)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(14.dp).semantics(mergeDescendants = true) { contentDescription = example }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        SourceIcon(BankSenders.of("Meezan Bank"), null, 40.dp)
        Column(Modifier.weight(1f)) { Text("Campus Cafe", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium); Text(stringResource(R.string.intro_now), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text("−1,250", style = MaterialTheme.typography.bodyLarge.merge(Tabular), fontWeight = FontWeight.SemiBold) } }

@Composable
private fun senderNote(bank: BankSender, sender: String): String {
    val note = when (bank.proof) {
        Proof.ALERTS -> null
        Proof.OWN_NUMBER -> stringResource(R.string.sender_own)
        Proof.LISTED -> stringResource(R.string.sender_listed)
    }
    return listOfNotNull(stringResource(R.string.bank_sms_number, sender), note).joinToString("\n")
}

/** Review the SMS choices from the previous step. Each switch controls only its own source. */
@Composable
private fun BankSwitches(settings: CaptureSettings, v: CaptureView) {
    var adding by remember { mutableStateOf(false) }; var apps by rememberSaveable { mutableStateOf(false) }; var senders by rememberSaveable { mutableStateOf(false) }
    if (v.apps == null) return LinearProgressIndicator(Modifier.fillMaxWidth())
    val here = v.apps.associateBy { it.packageName }; val a = LocalAccents.current; val colors = SwitchDefaults.colors(checkedTrackColor = a.income, checkedThumbColor = a.onIncome)
    val asked = BankSenders.all.filter { b -> b !in v.banks && b.senders.any { SmsSender.matches(it, v.sources.senders) } }
    val banks = v.banks + asked; val known = banks.flatMap { it.packages }.toSet()
    val others = (v.sources.apps - known).sortedBy { here[it]?.label ?: it }; val names = v.sources.senders.filter { BankSenders.ofSender(it) == null }.sorted()
    @Composable fun row(face: @Composable () -> Unit, name: String, note: String, on: Boolean, enabled: Boolean, first: Boolean, set: (Boolean) -> Unit) { if (!first) HorizontalDivider(Modifier.padding(start = 64.dp), color = a.rule)
        Row(Modifier.fillMaxWidth().toggleable(on, enabled, Role.Switch) { set(it) }.heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { face()
            Column(Modifier.weight(1f)) { Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium); Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (enabled) Switch(on, null, colors = colors) } }
    if (banks.isEmpty() && others.isEmpty() && names.isEmpty()) Text(stringResource(R.string.banks_none))
    else Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest)) { var first = true
        banks.forEach { b ->
            val mine = b.packages.filter { it in here || it in v.sources.apps }
            for (p in mine) {
                val label = if (mine.size > 1) here[p]?.label ?: p else b.name
                row({ SourceIcon(b, p, 40.dp) }, label, stringResource(if (p in here) R.string.bank_app else R.string.app_not_here),
                    p in v.sources.apps, true, first) { settings.setPackage(p, it) }
                first = false
            }
            for (sender in b.senders) {
                row({ SourceIcon(b, mine.firstOrNull(), 40.dp) }, b.name, senderNote(b, sender),
                    SmsSender.matches(sender, v.sources.senders), true, first) { settings.setSender(sender, it) }
                first = false
            }
            if (mine.isEmpty() && b.senders.isEmpty()) {
                row({ SourceIcon(b, null, 40.dp) }, b.name, stringResource(R.string.bank_neither), false, false, first) {}
                first = false
            }
        }
        others.forEach { p -> row({ SourceIcon(null, p, 40.dp) }, here[p]?.label ?: p, stringResource(if (p in here) R.string.bank_app else R.string.app_not_here), true, true, first) { settings.setPackage(p, it) }; first = false }
        names.forEach { n -> row({ SourceIcon(null, null, 40.dp) }, n, stringResource(R.string.bank_sms), true, true, first) { settings.removeSender(n) }; first = false }
    }
    Box { TextButton({ adding = true }, Modifier.heightIn(min = 48.dp)) { Icon(Icons.Outlined.Add, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.add_bank), fontWeight = FontWeight.SemiBold) }
        DropdownMenu(adding, { adding = false }) { DropdownMenuItem({ Text(stringResource(R.string.add_by_app)) }, { adding = false; apps = true }); DropdownMenuItem({ Text(stringResource(R.string.add_by_sms)) }, { adding = false; senders = true }) } }
    if (apps) AppsDialog(settings, v) { apps = false }
    if (senders) SendersDialog(v.sources.senders, v.banks, settings::setSender, settings::addSender, settings::removeSender) { senders = false }
}

/** What to look for on Android's page. It turns itself on, once, so it is clear that it is only a picture. */
@Composable
private fun ExampleSwitch() { var on by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { kotlinx.coroutines.delay(900); on = true }; val example = stringResource(R.string.example)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(16.dp).clearAndSetSemantics { contentDescription = example }, Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.switch_place), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { SourceIcon(null, LocalContext.current.packageName, 40.dp); Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = LocalAccents.current.go, checkedThumbColor = LocalAccents.current.onGo)) } } }

@Composable private fun Modifier.verticalScrollable() = this.then(Modifier.verticalScroll(rememberScrollState()))

@Composable
private fun SendersDialog(senders: Set<String>, yours: List<BankSender>, set: (String, Boolean) -> Unit, add: (String) -> Boolean, remove: (String) -> Unit, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val usable = SmsSender.normalize(name).isNotEmpty(); val known = SmsSender.matches(name, senders)
    val submit = { if (add(name)) name = "" }
    val leaveSender = guardDiscard(usable && !known, close)
    AlertDialog(leaveSender, { if (usable && !known) TextButton(submit) { Text(stringResource(R.string.add)) } else TextButton(close) { Text(stringResource(R.string.close)) } },
        dismissButton = { if (usable && !known) TextButton(leaveSender) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.capture_senders)) }, text = {
        // One list, so everything can be scrolled to when the keyboard leaves little room.
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("name") { OutlinedTextField(name, { name = it.take(SmsSender.MAX) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.capture_sender)) }, singleLine = true, isError = known,
                supportingText = if (known) { { Text(stringResource(R.string.capture_sender_known)) } } else null, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { submit() })) }
            items(senders.filter { BankSenders.ofSender(it) == null }.sortedBy { it.lowercase() }, key = { "s$it" }) { s ->
                ListItem({ Text(s) }, trailingContent = { ConfirmRemoval(R.string.remove, R.string.remove_sender_confirm) { remove(s) } }, colors = ListItemDefaults.colors(MaterialTheme.colorScheme.surfaceContainerHigh)) }
            item("explain") { Text(stringResource(R.string.capture_senders_explain), style = MaterialTheme.typography.bodySmall) }
            fun banks(title: Int, list: List<BankSender>) { if (list.isEmpty()) return
                item("t$title") { Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall) }
                items(list.flatMap { b -> b.senders.map { b to it } }, key = { it.second }) { (b, sender) ->
                    val on = SmsSender.matches(sender, senders)
                    ListItem({ Text(b.name) }, Modifier.toggleable(on, role = Role.Checkbox) { set(sender, it) },
                        supportingContent = { Text(senderNote(b, sender)) }, trailingContent = { Checkbox(on, null) },
                        colors = ListItemDefaults.colors(MaterialTheme.colorScheme.surfaceContainerHigh))
                }
            }
            banks(R.string.sender_yours, yours.filter { it.senders.isNotEmpty() }); banks(R.string.sender_banks, BankSenders.all.filter { it.senders.isNotEmpty() } - yours.toSet())
        }
    })
}
