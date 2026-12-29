package com.example.hisaabkitaab.feature

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.hisaabkitaab.platform.update.CheckStatus
import com.example.hisaabkitaab.platform.update.UpdateViewModel
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.example.hisaabkitaab.R

internal data class PendingUpdate(val version: String, val install: () -> Unit)
internal val LocalPendingUpdate = compositionLocalOf<PendingUpdate?> { null }

@Composable
internal fun SettingsButton(open: () -> Unit) {
    val pending = LocalPendingUpdate.current
    val status = pending?.let { stringResource(R.string.update_available, it.version) }
    IconButton(open, Modifier.semantics { if (status != null) stateDescription = status }) {
        BadgedBox(badge = { if (pending != null) Badge(containerColor = Color(0xFFE53935)) }) {
            Icon(Icons.Outlined.Settings, stringResource(R.string.settings))
        }
    }
}

@Composable
internal fun PendingUpdateRow() {
    val pending = LocalPendingUpdate.current ?: return
    ListItem(
        modifier = Modifier.clickable(onClick = pending.install),
        headlineContent = { Text(stringResource(R.string.update_available, pending.version)) },
        supportingContent = { Text(stringResource(R.string.update_install), color = MaterialTheme.colorScheme.primary) },
        leadingContent = { Icon(Icons.Outlined.SystemUpdate, null) },
        trailingContent = { Badge(containerColor = Color(0xFFE53935)) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    )
}

@Composable
internal fun CheckUpdatesRow(updates: UpdateViewModel = viewModel()) {
    val status by updates.checkStatus.collectAsStateWithLifecycle()
    CheckUpdatesRow(status, updates::checkNow)
}

@Composable
internal fun CheckUpdatesRow(status: CheckStatus, check: () -> Unit) {
    val help = when (status) {
        CheckStatus.IDLE -> null
        CheckStatus.CHECKING -> R.string.update_checking
        CheckStatus.CURRENT -> R.string.update_current
        CheckStatus.FAILED -> R.string.update_check_failed
        CheckStatus.INCOMPATIBLE -> R.string.update_incompatible
        CheckStatus.DEBUG -> R.string.update_debug
    }
    SettingRow(R.string.update_check, help, enabled = status != CheckStatus.CHECKING,
        icon = Icons.Outlined.SystemUpdate, onClick = check)
}
