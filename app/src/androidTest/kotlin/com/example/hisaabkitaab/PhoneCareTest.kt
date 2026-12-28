package com.example.hisaabkitaab

import android.app.Notification
import android.app.NotificationManager
import androidx.compose.ui.test.*
import androidx.core.graphics.drawable.toBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.domain.capture.BankSenders
import com.example.hisaabkitaab.platform.notifications.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** The help for phones that stop apps, and whose logo a reminder shows. Another make of phone is only pretended. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PhoneCareTest : ScreenTest() {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val listener = CaptureSettings.component(app).flattenToString()
    private fun sh(c: String) = inst.uiAutomation.executeShellCommand(c).use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    private fun on() { sh("cmd notification allow_listener $listener"); ui.waitUntil(10_000) { app.capture.hasAccess() }; app.capture.agree(Sources(setOf("com.example.other"), emptySet())); close(); PhoneCare.pretend = Maker.XIAOMI; open(); app.capture.agree(Sources(setOf("com.example.other"), emptySet())) }
    @After fun back() { PhoneCare.pretend = null; app.capture.clear(); sh("cmd notification disallow_listener $listener") }

    @Test fun homeLeadsToEachSettingUntilAllAreDone() { on(); wait("Alerts may stop on this phone"); tap("Fix"); wait("Xiaomi phones often stop apps"); wait("Background autostart list"); wait("No restrictions")
        assertEquals(2, ui.onAllNodesWithText("Open settings").fetchSemanticsNodes().size)
        ui.onAllNodesWithText("I have done this").onFirst().performScrollTo().performClick(); ui.waitForIdle(); assertEquals(setOf("start"), app.capture.cared.value)
        ui.onAllNodesWithText("I have done this").onLast().performScrollTo().performClick(); tap("Done"); gone("Alerts may stop"); assertEquals(setOf("start", "battery"), app.capture.cared.value) }
    @Test fun laterIsRespectedOnHomeAndStaysInSettings() { on(); tap("Fix"); tap("Later"); gone("Alerts may stop"); icon("Settings"); ui.onNodeWithText("2 phone settings to change").performScrollTo().assertIsDisplayed() }
    @Test fun aPhoneThatNeedsNothingIsLeftAlone() { on(); PhoneCare.pretend = null; assertTrue(PhoneCare.maker == null); assertTrue(PhoneCare.steps(app, emptySet()).isEmpty()); PhoneCare.pretend = Maker.SAMSUNG; assertEquals(listOf("start", "battery"), PhoneCare.steps(app, emptySet()).map { it.id })
        // Every step ends at a page that exists on any phone.
        Maker.entries.forEach { m -> PhoneCare.pretend = m; PhoneCare.steps(app, emptySet()).forEach { s -> assertNotNull(s.open.last().resolveActivity(app.packageManager)) } } }

    @Test fun aReminderShowsWhoSentItAndALockedScreenDoesNot() { if (android.os.Build.VERSION.SDK_INT >= 33) sh("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        val m = app.getSystemService(NotificationManager::class.java); fun shown(id: String): Notification { ui.waitUntil(5_000) { m.activeNotifications.any { it.tag == id } }; return m.activeNotifications.first { it.tag == id }.notification }
        ReviewNotifier.show(app, "hbl", BankSenders.byId("hbl"), null); ReviewNotifier.show(app, "ub", BankSenders.byId("ubank"), null); ReviewNotifier.show(app, "none", null, null); ReviewNotifier.show(app, "app", null, app.packageName)
        val a = shown("hbl"); val b = shown("ub"); assertNotNull(a.getLargeIcon()); assertFalse(a.getLargeIcon().loadDrawable(app)!!.toBitmap().sameAs(b.getLargeIcon().loadDrawable(app)!!.toBitmap())); assertNotNull(shown("app").getLargeIcon()); assertNull(shown("none").getLargeIcon())
        listOf("hbl", "app").forEach { val n = shown(it); assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility); assertNull(n.publicVersion!!.getLargeIcon()); assertEquals("Open Hisaab Kitaab to check it.", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString()); assertTrue(n.extras.getCharSequence(Notification.EXTRA_TITLE).toString().none(Char::isDigit)) }
        m.cancelAll() }
}
