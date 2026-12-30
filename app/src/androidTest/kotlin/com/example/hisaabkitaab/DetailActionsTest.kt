package com.example.hisaabkitaab

import android.content.ClipboardManager
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.core.ui.HisaabTheme
import com.example.hisaabkitaab.feature.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DetailActionsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun copyUsesSignedNumberAndDisappearsWhenHidden() {
        val hidden = mutableStateOf(false)
        ui.setContent {
            CompositionLocalProvider(LocalHideAmounts provides hidden.value) {
                Text(money(-1234567), Modifier.copyAmount(-1234567))
            }
        }
        val copy = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
        ui.onNode(copy).performTouchInput { longClick() }
        ui.runOnIdle {
            val clipboard = InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(ClipboardManager::class.java)!!
            assertEquals("-12345.67", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            hidden.value = true
        }
        ui.onNode(copy).assertDoesNotExist()
    }

    @Test fun guardCanKeepChangesOrConfirmDiscard() {
        val value = mutableStateOf("before")
        var closed = false
        ui.setContent { HisaabTheme(false) {
            val leave = guardEdits({ closed = true }, value.value)
            androidx.compose.material3.Button(leave) { Text("Back") }
        } }
        ui.runOnIdle { value.value = "after" }
        ui.onNodeWithText("Back").performClick()
        ui.onNodeWithText("Keep editing").performClick()
        ui.runOnIdle { assertFalse(closed) }
        ui.onNodeWithText("Back").performClick()
        ui.onNodeWithText("Discard").performClick()
        ui.runOnIdle { assertTrue(closed) }
    }
}
