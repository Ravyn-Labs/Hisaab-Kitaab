package com.example.hisaabkitaab

import android.content.Context
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.app.*
import com.example.hisaabkitaab.domain.capture.BankSenders
import com.example.hisaabkitaab.platform.notifications.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** What is ticked before the user agrees, what stays ticked afterwards, and how a new install looks. */
@RunWith(AndroidJUnit4::class)
class SourcesTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("capture", Context.MODE_PRIVATE); private val ui = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private val mz = "invo8.meezan.mb"; private val jz = "com.techlogix.mobilinkcustomer"; private val here = setOf(mz, jz, "com.example.other", "com.example.messages")
    private fun CaptureSettings.choices() = Sources(packages.value, senders.value)
    private fun fresh() = CaptureSettings(context)
    @Before @After fun wipe() { prefs.edit(commit = true) { clear() }; runBlocking { (context.applicationContext as HisaabApp).deleteEverything() }; ui.edit(commit = true) { clear() } }

    @Test fun discoveryDoesNotGrantAccessBeforeOrAfterAgreement() {
        val s = fresh()
        assertEquals(listOf("JazzCash", "Meezan Bank"), BankSenders.among(listOf("Cash"), here).map { it.name })
        assertFalse(s.choices().any)
        s.setPackage(mz, true)
        assertFalse(s.allows(mz))
        s.agree(s.choices())
        assertTrue(s.allows(mz))
        assertFalse(s.allows(jz))
        assertFalse(s.allowsSender("8079"))
        assertEquals(Sources(setOf(mz)), fresh().choices())
    }

    @Test fun firstSetupPreviewsOnlyChosenSendersAndSavesOnlyOnAgreement() {
        val s = fresh()
        fun preview(vararg accounts: String) = s.choices().withInitialSms(BankSenders.among(accounts.toList()), s.declined.value)
        assertFalse(preview("Cash", "My savings").any)
        assertEquals(Sources(senders = setOf("8079")), preview("Meezan Bank", "Meezan Bank 2"))
        assertEquals(Sources(senders = setOf("8870", "9267", "BOP Info")), preview("Askari", "Bank of Punjab"))
        assertFalse(fresh().choices().any)

        s.setSender("9267", false)
        s.setPackage(jz, true)
        val reviewed = preview("Bank of Punjab", "Askari")
        assertEquals(Sources(setOf(jz), setOf("8870", "BOP Info")), reviewed)
        assertFalse(s.allowsSender("8870"))
        s.agree(reviewed)
        assertEquals(reviewed, fresh().choices())
        assertFalse(s.allowsSender("8558"))
        s.setPackage("com.askari", true)
        s.setSender("8870", false)
        assertTrue(s.allows("com.askari"))
        s.setEnabled(false)
        s.setEnabled(true)
        assertEquals(Sources(setOf(jz, "com.askari"), setOf("BOP Info")), fresh().choices())
    }

    @Test fun changingAnAppNeverChangesItsSmsOrAnotherApp() {
        val s = fresh()
        val (one, two) = BankSenders.byId("alliedbank")!!.packages.toList()
        s.agree(Sources())
        s.setSender("9080", true)
        s.setPackage(one, true)
        s.setPackage(one, false)
        assertTrue(s.allowsSender("9080"))
        s.setSender("9080", false)
        s.setPackage(two, true)
        assertEquals(Sources(setOf(two)), fresh().choices())
    }

    @Test fun askingForAskariSmsDoesNotApproveTheAppOrSimilarNumbers() {
        val s = fresh()
        s.setSender("8870", true)
        s.agree(s.choices())
        assertFalse(s.allows("com.askari"))
        assertTrue(s.allowsSender(s.sender("8870 (2)")))
        assertFalse(s.allowsSender("18870"))
        s.setEnabled(false)
        assertFalse(s.allowsSender("8870"))
        s.setEnabled(true)
        assertTrue(s.allowsSender("8870"))
        s.setSender("8870", false)
        s.setPackage("com.askari", true)
        assertFalse(fresh().allowsSender("8870"))
        s.setPackage("com.askari", false)
        assertFalse(fresh().choices().any)
    }

    @Test fun oneOfTwoNumbersIsNotConsentToBoth() {
        val s = fresh()
        s.setSender("9267", true)
        s.setSender("BOP Info", true)
        s.setSender("92 67", false)
        assertEquals(setOf("BOP Info"), fresh().senders.value)
    }

    @Test fun A04_anUpdateReadsNothingNew() {
        prefs.edit(commit = true) { putBoolean("enabled", true); putLong("consentAt", 5); putStringSet("senders", setOf("8079")) }
        assertEquals(Sources(senders = setOf("8079")), fresh().choices())
        prefs.edit(commit = true) { putStringSet("senders", emptySet()) }
        assertFalse(fresh().choices().any)
    }

    @Test fun A04_newInstallsStartLightAndOldOnesKeepWhatTheyHad() {
        assertEquals(ThemeMode.LIGHT, UiPrefs(context).theme.value); assertEquals(ThemeMode.LIGHT, UiPrefs(context).theme.value)
        for (t in ThemeMode.entries) { ui.edit(commit = true) { clear(); putString("theme", t.name) }; assertEquals(t, UiPrefs(context).theme.value) }
        ui.edit(commit = true) { clear(); putLong("since", 5); putBoolean("onboarded", true) }; assertEquals(ThemeMode.SYSTEM, UiPrefs(context).theme.value); assertEquals(ThemeMode.SYSTEM, UiPrefs(context).theme.value)
        ui.edit(commit = true) { clear() }; runBlocking { (context.applicationContext as HisaabApp).open() }; ui.edit(commit = true) { clear() }; assertEquals(ThemeMode.SYSTEM, UiPrefs(context).theme.value) // Records but no settings: not a new user
    }
    @Test fun B08_onePromptIsAskedOnceAndSwitchingOffForgetsThem() { val s = fresh(); s.agree(Sources(setOf(mz), emptySet())); s.owe("a", 5); s.owe("b", 6); assertEquals(mapOf("a" to 5L, "b" to 6L), fresh().owed().toMap()); assertTrue(s.settle("a")); assertFalse(s.settle("a")); s.setEnabled(false); assertTrue(s.owed().isEmpty()); assertFalse(s.settle("b")) }
    @Test fun switchingOffAndOnKeepsTheConnection() { val s = fresh(); s.agree(Sources(setOf(mz), emptySet())); val was = CaptureLink.state.value
        try { CaptureLink.connected(); s.setEnabled(false); assertEquals(CaptureLink.State.CONNECTED, CaptureLink.state.value); s.setEnabled(true); assertEquals(CaptureLink.State.CONNECTED, CaptureLink.state.value) } finally { CaptureLink.state.value = was } }
    @Test fun C01_theStatusSaysWhatIsMissing() {
        fun st(on: Boolean, access: Boolean, any: Boolean, l: CaptureLink.State) = CaptureLink.status(on, access, any, l)
        assertEquals(listOf(CaptureStatus.OFF, CaptureStatus.NEEDS_ACCESS, CaptureStatus.NO_SOURCES, CaptureStatus.ON, CaptureStatus.ON, CaptureStatus.ON, CaptureStatus.NOT_PASSED),
            listOf(st(false, true, true, CaptureLink.State.CONNECTED), st(true, false, true, CaptureLink.State.CONNECTED), st(true, true, false, CaptureLink.State.CONNECTED), st(true, true, true, CaptureLink.State.UNKNOWN), st(true, true, true, CaptureLink.State.WAITING), st(true, true, true, CaptureLink.State.CONNECTED), st(true, true, true, CaptureLink.State.FAILED))) }
}
