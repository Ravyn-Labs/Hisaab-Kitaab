package com.example.hisaabkitaab.feature

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.platform.update.UpdateNotice
import com.example.hisaabkitaab.platform.update.UpdateStage
import com.example.hisaabkitaab.platform.update.UpdateViewModel

@Composable
internal fun UpdateDialog(updates: UpdateViewModel, notice: UpdateNotice) {
    val context = LocalContext.current
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }

    fun launchInstaller() {
        if (!updates.apk.isFile) {
            updates.installerUnavailable()
            return
        }
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", updates.apk)
            context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                clipData = ClipData.newRawUri(null, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: ActivityNotFoundException) {
            updates.installerUnavailable()
        } catch (_: SecurityException) {
            updates.installerUnavailable()
        }
    }

    val allowInstalls = rememberLauncherForActivityResult(StartActivityForResult()) {
        if (context.packageManager.canRequestPackageInstalls()) updates.resumeInstall()
        else updates.installerUnavailable()
    }
    LaunchedEffect(resumed, notice.stage) {
        if (!resumed || notice.stage != UpdateStage.OPEN_INSTALLER) return@LaunchedEffect
        updates.installerOpened()
        if (context.packageManager.canRequestPackageInstalls()) launchInstaller()
        else {
            try {
                allowInstalls.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null)))
            } catch (_: ActivityNotFoundException) {
                updates.installerUnavailable()
            } catch (_: SecurityException) {
                updates.installerUnavailable()
            }
        }
    }

    UpdatePrompt(notice, updates::install, updates::later)
}

@Composable
internal fun UpdatePrompt(notice: UpdateNotice, install: () -> Unit, later: () -> Unit) {
    val downloading = notice.stage == UpdateStage.DOWNLOADING
    AlertDialog(
        onDismissRequest = { if (!notice.required && !downloading) later() },
        properties = DialogProperties(
            dismissOnBackPress = !notice.required && !downloading,
            dismissOnClickOutside = !notice.required && !downloading,
        ),
        title = { Text(stringResource(if (notice.required) R.string.update_required else R.string.update_available, notice.release.version)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(when (notice.stage) {
                    UpdateStage.DOWNLOADING -> R.string.update_downloading
                    UpdateStage.DOWNLOAD_FAILED -> R.string.update_download_failed
                    UpdateStage.INSTALL_FAILED -> R.string.update_install_failed
                    UpdateStage.OPEN_INSTALLER, UpdateStage.READY -> R.string.update_ready
                    UpdateStage.AVAILABLE -> if (notice.required) R.string.update_required_help else R.string.update_optional_help
                }))
                if (downloading) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(install, enabled = !downloading && notice.stage != UpdateStage.OPEN_INSTALLER) {
                Text(stringResource(R.string.update_install))
            }
        },
        dismissButton = if (notice.required || downloading) null else ({
            TextButton(later) { Text(stringResource(R.string.update_later)) }
        }),
    )
}
