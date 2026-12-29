package com.example.hisaabkitaab.platform.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.lifecycleScope
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.HisaabApp
import com.example.hisaabkitaab.app.MainActivity
import com.example.hisaabkitaab.app.ThemeMode
import com.example.hisaabkitaab.core.ui.HisaabTheme
import kotlinx.coroutines.launch

/** Lets the launcher add a balance widget without exposing amounts until the user opts in. */
class WidgetSetupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = try {
            intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        } catch (_: RuntimeException) {
            AppWidgetManager.INVALID_APPWIDGET_ID
        }
        val manager = AppWidgetManager.getInstance(this)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID ||
            manager.getAppWidgetInfo(id)?.provider != ComponentName(this, SummaryWidget::class.java)
        ) {
            finish()
            return
        }
        val app = application as HisaabApp
        fun add(openSettings: Boolean) {
            manager.updateAppWidget(id, Widgets.summary(this, null))
            lifecycleScope.launch {
                Widgets.refresh(this@WidgetSetupActivity)
                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                if (openSettings) startActivity(Intent(this@WidgetSetupActivity, MainActivity::class.java)
                    .setAction(MainActivity.ACTION_WIDGET_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                finish()
            }
        }
        if (app.ui.widgetAmounts.value || app.lock.enabled.value) {
            add(false)
            return
        }
        setContent {
            val theme by app.ui.theme.collectAsState()
            val dark = when (theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }
            HisaabTheme(dark) {
                AlertDialog(
                    onDismissRequest = { finish() },
                    title = { Text(stringResource(R.string.widget_setup_title)) },
                    text = { Text(stringResource(R.string.widget_setup_body)) },
                    confirmButton = { TextButton({ add(true) }) { Text(stringResource(R.string.widget_setup_open)) } },
                    dismissButton = { TextButton({ add(false) }) { Text(stringResource(R.string.widget_setup_add)) } },
                )
            }
        }
    }
}
