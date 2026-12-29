package com.example.hisaabkitaab.feature

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.BuildConfig
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.NotificationPrompt
import com.example.hisaabkitaab.app.UiPrefs
import com.example.hisaabkitaab.platform.notifications.CaptureSettings

/** Shared by first launch, the home prompt, and the capture settings. */
internal class ReminderPermission(
    val allowed: Boolean,
    val offer: Boolean,
    val opening: Boolean,
    val defer: (permanently: Boolean) -> Unit,
    val open: () -> Unit,
)

@Composable
internal fun rememberReminderPermission(prefs: UiPrefs): ReminderPermission {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val notifications = remember(context) { NotificationManagerCompat.from(context) }
    var allowed by remember { mutableStateOf(notifications.areNotificationsEnabled()) }
    var handled by rememberSaveable { mutableStateOf(false) }
    var opening by rememberSaveable { mutableStateOf(false) }

    fun refresh() { allowed = notifications.areNotificationsEnabled() }
    fun returned() { refresh(); opening = false }

    val request = rememberLauncherForActivityResult(RequestPermission()) { returned() }
    val settings = rememberLauncherForActivityResult(StartActivityForResult()) { returned() }
    LifecycleResumeEffect(Unit) { refresh(); onPauseOrDispose { } }
    LifecycleStartEffect(Unit) {
        onStopOrDispose {
            if (activity?.isChangingConfigurations != true && !opening) handled = false
        }
    }

    val defer: (Boolean) -> Unit = { permanently ->
        handled = true
        if (permanently) prefs.skipNotificationPrompt(NotificationPrompt.REMINDERS)
    }
    val open: () -> Unit = {
        handled = true
        if (!opening) {
            opening = true
            if (!allowed && Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                (!prefs.askedForReminderPermission || activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true)
            ) {
                prefs.markReminderPermissionRequested()
                request.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                try {
                    settings.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                } catch (_: ActivityNotFoundException) {
                    opening = false
                    context.openAppSettings()
                } catch (_: SecurityException) {
                    opening = false
                    context.openAppSettings()
                }
            }
        }
    }
    return ReminderPermission(allowed, !allowed && !handled && !opening &&
        !prefs.skipsNotificationPrompt(NotificationPrompt.REMINDERS), opening, defer, open)
}

/** A choice for each permission, at most one prompt per foreground visit. */
@Composable
internal fun NotificationSetupPrompt(
    prefs: UiPrefs, capture: CaptureSettings, reminders: ReminderPermission, available: Boolean, openCapture: () -> Unit,
) {
    val activity = LocalActivity.current
    val captureOn by capture.enabled.collectAsStateWithLifecycle()
    var handled by rememberSaveable { mutableStateOf(false) }
    var check by remember { mutableIntStateOf(0) }
    var showing by rememberSaveable { mutableStateOf<NotificationPrompt?>(null) }
    val opening by rememberUpdatedState(reminders.opening)

    LifecycleStartEffect(Unit) {
        onStopOrDispose {
            if (activity?.isChangingConfigurations != true && showing == null && !opening) handled = false
        }
    }
    LifecycleResumeEffect(Unit) { check++; onPauseOrDispose { } }
    LaunchedEffect(available, check, captureOn, reminders.offer, reminders.opening) {
        if (!available || handled || showing != null || reminders.opening) return@LaunchedEffect
        showing = when {
            reminders.offer -> NotificationPrompt.REMINDERS
            BuildConfig.CAPTURE && !prefs.skipsNotificationPrompt(NotificationPrompt.CAPTURE) &&
                (!captureOn || !capture.hasAccess()) -> NotificationPrompt.CAPTURE
            else -> null
        }
    }
    val prompt = showing?.takeIf { available } ?: return
    fun dismiss() { showing = null; handled = true }
    NotificationChoice(prompt, turnOn = {
        dismiss()
        if (prompt == NotificationPrompt.REMINDERS) reminders.open() else openCapture()
    }, defer = { permanently ->
        dismiss()
        if (prompt == NotificationPrompt.REMINDERS) reminders.defer(permanently)
        else if (permanently) prefs.skipNotificationPrompt(prompt)
    })
}

@Composable
internal fun NotificationChoice(prompt: NotificationPrompt, turnOn: () -> Unit, defer: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { defer(false) },
        title = { Text(stringResource(if (prompt == NotificationPrompt.REMINDERS) R.string.prompt_reminders_title else R.string.prompt_capture_title)) },
        text = { Text(stringResource(if (prompt == NotificationPrompt.REMINDERS) R.string.prompt_reminders_body else R.string.prompt_capture_body)) },
        confirmButton = {
            Column(Modifier.fillMaxWidth()) {
                Button(turnOn, Modifier.fillMaxWidth()) { Text(stringResource(R.string.prompt_turn_on)) }
                TextButton({ defer(false) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.prompt_later)) }
                TextButton({ defer(true) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.prompt_keep_off)) }
            }
        },
    )
}
