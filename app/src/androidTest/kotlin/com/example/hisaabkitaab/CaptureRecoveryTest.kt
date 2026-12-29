package com.example.hisaabkitaab

import android.os.Build
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.app.NotificationPrompt
import com.example.hisaabkitaab.platform.notifications.CaptureSettings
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
