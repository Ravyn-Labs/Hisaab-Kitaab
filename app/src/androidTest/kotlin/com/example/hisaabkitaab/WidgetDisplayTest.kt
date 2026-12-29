package com.example.hisaabkitaab

import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.app.HisaabApp
import com.example.hisaabkitaab.platform.widgets.WidgetFigures
import com.example.hisaabkitaab.platform.widgets.Widgets
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetDisplayTest {
    @Test fun balanceWidgetExplainsOptInAndHonoursHiddenAmounts() {
        val test = InstrumentationRegistry.getInstrumentation()
        val app = test.targetContext.applicationContext as HisaabApp
        val lockBefore = app.lock.enabled.value
        val amountsBefore = app.ui.widgetAmounts.value
        val hiddenBefore = app.ui.hideAmounts.value
        test.runOnMainSync {
            try {
                fun rendered() = Widgets.summary(app, WidgetFigures(123_400L, 50_000L)).apply(app, FrameLayout(app))
                app.lock.enabled.value = false
                app.ui.setHideAmounts(false)
                app.ui.setWidgetAmounts(false)
                val disabled = rendered()
                assertEquals(app.getString(R.string.widget_enable_amounts), disabled.findViewById<TextView>(R.id.available).text)
                assertEquals(app.getString(R.string.hidden_amount), disabled.findViewById<TextView>(R.id.per_day).text)
                app.ui.setWidgetAmounts(true)
                assertEquals(com.example.hisaabkitaab.core.money.formatPkr(123_400L), rendered().findViewById<TextView>(R.id.per_day).text)
                app.lock.enabled.value = true
                assertEquals(app.getString(R.string.widget_locked), rendered().findViewById<TextView>(R.id.available).text)
                assertEquals(app.getString(R.string.hidden_amount), rendered().findViewById<TextView>(R.id.per_day).text)
                app.lock.enabled.value = false
                app.ui.setHideAmounts(true)
                assertEquals(app.getString(R.string.widget_hidden_help), rendered().findViewById<TextView>(R.id.available).text)
            } finally {
                app.lock.enabled.value = lockBefore
                app.ui.setWidgetAmounts(amountsBefore)
                app.ui.setHideAmounts(hiddenBefore)
            }
        }
    }
}
