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
    private fun banks(vararg n: String) = BankSenders.among(n.toList())
    private fun fresh() = CaptureSettings(context)
    @Before @After fun wipe() { prefs.edit(commit = true) { clear() }; runBlocking { (context.applicationContext as HisaabApp).deleteEverything() }; ui.edit(commit = true) { clear() } }

    @Test fun A01_theAppsOfMyBanksAreTickedAndNothingElse() { val s = fresh()
        s.sources(banks("Cash", "Meezan Bank", "JazzCash", "SadaPay"), here).let { assertEquals(setOf(mz, jz), it.apps); assertEquals(setOf("8079", "8558"), it.senders) } // SadaPay is not on this phone, and its number is not confirmed.
        assertFalse(s.enabled.value); assertFalse(s.allows(mz)); assertFalse(s.allowsSender("8079")); assertTrue(s.packages.value.isEmpty()); assertFalse(s.sources(banks("Cash"), here).any) }
    @Test fun bankAppsOnThePhoneAreTickedWithoutAnAccount() { val s = fresh(); val found = BankSenders.among(listOf("Cash"), here); assertEquals(listOf("JazzCash", "Meezan Bank"), found.map { it.name })
        assertEquals(Sources(setOf(mz, jz), setOf("8079", "8558")), s.sources(found, here)); assertFalse(s.enabled.value); s.setPackage(jz, false); s.setBank(BankSenders.byId("jazzcash")!!, false); s.agree(s.sources(found, here))
        assertEquals(Sources(setOf(mz), setOf("8079")), s.sources(BankSenders.among(emptyList(), here + "com.sadapay.app"), here + "com.sadapay.app")) } // Installed later: shown, not read.
    @Test fun aBanksSendersFollowItsApp() { val s = fresh(); val sada = BankSenders.byId("sadapay")!!; val allied = BankSenders.byId("alliedbank")!!; val (one, two) = allied.packages.toList(); s.agree(Sources())
        s.setBankApp(sada, sada.packages.single(), true, emptySet()); assertTrue(s.allows(sada.packages.single())); assertTrue(s.allowsSender("8890"))
        s.setBankApp(sada, sada.packages.single(), false, s.packages.value); assertFalse(s.allowsSender("8890")); assertTrue(s.packages.value.isEmpty())
        s.setBankApp(allied, one, true, emptySet()); s.setBankApp(allied, two, true, s.packages.value); s.setBankApp(allied, one, false, s.packages.value); assertTrue(s.allowsSender("9080")); s.setBankApp(allied, two, false, s.packages.value); assertFalse(s.allowsSender("9080")) }
    @Test fun A02_theLastChoiceWinsThroughEveryChange() { val s = fresh(); val both = banks("Meezan Bank", "JazzCash")
        assertEquals(setOf(mz), s.sources(banks("Meezan Bank"), here).apps); assertEquals(setOf(mz, jz), s.sources(both, here).apps) // An account added or taken away before agreeing
        s.setPackage(jz, false); s.setBank(BankSenders.byId("jazzcash")!!, false); assertEquals(Sources(setOf(mz), setOf("8079")), fresh().sources(both, here)) // Also after the app was closed
        s.agree(fresh().sources(both, here)); assertTrue(s.allows(mz)); assertFalse(s.allows(jz)); s.setEnabled(false); assertFalse(s.allows(mz)); s.setEnabled(true); assertEquals(setOf(mz), s.sources(both, here).apps)
        s.setPackage(mz, false); assertEquals(emptySet<String>(), fresh().sources(both, here).apps); assertFalse(s.allows(mz)) }
    @Test fun A03_aFindAfterAgreeingIsNotAdded() { val s = fresh(); s.agree(s.sources(banks("Meezan Bank"), here)); val v = s.sources(banks("Meezan Bank", "JazzCash"), here); assertEquals(setOf(mz), v.apps); assertEquals(setOf("8079"), v.senders)
        assertTrue(fresh().run { sources(banks("My salary account"), here) }.apps == setOf(mz)) }
    @Test fun A04_anUpdateReadsNothingNew() {
        prefs.edit(commit = true) { putBoolean("enabled", true); putLong("consentAt", 5); putStringSet("senders", setOf("8079")) }
        fresh().sources(banks("Meezan Bank", "JazzCash"), here).let { assertTrue(it.apps.isEmpty()); assertEquals(setOf("8079"), it.senders) }
        prefs.edit(commit = true) { putStringSet("senders", emptySet()) }; assertFalse(fresh().sources(banks("Meezan Bank"), here).any) }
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
