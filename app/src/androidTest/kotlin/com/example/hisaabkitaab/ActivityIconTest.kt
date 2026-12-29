package com.example.hisaabkitaab

import android.graphics.Bitmap
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.domain.capture.BankSenders
import com.example.hisaabkitaab.feature.institutionBitmap
import com.example.hisaabkitaab.platform.notifications.BankFace
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class ActivityIconTest {
    @get:Rule val ui = createComposeRule()

    @Test fun insertingRemovingAndChangingAccountsNeverReusesAnotherBanksIcon() {
        // Use two installed apps as stand-ins so the emulator needs no banking apps.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val first = BankSenders.of("NayaPay")!!.copy(packages = setOf(context.packageName))
        val second = BankSenders.of("SadaPay")!!.copy(packages = setOf("android"))
        val a = requireNotNull(BankFace.of(context, first, null))
        val b = requireNotNull(BankFace.of(context, second, null))
        val rows = mutableStateOf(listOf(first, second))
        var shown = emptyList<Bitmap?>()
        ui.setContent {
            val icons = rows.value.map { institutionBitmap(it) }
            SideEffect { shown = icons }
        }
        ui.runOnIdle { assertEquals(listOf(a, b), shown); rows.value = listOf(first, first, second) }
        ui.runOnIdle { assertEquals(listOf(a, a, b), shown); rows.value = listOf(second, first) }
        ui.runOnIdle { assertEquals(listOf(b, a), shown); rows.value = listOf(second.copy(packages = emptySet()), first) }
        ui.runOnIdle { assertEquals(listOf(null, a), shown) }
    }
}
