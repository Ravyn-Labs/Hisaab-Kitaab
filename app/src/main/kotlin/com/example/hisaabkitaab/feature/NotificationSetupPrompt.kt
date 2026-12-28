package com.example.hisaabkitaab.feature

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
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

/** A choice for each permission, at most one prompt per foreground visit. */
@Composable
fun NotificationSetupPrompt(prefs: UiPrefs, capture: CaptureSettings, available: Boolean, openCapture: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val captureOn by capture.enabled.collectAsStateWithLifecycle()
    var handled by rememberSaveable { mutableStateOf(false) }
    var returningFromSettings by rememberSaveable { mutableStateOf(false) }
    var check by rememberSaveable { mutableIntStateOf(0) }
    var showing by rememberSaveable { mutableStateOf<NotificationPrompt?>(null) }

    LifecycleStartEffect(Unit) {
        onStopOrDispose {
            if (activity?.isChangingConfigurations != true && showing == null && !returningFromSettings) handled = false
        }
    }
    LifecycleResumeEffect(Unit) {
        returningFromSettings = false
        check++
        onPauseOrDispose { }
    }
    LaunchedEffect(available, check, captureOn) {
        if (!available || handled || showing != null) return@LaunchedEffect
        showing = when {
            !prefs.skipsNotificationPrompt(NotificationPrompt.REMINDERS) &&
                !NotificationManagerCompat.from(context).areNotificationsEnabled() -> NotificationPrompt.REMINDERS
            BuildConfig.CAPTURE && !prefs.skipsNotificationPrompt(NotificationPrompt.CAPTURE) &&
                (!captureOn || !capture.hasAccess()) -> NotificationPrompt.CAPTURE
            else -> null
        }
    }

    val request = rememberLauncherForActivityResult(RequestPermission()) { }
    val prompt = showing ?: return
    fun dismiss() { showing = null; handled = true }
    fun openReminders() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            (!prefs.askedForReminderPermission || activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true)
        ) {
            prefs.markReminderPermissionRequested()
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            returningFromSettings = true
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
    }
    AlertDialog(
        onDismissRequest = { dismiss() },
        title = { Text(stringResource(if (prompt == NotificationPrompt.REMINDERS) R.string.prompt_reminders_title else R.string.prompt_capture_title)) },
        text = { Text(stringResource(if (prompt == NotificationPrompt.REMINDERS) R.string.prompt_reminders_body else R.string.prompt_capture_body)) },
        confirmButton = {
            Column(Modifier.fillMaxWidth()) {
                Button(onClick = {
                    dismiss()
                    if (prompt == NotificationPrompt.REMINDERS) openReminders() else openCapture()
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.prompt_turn_on)) }
                TextButton(onClick = { dismiss() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.prompt_later)) }
                TextButton(onClick = {
                    prefs.skipNotificationPrompt(prompt)
                    dismiss()
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.prompt_keep_off)) }
            }
        },
    )
}
