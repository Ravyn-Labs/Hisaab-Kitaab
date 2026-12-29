package com.example.hisaabkitaab

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import com.example.hisaabkitaab.feature.*
import com.example.hisaabkitaab.platform.update.CheckStatus
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.core.ui.HisaabTheme
import com.example.hisaabkitaab.platform.update.ReleaseUpdate
import com.example.hisaabkitaab.platform.update.UpdateNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class UpdatePromptTest {
    @get:Rule val ui = createComposeRule()
    private val release = ReleaseUpdate("0.7.5", 15, 0, 26, 1024, "a".repeat(64))

    @Test fun optionalUpdateHasALaterAction() {
        var deferred = false
        ui.setContent { HisaabTheme(false) { UpdatePrompt(UpdateNotice(release, false), {}, { deferred = true }) } }
        ui.onNodeWithText("Install update").assertIsDisplayed()
        ui.onNodeWithText("Later").performClick()
        ui.runOnIdle { assertTrue(deferred) }
    }

    @Test fun requiredUpdateShowsOnlyInstall() {
        var installSelected = false
        ui.setContent { HisaabTheme(false) { UpdatePrompt(UpdateNotice(release, true), { installSelected = true }, {}) } }
        ui.onNodeWithText("Update 0.7.5 required").assertIsDisplayed()
        ui.onNodeWithText("Later").assertDoesNotExist()
        ui.onNodeWithText("Install update").performClick()
        ui.runOnIdle { assertTrue(installSelected) }
    }

    @Test fun installerProviderSharesOnlyTheUpdateFolder() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val authority = "${context.packageName}.updates"
        val folder = File(context.cacheDir, "updates").apply { mkdirs() }
        val apk = File.createTempFile("fixture-", ".apk", folder)
        val outside = File.createTempFile("private-", ".txt", context.cacheDir)
        try {
            apk.writeText("test APK fixture")
            val uri = FileProvider.getUriForFile(context, authority, apk)
            assertEquals("test APK fixture", context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() })
            assertTrue(runCatching { FileProvider.getUriForFile(context, authority, outside) }.exceptionOrNull() is IllegalArgumentException)
        } finally {
            apk.delete()
            outside.delete()
        }
    }

    @Test fun badgeAndSettingsOfferPersistUntilInstalled() {
        var installs = 0
        val pending = mutableStateOf<PendingUpdate?>(PendingUpdate(release.version) { installs++ })
        ui.setContent {
            HisaabTheme(false) {
                CompositionLocalProvider(LocalPendingUpdate provides pending.value) {
                    Column { SettingsButton {}; PendingUpdateRow() }
                }
            }
        }
        val badge = hasStateDescription("Update 0.7.5 available")
        ui.onNode(badge).assertIsDisplayed()
        ui.onNodeWithText("Install update").performClick()
        ui.onNode(badge).assertIsDisplayed()
        ui.runOnIdle { assertEquals(1, installs); pending.value = null }
        ui.onNode(badge).assertDoesNotExist()
        ui.onNodeWithText("Install update").assertDoesNotExist()
        ui.onNodeWithContentDescription("Settings").assertIsDisplayed()
    }

    @Test fun manualCheckShowsProgressFailureAndSuccessfulRetry() {
        val status = mutableStateOf(CheckStatus.IDLE)
        ui.setContent { HisaabTheme(false) { CheckUpdatesRow(status.value) { status.value = CheckStatus.CHECKING } } }
        ui.onNodeWithText("Check for updates").performClick()
        ui.onNodeWithText("Checking for updates…").assertIsDisplayed()
        ui.runOnIdle { status.value = CheckStatus.FAILED }
        ui.onNodeWithText("Couldn’t check", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Check for updates").performClick()
        ui.runOnIdle { status.value = CheckStatus.CURRENT }
        ui.onNodeWithText("Hisaab Kitaab is up to date.").assertIsDisplayed()
    }
}
