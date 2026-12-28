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
    private fun on() { sh("cmd notification allow_listener $listener"); ui.waitUntil(10_000) { app.capture.hasAccess() }; app.capture.agree(Sources(setOf("com.example.other"), emptySet())); close(); PhoneCare.pretend = true; open(); app.capture.agree(Sources(setOf("com.example.other"), emptySet())) }
    @After fun back() { PhoneCare.pretend = null; PhoneCare.pretendStart = null; PhoneCare.pretendBattery = null; app.capture.clear(); sh("cmd notification disallow_listener $listener") }

    /** Away to another screen and back, as from the phone's settings. */
    private fun awayAndBack() { activity.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); activity.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); ui.waitForIdle() }
    @Test fun aSettingThatWasSwitchedOnIsNoticedByItself() { PhoneCare.pretendStart = Answer.OFF; PhoneCare.pretendBattery = Answer.OFF; on(); wait("Alerts may stop on this phone"); tap("Fix"); wait("POCO phones often stop apps"); wait("Background autostart list")
        assertEquals(2, ui.onAllNodesWithText("Off").fetchSemanticsNodes().size); assertEquals(0, ui.onAllNodes(isToggleable() and hasAnyAncestor(isDialog())).fetchSemanticsNodes().size)
        app.capture.careOpened("start"); awayAndBack(); assertEquals(2, ui.onAllNodesWithText("Off").fetchSemanticsNodes().size) // Opened but not switched on: still asked for
        PhoneCare.pretendStart = Answer.ON; awayAndBack(); wait("On"); assertEquals(1, ui.onAllNodesWithText("Off").fetchSemanticsNodes().size); PhoneCare.pretendBattery = Answer.ON; awayAndBack(); gone("Off"); tap("Done"); gone("Alerts may stop")
        PhoneCare.pretendStart = Answer.OFF; awayAndBack(); wait("Alerts may stop") } // Switched off again later
    @Test fun aPhoneThatDoesNotSayIsAskedOnlyOnce() { PhoneCare.pretendStart = Answer.UNKNOWN; PhoneCare.pretendBattery = Answer.ON; on(); tap("Fix"); wait("Open settings"); assertEquals(0, ui.onAllNodesWithText("Off").fetchSemanticsNodes().size); app.capture.careOpened("start"); wait("does not say whether it is on"); tap("Done"); gone("Alerts may stop") }
    @Test fun aPhoneWithoutXiaomisSwitchGivesNoAnswer() { on(); assertEquals(Answer.UNKNOWN, PhoneCare.steps(app, emptySet()).first { it.id == "start" }.answer) }
    @Test fun laterIsRespectedOnHomeAndStaysInSettings() { on(); tap("Fix"); tap("Later"); gone("Alerts may stop"); icon("Settings"); ui.onNodeWithText("2 phone settings to change").performScrollTo().assertIsDisplayed() }
    @Test fun anyOtherPhoneIsLeftAlone() { on(); assertEquals(listOf("start", "battery"), PhoneCare.steps(app, emptySet()).map { it.id }); PhoneCare.steps(app, emptySet()).forEach { s -> assertNotNull(s.open.last().resolveActivity(app.packageManager)) } // Ends at a page any phone has
        close(); PhoneCare.pretend = false; open(); app.capture.agree(Sources(setOf("com.example.other"), emptySet())); wait("Recent activity"); assertTrue(PhoneCare.steps(app, emptySet()).isEmpty()); assertTrue(shown().none { it.contains("Alerts may stop") })
        icon("Settings"); wait("Notification capture"); assertTrue(shown().none { it.contains("Keep alerts coming") || it.contains("phone setting") }) }

    @Test fun aReminderShowsWhoSentItAndALockedScreenDoesNot() { if (android.os.Build.VERSION.SDK_INT >= 33) sh("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        val m = app.getSystemService(NotificationManager::class.java); fun shown(id: String): Notification { ui.waitUntil(5_000) { m.activeNotifications.any { it.tag == id } }; return m.activeNotifications.first { it.tag == id }.notification }
        ReviewNotifier.show(app, "hbl", BankSenders.byId("hbl"), null); ReviewNotifier.show(app, "ub", BankSenders.byId("ubank"), null); ReviewNotifier.show(app, "none", null, null); ReviewNotifier.show(app, "app", null, app.packageName)
        val a = shown("hbl"); val b = shown("ub"); assertNotNull(a.getLargeIcon()); assertFalse(a.getLargeIcon().loadDrawable(app)!!.toBitmap().sameAs(b.getLargeIcon().loadDrawable(app)!!.toBitmap())); assertNotNull(shown("app").getLargeIcon()); assertNull(shown("none").getLargeIcon())
        listOf("hbl", "app").forEach { val n = shown(it); assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility); assertNull(n.publicVersion!!.getLargeIcon()); assertEquals("Open Hisaab Kitaab to check it.", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString()); assertTrue(n.extras.getCharSequence(Notification.EXTRA_TITLE).toString().none(Char::isDigit)) }
        m.cancelAll() }
}
