package com.example.hisaabkitaab

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.core.ui.HisaabTheme
import com.example.hisaabkitaab.feature.UpdatePrompt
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
}
