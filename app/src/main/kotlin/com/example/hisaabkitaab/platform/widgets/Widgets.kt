package com.example.hisaabkitaab.platform.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.HisaabApp
import com.example.hisaabkitaab.app.MainActivity
import com.example.hisaabkitaab.app.OpenResult
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.data.repository.AddType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

/** The same two figures Home leads with. */
data class WidgetFigures(val combined: Long, val spent: Long)
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
fun figuresFlow(db: com.example.hisaabkitaab.data.local.AppDatabase, startDay: kotlinx.coroutines.flow.Flow<Int>): kotlinx.coroutines.flow.Flow<WidgetFigures?> = startDay.flatMapLatest { first ->
    val today = java.time.LocalDate.now(); val month = com.example.hisaabkitaab.core.time.Period.monthly(today, first)
    kotlinx.coroutines.flow.combine(db.ledger().balances(), db.ledger().periodTotals(month.start.toEpochDay(), today.toEpochDay() + 1)) { a, t ->
        if (a.isEmpty()) null else WidgetFigures(com.example.hisaabkitaab.domain.ledger.Figures.combined(a.map { com.example.hisaabkitaab.domain.ledger.Holding(it.kind, it.balanceMinor) }), t.spending) } }

/** Home screen widgets. Each tap opens the app, so the app lock still applies. */
object Widgets {
    private fun open(context: Context, request: Int, action: String?, type: AddType? = null): PendingIntent = PendingIntent.getActivity(context, request,
        Intent(context, MainActivity::class.java).setAction(action ?: Intent.ACTION_MAIN).apply { type?.let { putExtra(MainActivity.EXTRA_TYPE, it.name) } }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun quick(context: Context) = RemoteViews(context.packageName, R.layout.widget_quick).apply {
        setOnClickPendingIntent(R.id.add_expense, open(context, 11, MainActivity.ACTION_ADD, AddType.EXPENSE))
        setOnClickPendingIntent(R.id.add_income, open(context, 12, MainActivity.ACTION_ADD, AddType.INCOME))
        setOnClickPendingIntent(R.id.add_transfer, open(context, 13, MainActivity.ACTION_ADD, AddType.TRANSFER))
    }

    /** Amounts appear only if the user opted in and is not hiding amounts in the app. */
    fun summary(context: Context, figures: WidgetFigures?) = RemoteViews(context.packageName, R.layout.widget_summary).apply {
        val prefs = (context.applicationContext as HisaabApp).ui
        val enabled = prefs.widgetAmounts.value
        val visible = figures.takeIf { mayShow(context) }
        val details = when {
            (context.applicationContext as HisaabApp).lock.enabled.value -> context.getString(R.string.widget_locked)
            !enabled -> context.getString(R.string.widget_enable_amounts)
            prefs.hideAmounts.value -> context.getString(R.string.widget_hidden_help)
            visible == null -> context.getString(R.string.widget_no_accounts)
            else -> context.getString(R.string.widget_spent, formatPkr(visible.spent))
        }
        setTextViewText(R.id.per_day, visible?.let { formatPkr(it.combined) } ?: context.getString(R.string.hidden_amount))
        setTextViewText(R.id.available, details)
        setOnClickPendingIntent(R.id.root, open(context, 14, if (enabled) null else MainActivity.ACTION_WIDGET_SETTINGS))
        setOnClickPendingIntent(R.id.add_expense, open(context, 11, MainActivity.ACTION_ADD, AddType.EXPENSE))
    }

    private fun mayShow(context: Context) = (context.applicationContext as HisaabApp).run { !lock.enabled.value && ui.widgetAmounts.value && !ui.hideAmounts.value }

    fun update(context: Context, figures: WidgetFigures?) {
        val m = AppWidgetManager.getInstance(context) ?: return
        m.getAppWidgetIds(ComponentName(context, SummaryWidget::class.java)).takeIf { it.isNotEmpty() }?.let { m.updateAppWidget(it, summary(context, figures)) }
    }

    /** For when the process was started by the system. The ledger is not opened unless amounts may be shown. */
    suspend fun refresh(context: Context) {
        val app = context.applicationContext as HisaabApp
        val figures = if (mayShow(context)) (app.open() as? OpenResult.Ready)?.services?.let { figuresFlow(it.db, app.ui.startDay).first() } else null
        update(context, figures)
    }
}

class QuickAddWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = manager.updateAppWidget(ids, Widgets.quick(context))
}

class SummaryWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch { try { Widgets.refresh(context) } finally { pending.finish() } }
    }
}
