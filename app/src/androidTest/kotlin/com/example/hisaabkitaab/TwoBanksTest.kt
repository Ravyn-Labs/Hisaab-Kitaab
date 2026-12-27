package com.example.hisaabkitaab

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** The same amount from the same person into two different banks, and one bank telling a payment twice. Everything here is invented. */
@RunWith(AndroidJUnit4::class)
class TwoBanksTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-two-banks.db"
    private val zone = ZoneId.of("Asia/Karachi")
    private val day = LocalDate.of(2026, 10, 3)
    private lateinit var db: AppDatabase
    private lateinit var ledger: LedgerRepository
    private lateinit var capture: CaptureRepository
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 3 }, name); ledger = LedgerRepository(db); capture = CaptureRepository(db) { zone }; ledger.ensureDefaults() }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }

    private val meezan = "invo8.meezan.mb"; private val jazz = "com.techlogix.mobilinkcustomer"; private val messages = "com.example.messages"
    private fun at(h: Int, m: Int, s: Int = 0) = day.atTime(h, m, s).atZone(zone).toInstant().toEpochMilli()
    private val m1 = "Meezan Bank Alert. PKR 100.00 received from AMINA NOOR (MBL AC xxx1111) to your A/C xxx2222 on 03-Oct-2026 at 10:12"
    private fun j(tid: String) = "Raast Incoming Payment. Rs 100 received from AMINA NOOR AC ********1111 in your JazzCash Mobile Account:00000003333 via Raast. TID: $tid"
    private suspend fun pending() = db.capture().pending().first()
    private suspend fun app(source: String, key: String, text: String, time: Long) = capture.ingest(source, key, text, time, Channel.NOTIFICATION)

    @Test fun B01_theSameAmountIntoTwoBanksIsTwoPayments() = runBlocking {
        for (order in listOf(listOf(0, 1), listOf(1, 0))) {
            order.forEach { if (it == 0) app(meezan, "m$order", m1, at(10, 12)) else app(jazz, "j$order", j("TEST9001"), at(10, 13)) }
            val two = pending(); assertEquals(2, two.size); val found = capture.matches(two)
            val m = two.single { it.source == meezan }; val z = two.single { it.source == jazz }
            assertTrue(two.all { it.amountMinor == 10_000L })
            two.forEach { assertNull(found.getValue(it.id).twin); assertNull(found.getValue(it.id).pair); assertTrue(found.getValue(it.id).entries.isEmpty()); assertFalse("POSSIBLE_DUPLICATE" in it.reasons) }
            assertEquals("2222", m.accountHint); assertEquals("3333", z.accountHint)
            assertEquals("AMINA NOOR", m.merchant?.uppercase()); assertEquals("AMINA NOOR", z.merchant?.uppercase())
            two.forEach { capture.ignore(it.id) }; db.openHelper.writableDatabase.execSQL("DELETE FROM capture_draft")
        }
    }

    private suspend fun sms(sender: String, key: String, text: String, time: Long) = capture.ingest(messages, key, text, time, Channel.SMS, sender)
    private suspend fun account(n: String, k: AccountKind) = ledger.account((ledger.createAccount(n, k, 0, day.minusDays(1)) as CommandResult.Success).entryId)!!
    private suspend fun receive(id: String, into: LedgerAccount) = ledger.confirmDraft(id, EntryCommand.Income(into, 10_000, "income.other"), EntryDetails(day))
    private suspend fun balance(a: LedgerAccount) = db.ledger().balances(day.plusDays(30).toEpochDay()).first().single { it.id == a.id }.balanceMinor
    private suspend fun clean() { db.openHelper.writableDatabase.execSQL("DELETE FROM capture_draft") }
    private fun id(r: CaptureResult) = (r as CaptureResult.Drafted).id
    private val j2 = "Your JazzCash account ending 3333 has been credited with PKR 100.00 from AMINA NOOR. Ref TEST9001"

    /** Whatever else happens to agree, two banks are two payments. */
    @Test fun B02_oneClueInCommonNeverJoinsTwoBanks() = runBlocking {
        fun text(ref: String?, end: String?, clock: String?) = "PKR 100.00 received from AMINA NOOR" + (end?.let { " to your A/C xxx$it" } ?: "") + (clock?.let { " on 03-Oct-2026 at $it" } ?: "") + (ref?.let { ". Ref $it" } ?: "")
        for (t in listOf(text(null, null, null), text(null, null, "10:12"), text(null, "2222", "10:12"), text("SAME0001", "2222", "10:12"), text("SAME0001", null, null))) {
            app(meezan, "m", t, at(10, 12)); app(jazz, "j", t, at(10, 12, 20)); sms("8287", "a", t, at(10, 12, 30)) // Bank Alfalah by SMS
            val three = pending(); assertEquals(t, 3, three.size); val found = capture.matches(three)
            three.forEach { d -> assertNull(t, found.getValue(d.id).twin); assertNull(found.getValue(d.id).pair); assertFalse(t, "POSSIBLE_DUPLICATE" in d.reasons || "SOURCES_DISAGREE" in d.reasons) }
            capture.merge(three[0].id, three[1].id).let { assertFalse(it) }; clean()
        }
    }
    @Test fun B02_oneSavedOrIgnoredSaysNothingAboutTheOther() = runBlocking {
        val mb = account("Meezan Bank", AccountKind.BANK); val jc = account("JazzCash", AccountKind.DIGITAL_WALLET)
        receive(id(app(meezan, "m", m1, at(10, 12))), mb); val z = id(app(jazz, "j", j("TEST9001"), at(10, 13)))
        assertTrue(capture.matches(pending()).getValue(z).entries.isEmpty()); assertEquals("UNVERIFIED_FORMAT", pending().single().reasons)
        receive(z, jc); assertEquals(10_000L, balance(mb)); assertEquals(10_000L, balance(jc)); clean()
        capture.ignore(id(app(meezan, "m2", m1, at(10, 12)))); app(jazz, "j2", j("TEST9009"), at(10, 13)); assertFalse("IGNORED_BEFORE" in pending().single().reasons)
    }
    @Test fun B03_oneBankTellingTwiceIsOnePayment() = runBlocking {
        val jc = account("JazzCash", AccountKind.DIGITAL_WALLET)
        for (first in listOf("app", "sms")) {
            suspend fun tell(s: String) = if (s == "app") app(jazz, "k$first", j("TEST9001"), at(10, 13)) else sms("8558", "s$first", j2, at(10, 13, 38))
            val one = id(tell(first)); val other = if (first == "app") "sms" else "app"; assertEquals(CaptureResult.AlreadySeen, tell(other))
            val d = pending().single(); assertEquals(one, d.id); assertEquals("jazzcash", d.bank?.id); assertEquals("3333", d.accountHint)
            assertEquals(setOf(if (other == "sms") Channel.SMS else Channel.NOTIFICATION), capture.matches(pending()).getValue(one).also)
            repeat(3) { assertEquals(CaptureResult.AlreadySeen, tell("app")); assertEquals(CaptureResult.AlreadySeen, tell("sms")) } // Read again after a reconnect
            val before = balance(jc); receive(one, jc); receive(one, jc); assertEquals(before + 10_000, balance(jc)); assertEquals(CaptureResult.AlreadySeen, tell(other)); assertEquals(0, pending().size)
            clean(); ledger.reverse(db.ledger().activity("", 1).first().single().id)
        }
    }
    @Test fun B03_theSmsMayComeAfterTheAppsAlertWasRecorded() = runBlocking {
        val jc = account("JazzCash", AccountKind.DIGITAL_WALLET); receive(id(app(jazz, "j", j("TEST9001"), at(10, 13))), jc)
        assertEquals(CaptureResult.AlreadySeen, sms("8558", "s", j2, at(10, 13, 38))); assertEquals(0, pending().size); assertEquals(10_000L, balance(jc))
    }
    @Test fun B04_allFourTogetherAreThreePayments() = runBlocking {
        val mb = account("Meezan Bank", AccountKind.BANK); val jc = account("JazzCash", AccountKind.DIGITAL_WALLET)
        app(meezan, "1", m1, at(10, 12)); app(jazz, "2", j("TEST9001"), at(10, 13)); sms("8558", "3", j2, at(10, 13, 38)); app(jazz, "4", j("TEST9002"), at(10, 13, 45))
        val three = pending(); assertEquals(3, three.size); val m = capture.matches(three); three.forEach { assertNull(m.getValue(it.id).twin) }
        three.forEach { d -> val r = receive(d.id, if (d.source == meezan) mb else jc) as CommandResult.Success
            assertEquals(0L, db.ledger().postings(r.entryId).sumOf { it.signedMinor }); assertEquals(2, db.ledger().postings(r.entryId).size) }
        assertEquals(10_000L, balance(mb)); assertEquals(20_000L, balance(jc))
    }
    @Test fun B05_theSamePersonTwiceIsTwoPayments() = runBlocking { app(jazz, "1", j("TEST9001"), at(10, 13)); app(jazz, "2", j("TEST9002"), at(10, 13, 30)); assertEquals(2, pending().size); assertTrue(pending().none { "POSSIBLE_DUPLICATE" in it.reasons }) }
    @Test fun B06_whatWasTypedInCountsOnlyForItsOwnBank() = runBlocking {
        val mb = account("Meezan Bank", AccountKind.BANK); val jc = account("JazzCash", AccountKind.DIGITAL_WALLET)
        ledger.post(EntryCommand.Income(mb, 10_000, "income.other"), EntryDetails(day, "Amina"), "hand")
        val z = id(app(jazz, "j", j("TEST9001"), at(10, 13))); assertFalse("POSSIBLE_DUPLICATE" in pending().single().reasons); assertTrue(capture.matches(pending()).getValue(z).entries.isEmpty())
        val m = id(app(meezan, "m", m1, at(10, 12))); val e = capture.matches(pending()).getValue(m).entries.single(); assertEquals("Meezan Bank", e.accountName); assertTrue(capture.link(m, e.id)); assertTrue(capture.unlink(m))
        // Money going out is not money coming in.
        ledger.post(EntryCommand.Expense(jc, 25_000, "food"), EntryDetails(day), "out"); app(jazz, "x", j("TEST9055").replace("Rs 100 ", "Rs 250 "), at(12, 0)); assertFalse(pending().first { it.amountMinor == 25_000L }.reasons.contains("POSSIBLE_DUPLICATE"))
    }
    @Test fun B06_aTransferBetweenMyBanksIsOfferedAndCostsOnlyItsFee() = runBlocking {
        val mb = account("Meezan Bank", AccountKind.BANK); val jc = account("JazzCash", AccountKind.DIGITAL_WALLET)
        val out = id(app(meezan, "m", "PKR 110.00 sent to MY WALLET from your A/C xxx2222 on 03-Oct-2026 at 10:12. Fee PKR 10.00", at(10, 12))); val into = id(app(jazz, "j", j("TEST9001"), at(10, 13)))
        val o = pending().first { it.id == out }; assertEquals(com.example.hisaabkitaab.domain.capture.Direction.DEBIT, o.direction); assertEquals(into, capture.matches(pending()).getValue(out).pair?.id)
        val r = ledger.confirmTransfer(out, into, mb, jc, "fees"); assertTrue("$r", r is CommandResult.Success); assertEquals(-11_000L, balance(mb)); assertEquals(10_000L, balance(jc))
        assertEquals(PeriodTotals(0, 1_000, 0, 1_000), db.ledger().periodTotals(day.toEpochDay(), day.toEpochDay() + 1).first())
    }
    /** Every bank's SMS comes through one SMS app, so an ending learned at one bank must not leak to another. */
    @Test fun B05_anEndingIsRememberedPerBankAndFollowsACorrection() = runBlocking {
        val jc = account("JazzCash", AccountKind.DIGITAL_WALLET); val mb = account("Meezan Bank", AccountKind.BANK); val two = account("Wallet two", AccountKind.DIGITAL_WALLET)
        fun said(end: String, n: Int) = "PKR ${300 + n}.00 credited to your A/C xxx$end from AMINA NOOR"
        val first = id(sms("8558", "1", said("3333", 1), at(9, 0))); val e = (ledger.confirmDraft(first, EntryCommand.Income(jc, 30_100, "income.other"), EntryDetails(day)) as CommandResult.Success).entryId
        val m = id(sms("8079", "2", said("3333", 2), at(9, 5))); val z = id(app(jazz, "3", said("3333", 3), at(9, 9)))
        capture.matches(pending()).let { assertNull(it.getValue(m).usualAccount); assertEquals(jc.id, it.getValue(z).usualAccount) }
        ledger.correct(e, EntryCommand.Income(two, 30_100, "income.other"), EntryDetails(day), "fix"); assertEquals(two.id, capture.matches(pending()).getValue(z).usualAccount); assertEquals(0L, balance(mb))
    }
    @Test fun B07_whatIsNotAPaymentLeavesNothing() = runBlocking {
        for (t in listOf("Your OTP is 482913 for PKR 100.00 at JazzCash", "Rs 100 payment to AMINA NOOR failed", "AMINA NOOR has requested Rs 100 from you", "Get up to Rs 100 cashback! Offer valid today", "Rs 100 will be debited from your account"))
            assertTrue(t, app(jazz, t, t, at(10, 0)) is CaptureResult.Ignored)
        assertEquals(0, pending().size)
        app(jazz, "ok", j("TEST9001"), at(10, 13)); val stored = db.openHelper.readableDatabase.query("SELECT * FROM capture_draft").use { c -> c.moveToFirst(); (0 until c.columnCount).joinToString { c.getString(it).orEmpty() } }
        listOf("Raast", "received from", "00000003333", "TEST9001", "1111").forEach { assertFalse(it, it in stored) }
    }
}
