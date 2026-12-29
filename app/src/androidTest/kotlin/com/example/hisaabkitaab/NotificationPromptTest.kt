package com.example.hisaabkitaab

import android.content.Context
import android.os.Build
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.app.MainActivity
import com.example.hisaabkitaab.app.NotificationPrompt
import com.example.hisaabkitaab.platform.notifications.Answer
import com.example.hisaabkitaab.platform.notifications.CaptureSettings
import com.example.hisaabkitaab.platform.notifications.PhoneCare
import com.example.hisaabkitaab.platform.notifications.Sources
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class NotificationPromptTest : ScreenTest() {
    override val showNotificationPrompts = true

    @Test fun laterReturnsOnNextOpenAndPermanentOffSticks() {
        wait("Remind me later")
        tap("Remind me later")
        gone("Remind me later")
        reopen()
        wait("Remind me later")
        tap("Keep it off permanently")
        gone("Remind me later")
        assertTrue(NotificationPrompt.entries.any(app.ui::skipsNotificationPrompt))
        reopen()
        // If the other permission is missing, it gets its own choice.
        if (!app.ui.skipsNotificationPrompt(NotificationPrompt.CAPTURE)) {
            wait("Read bank alerts automatically?")
            tap("Keep it off permanently")
            gone("Remind me later")
        }
        reopen()
        gone("Remind me later")
    }

    @Test fun setupOffersAppInfoAndAsksForRemindersBeforePhoneCare() {
        assumeTrue(Build.VERSION.SDK_INT >= 33)
        assumeFalse(NotificationManagerCompat.from(app).areNotificationsEnabled())
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(command: String) = automation.executeShellCommand(command).use {
            java.io.FileInputStream(it.fileDescriptor).readBytes()
        }
        fun activePackage() = automation.rootInActiveWindow?.packageName?.toString()
        fun waitForPackage(name: String) = ui.waitUntil(10_000) { activePackage() == name }
        val component = CaptureSettings.component(app).flattenToString()
        shell("pm clear-permission-flags ${app.packageName} android.permission.POST_NOTIFICATIONS user-set user-fixed")
        shell("cmd notification disallow_listener $component")
        PhoneCare.pretend = true
        PhoneCare.pretendStart = Answer.OFF
        PhoneCare.pretendBattery = Answer.OFF
        try {
            activity.close()
            app.getSharedPreferences("ui", Context.MODE_PRIVATE).edit(commit = true) { putBoolean("onboarded", false) }
            app.ui.setSetupStep(2)
            app.capture.agree(Sources(emptySet(), setOf("8079")))
            activity = ActivityScenario.launch(MainActivity::class.java)

            wait("Is notification access blocked?")
            ui.onNodeWithText("Open app info").performScrollTo().performClick()
            waitForPackage("com.android.settings")
            shell("input keyevent KEYCODE_BACK")
            waitForPackage(app.packageName)
            wait("Open Android settings")
            tap("Open Android settings")
            waitForPackage("com.android.settings")
            shell("cmd notification allow_listener $component")
            ui.waitUntil(10_000) { app.capture.hasAccess() }
            shell("input keyevent KEYCODE_BACK")
            waitForPackage(app.packageName)

            wait("Allow Hisaab Kitaab reminders?")
            assertTrue(shown().none { "often stop apps" in it })
            tap("Turn on")
            ui.waitUntil(10_000) { activePackage()?.endsWith(".permissioncontroller") == true }
            assertTrue(app.ui.askedForReminderPermission)
            shell("input keyevent KEYCODE_BACK")
            waitForPackage(app.packageName)
            wait("Keep alerts coming")
            tap("Later")
            tap("Get started")
            wait("Combined balance")
            gone("Allow Hisaab Kitaab reminders?")
            reopen()
            wait("Allow Hisaab Kitaab reminders?")
        } finally {
            PhoneCare.pretend = null
            PhoneCare.pretendStart = null
            PhoneCare.pretendBattery = null
            shell("cmd notification disallow_listener $component")
        }
    }

    private fun reopen() {
        activity.moveToState(Lifecycle.State.CREATED)
        activity.moveToState(Lifecycle.State.RESUMED)
    }
}
