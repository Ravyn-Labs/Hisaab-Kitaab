package com.example.hisaabkitaab

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import androidx.test.core.app.ActivityScenario
import com.example.hisaabkitaab.app.MainActivity
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.app.NotificationPrompt
import com.example.hisaabkitaab.platform.notifications.CaptureSettings
import com.example.hisaabkitaab.domain.ledger.AccountKind
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class CaptureRecoveryTest : ScreenTest() {
    private val automation get() = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val component get() = CaptureSettings.component(app).flattenToString()
    private fun shell(command: String) = automation.executeShellCommand(command).use {
        java.io.FileInputStream(it.fileDescriptor).readBytes()
    }
    private fun foreground(pkg: String) = ui.waitUntil(10_000) {
        automation.rootInActiveWindow?.packageName?.toString() == pkg
    }
    private fun captureSwitch() = ui.onNodeWithText("Notification capture").performScrollTo()
    private fun backToApp() {
        shell("input keyevent KEYCODE_BACK")
        foreground(app.packageName)
    }

    @Test fun permanentlyDismissedPromptCanBeReopenedAndCancelled() {
        assertTrue(app.ui.skipsNotificationPrompt(NotificationPrompt.CAPTURE))
        icon("Settings")
        captureSwitch().assertIsOff().performClick()
        wait("Read bank alerts automatically?")
        ui.onNodeWithText("Not now").assertIsDisplayed().performClick()
        gone("Read bank alerts automatically?")
        captureSwitch().assertIsOff()
        assertFalse(app.capture.enabled.value)
    }

    @Test fun setupFollowsOnlySelectedBanksAndRemembersSmsOptOuts() {
        activity.close()
        app.getSharedPreferences("ui", Context.MODE_PRIVATE).edit(commit = true) { putBoolean("onboarded", false) }
        app.ui.setSetupStep(1)
        activity = ActivityScenario.launch(MainActivity::class.java)
        fun bank(name: String) = ui.onNode(hasText(name) and isToggleable()).performScrollTo()
        fun sms(code: String) = ui.onNodeWithText("SMS · $code", substring = true)
        fun review() {
            tap("Continue")
            tap("Set it up")
            wait("SMS · 8079")
        }

        wait("Where do you keep money?")
        bank("Meezan Bank").performClick()
        bank("SadaPay").performClick()
        review()
        sms("8079").assertIsOn()
        sms("8890").assertIsOn()
        sms("8558").assertDoesNotExist()
        assertTrue(app.capture.senders.value.isEmpty())
        assertTrue(app.capture.packages.value.isEmpty())
        assertFalse(app.capture.enabled.value)

        sms("8079").performScrollTo().performClick().assertIsOff()
        tap("Back")
        wait("Set it up")
        icon("Back")
        wait("Where do you keep money?")
        bank("SadaPay").assertIsOn().performClick()
        bank("JazzCash").performClick()
        review()
        sms("8079").assertIsOff()
        sms("8558").assertIsOn()
        sms("8890").assertDoesNotExist()

        // Losing and recreating the activity must not reset the user's choices.
        activity.recreate()
        wait("SMS · 8558")
        sms("8079").assertIsOff()
        sms("8558").assertIsOn()
        tap("Back")
        tap("Not now")
        wait("Combined balance")
        assertTrue(app.capture.senders.value.isEmpty())
        assertFalse(app.capture.enabled.value)
    }

    @Test fun discoveredSmsSendersStayOffAcrossDismissalUntilExplicitlyChosen() {
        runBlocking {
            for (name in listOf("Askari Bank", "Meezan Bank")) {
                services.ledger.createAccount(name, AccountKind.BANK, 0, LocalDate.now())
            }
        }
        icon("Settings")
        fun sms(code: String) = ui.onNodeWithText("SMS · $code", substring = true).performScrollTo()
        repeat(2) {
            captureSwitch().performClick()
            wait("SMS · 8870")
            sms("8870").assertIsOff()
            sms("8079").assertIsOff()
            ui.onNodeWithText("Not now").performClick()
            gone("Read bank alerts automatically?")
        }
        captureSwitch().performClick()
        wait("SMS · 8870")
        sms("8870").performClick().assertIsOn()
        sms("8079").assertIsOff()
        assertEquals(setOf("8870"), app.capture.senders.value)
        assertTrue(app.capture.packages.value.isEmpty())
        assertFalse(app.capture.enabled.value)
    }

    @Test fun denyRetryAllowAndRevokeInAndroid() {
        assumeTrue(Build.VERSION.SDK_INT >= 30)
        val initial = app.capture.hasAccess()
        try {
            shell("cmd notification disallow_listener $component")
            ui.waitUntil(10_000) { !app.capture.hasAccess() }
            app.capture.addSender("8079")
            icon("Settings")
            captureSwitch().performClick()
            wait("Open Android settings")
            ui.waitUntil(10_000) { androidx.compose.ui.semantics.SemanticsProperties.Disabled !in ui.onNodeWithText("Open Android settings").fetchSemanticsNode().config }
            ui.onNodeWithText("Open Android settings").assertIsDisplayed().performClick()
            foreground("com.android.settings")
            backToApp()
            wait("Needs notification access")
            captureSwitch().assertIsOff().performClick()
            foreground("com.android.settings")
            shell("cmd notification allow_listener $component")
            ui.waitUntil(10_000) { app.capture.hasAccess() }
            app.capture.setCareLater(true)
            backToApp()
            captureSwitch().assertIsOn().performClick()
            captureSwitch().assertIsOff().performClick()
            captureSwitch().assertIsOn()
            assertTrue(app.capture.allowsSender("8079"))
            activity.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            shell("cmd notification disallow_listener $component")
            ui.waitUntil(10_000) { !app.capture.hasAccess() }
            activity.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            foreground(app.packageName)
            wait("Needs notification access")
            captureSwitch().assertIsOff().performClick()
            foreground("com.android.settings")
            backToApp()
            ui.onNodeWithText("Turn off capture in Hisaab Kitaab").performScrollTo().performClick()
            assertFalse(app.capture.enabled.value)
        } finally {
            shell("cmd notification ${if (initial) "allow_listener" else "disallow_listener"} $component")
        }
    }
}
