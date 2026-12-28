package com.example.hisaabkitaab

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.hisaabkitaab.app.NotificationPrompt
import org.junit.Assert.assertTrue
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

    private fun reopen() {
        activity.moveToState(Lifecycle.State.CREATED)
        activity.moveToState(Lifecycle.State.RESUMED)
    }
}
