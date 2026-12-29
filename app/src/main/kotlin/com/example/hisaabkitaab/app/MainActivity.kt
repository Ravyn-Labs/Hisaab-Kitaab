package com.example.hisaabkitaab.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.ui.HisaabTheme
import com.example.hisaabkitaab.feature.*
import com.example.hisaabkitaab.platform.background.DueReminders
import com.example.hisaabkitaab.platform.update.UpdateViewModel

class MainActivity : FragmentActivity() {
    private val updates by viewModels<UpdateViewModel>()
    private val external = kotlinx.coroutines.flow.MutableStateFlow<External?>(null)

    override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); handle(intent) }
    private fun handle(i: android.content.Intent?) {
        // getAction() is safe, but reading an extra unmarshals the whole Bundle. A hostile app can plant an
        // unknown class there, so every extra read is guarded; otherwise the app would crash on launch.
        fun str(key: String): String? = try { i?.getStringExtra(key) } catch (e: RuntimeException) { null }
        when (i?.action) {
            ACTION_REVIEW -> external.value = External(null)
            ACTION_ADD -> external.value = External(null, add = com.example.hisaabkitaab.data.repository.AddType.entries.find { it.name == str(EXTRA_TYPE) })
            ACTION_WIDGET_SETTINGS -> external.value = External(null, widgetSettings = true)
            ACTION_DUE -> external.value = External(null, due = true)
            // Read on the phone as plain text. Links, pictures and attachments are never opened.
            android.content.Intent.ACTION_SEND -> { fun chars(k: String) = try { i.getCharSequenceExtra(k)?.toString() } catch (e: RuntimeException) { null }
                com.example.hisaabkitaab.domain.capture.SharedText.read(chars(android.content.Intent.EXTRA_TEXT), chars(android.content.Intent.EXTRA_HTML_TEXT))?.let { external.value = External(it) } }
        }
    }
    companion object { const val ACTION_REVIEW = "com.example.hisaabkitaab.REVIEW"; const val ACTION_DUE = "com.example.hisaabkitaab.DUE"
        const val ACTION_WIDGET_SETTINGS = "com.example.hisaabkitaab.WIDGET_SETTINGS"
        const val ACTION_ADD = "com.example.hisaabkitaab.ADD"; const val EXTRA_TYPE = "type" }

    override fun onStart() {
        super.onStart()
        (application as HisaabApp).run { lock.onForeground(); checkCapture() }
        updates.checkOnOpen()
    }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) (application as HisaabApp).lock.onBackground() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as HisaabApp
        if (app.lock.enabled.value) window.addFlags(FLAG_SECURE)
        // Before anything is drawn, so the first frame and the bars already have the chosen theme and not the phone's.
        val startDark = when (app.ui.theme.value) { ThemeMode.SYSTEM -> resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES; ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(if (startDark) 0xFF130C0D.toInt() else 0xFFF8F2F2.toInt()))
        if (savedInstanceState == null) handle(intent)
        // Only when the app is started by its icon. A reminder, a widget or a shortcut goes straight to what was asked for.
        val plays = savedInstanceState == null && intent?.action == android.content.Intent.ACTION_MAIN && android.animation.ValueAnimator.areAnimatorsEnabled()
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), if (plays) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.auto(Color.argb(0xe6, 0xFF, 0xFF, 0xFF), Color.argb(0x80, 0x1b, 0x1b, 0x1b)) { startDark })
        val shown = kotlinx.coroutines.flow.MutableStateFlow(if (android.os.Build.VERSION.SDK_INT < 31) 0f else null); var captioned = false
        // Android's screen, where the line runs outside of this process, stays until Home is built. Building it takes the same
        // thread as drawing, and would make the line stutter as it closes. Held for a moment only: then the app runs the line itself.
        var built = !plays || android.os.Build.VERSION.SDK_INT < 31
        val until = android.os.SystemClock.uptimeMillis() + 850
        if (!built) window.decorView.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean { if (!built && android.os.SystemClock.uptimeMillis() < until) return false; window.decorView.viewTreeObserver.removeOnPreDrawListener(this); return true }
        })
        // The app goes on from the picture Android's screen has reached, so that can go at once and nothing is seen to change.
        if (plays && android.os.Build.VERSION.SDK_INT >= 31) {
            (window.decorView as android.view.ViewGroup).setOnHierarchyChangeListener(object : android.view.ViewGroup.OnHierarchyChangeListener {
                override fun onChildViewAdded(parent: android.view.View, child: android.view.View) { if (child is android.window.SplashScreenView) { child.alpha = 0f
                    captioned = (0 until child.childCount).any { i -> child.getChildAt(i).let { it !== child.iconView && it.visibility == android.view.View.VISIBLE && it.background != null } }
                    shown.value = if (child.iconView == null) 0f else child.iconAnimationStart?.let { (System.currentTimeMillis() - it.toEpochMilli()).toFloat().coerceAtLeast(0f) } ?: 350f } }
                override fun onChildViewRemoved(parent: android.view.View, child: android.view.View) {}
            })
            splashScreen.setOnExitAnimationListener { v -> v.remove(); if (shown.value == null) shown.value = 350f }
        }
        val prefs = getSharedPreferences("ui", MODE_PRIVATE) // Non-sensitive flags only.
        setContent {
            val theme by app.ui.theme.collectAsState()
            val hide by app.ui.hideAmounts.collectAsState()
            val dark = when (theme) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
            // System bars must follow the chosen theme, not the phone's. Before Android 10 this also sets the
            // navigation bar background, which would otherwise stay light behind light buttons.
            var covered by remember { mutableStateOf(plays) }
            LaunchedEffect(dark, covered) {
                enableEdgeToEdge(
                    SystemBarStyle.dark(Color.TRANSPARENT), // The shop sign is behind the clock in both themes.
                    if (covered) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.auto(Color.argb(0xe6, 0xFF, 0xFF, 0xFF), Color.argb(0x80, 0x1b, 0x1b, 0x1b)) { dark },
                )
            }
            val update by updates.notice.collectAsStateWithLifecycle()
            val pending = remember(update) { update?.let { PendingUpdate(it.release.version, updates::install) } }
            CompositionLocalProvider(LocalHideAmounts provides hide, LocalPendingUpdate provides pending) { HisaabTheme(dark) {
                val locked by app.lock.locked.collectAsState()
                val secure by app.lock.enabled.collectAsState()
                // Hides balances from screenshots and the recents preview while app lock is on.
                LaunchedEffect(secure) { if (secure) window.addFlags(FLAG_SECURE) else window.clearFlags(FLAG_SECURE) }
                var attempt by remember { mutableIntStateOf(0) }
                var result by remember { mutableStateOf<OpenResult?>(null) }
                var opening by remember { mutableStateOf(plays) }
                val requiresUpdate = !opening && update?.required == true
                val showUpdate = !opening && update?.hidden == false && (!locked || requiresUpdate)
                var loaded by remember { mutableStateOf(false) }
                var onboarded by remember { mutableStateOf(prefs.getBoolean("onboarded", false)) }
                LaunchedEffect(attempt) { result = null; result = app.open(); if (locked || result !is OpenResult.Ready) loaded = true }
                if (plays) LaunchedEffect(loaded) { if (loaded) { repeat(2) { withFrameNanos { } }; built = true; window.decorView.invalidate() } }
                Box {
                if (requiresUpdate) Surface(Modifier.fillMaxSize()) {}
                else when (val r = result) {
                    null -> Surface(Modifier.fillMaxSize()) { if (!covered) Loading() }
                    // The fingerprint is asked for once the opening is out of the way.
                    is OpenResult.Ready -> if (locked && covered) Surface(Modifier.fillMaxSize()) { } else if (locked) LockScreen { app.lock.prompt(this@MainActivity) } else AppShell(
                        viewModel<LedgerViewModel>(factory = viewModelFactory { initializer { LedgerViewModel(r.services, app.ui) { DueReminders.sync(app, r.services.db) } } }).also { ledger ->
                            if (opening) { val o by ledger.overview.collectAsState(); if (o != null) LaunchedEffect(Unit) { loaded = true } } },
                        viewModel(factory = viewModelFactory { initializer { DataViewModel(r.services, contentResolver, com.example.hisaabkitaab.platform.pdf.PdfText(app)) { app.ui.backedUp() } } }),
                        app.lock, app.capture, external, app.ui, onboarded, /* Questions wait until the opening and update prompts are out of the way. */ !opening && !showUpdate, { prefs.edit { putBoolean("onboarded", true) }; onboarded = true },
                    ) {
                        lifecycleScope.launch {
                            viewModelStore.clear()
                            app.deleteEverything(); app.lock.reset(); recreate()
                        }
                    }
                    else -> Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.safeDrawingPadding().padding(24.dp), Arrangement.spacedBy(16.dp)) {
                            Text(stringResource(R.string.open_failed_title), style = MaterialTheme.typography.headlineSmall)
                            Text(stringResource(if (r is OpenResult.KeyUnavailable) R.string.key_unavailable else R.string.open_failed_body))
                            Button({ attempt++ }) { Text(stringResource(R.string.try_again)) }
                        }
                    }
                }
                if (opening) {
                    val since by shown.collectAsState()
                    // In case Android shows no opening screen of its own, as after some kinds of start.
                    LaunchedEffect(Unit) { kotlinx.coroutines.delay(1800); if (shown.value == null) shown.value = 0f }
                    Opening(since, captioned, loaded, result is OpenResult.Ready && !locked, { covered = false }) { opening = false }
                }
                if (showUpdate) update?.let { UpdateDialog(updates, it) }
                }
            } }
        }
    }
}
