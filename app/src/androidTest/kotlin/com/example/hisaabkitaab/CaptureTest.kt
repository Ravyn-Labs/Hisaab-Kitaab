package com.example.hisaabkitaab

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.capture.ReviewReason
import com.example.hisaabkitaab.domain.ledger.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class CaptureTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-capture.db"
    private val at = 1_773_100_800_000L
    private lateinit var db: AppDatabase
    private lateinit var ledger: LedgerRepository
    private lateinit var capture: CaptureRepository
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 3 }, name); ledger = LedgerRepository(db); capture = CaptureRepository(db) { ZoneOffset.UTC }; ledger.ensureDefaults() }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }
    private suspend fun pending() = db.capture().pending().first()
    private val alert = "You purchased PKR 700 at Example Cafe"

    @Test fun P08_P20_redeliveryIsOneDraftButChangedContentIsKept() = runBlocking {
        val r = (1..6).map { async(Dispatchers.IO) { capture.ingest("app.a", "k", alert, at) } }.awaitAll()
        assertEquals(1, r.count { it is CaptureResult.Drafted }); assertEquals(1, pending().size)
        capture.ingest("app.a", "k", "You purchased PKR 900 at Example Cafe", at); assertEquals(2, pending().size)
    }
    @Test fun P09_P10_references() = runBlocking {
        capture.ingest("app.a", "1", "$alert. Ref AAAA-1", at); capture.ingest("app.a", "2", "$alert. Ref AAAA-2", at)
        assertEquals(2, pending().size); assertTrue(pending().none { "POSSIBLE_DUPLICATE" in it.reasons })
        assertEquals(CaptureResult.AlreadySeen, capture.ingest("app.b", "9", "PKR 700 debited. Ref AAAA-1", at + 1000))
    }
    @Test fun P11_sameAmountIsFlaggedNotMerged() = runBlocking {
        capture.ingest("app.a", "1", alert, at); capture.ingest("app.a", "2", alert, at + 1000)
        assertEquals(1, pending().count { ReviewReason.POSSIBLE_DUPLICATE.name in it.reasons }); assertEquals(2, pending().size)
    }
    @Test fun P03_ignoredTextLeavesNothing() = runBlocking {
        assertTrue(capture.ingest("app.a", "1", "OTP 123456 for payment PKR 1000", at) is CaptureResult.Ignored); assertEquals(0, pending().size)
    }
    @Test fun confirmOnceIgnoreOnceAndManualDuplicateFlag() = runBlocking {
        val day = LocalDate.of(2026, 3, 10)
        val cash = ledger.account((ledger.createAccount("Cash", AccountKind.CASH, 100_000, day) as CommandResult.Success).entryId)!!
        val id = (capture.ingest("app.a", "1", alert, at) as CaptureResult.Drafted).id
        val c = EntryCommand.Expense(cash, 70_000, "food")
        val r = (1..5).map { async(Dispatchers.IO) { ledger.confirmDraft(id, c, EntryDetails(day)) } }.awaitAll()
        assertEquals(1, r.count { !(it as CommandResult.Success).alreadyApplied })
        assertEquals(30_000L, db.ledger().balances().first().single().balanceMinor); assertEquals(0, pending().size)
        assertFalse(capture.ignore(id)); assertEquals(CaptureResult.AlreadySeen, capture.ingest("app.a", "1", alert, at))
        val other = (capture.ingest("app.a", "5", "Paid Rs 55", at) as CaptureResult.Drafted).id
        assertTrue(capture.ignore(other)); assertEquals(CommandResult.Conflict, ledger.confirmDraft(other, c, EntryDetails(day)))
        ledger.post(EntryCommand.Expense(cash, 12_300, "food"), EntryDetails(day), "manual")
        capture.ingest("app.a", "6", "Paid Rs 123", at); assertTrue("POSSIBLE_DUPLICATE" in pending().single().reasons)
    }

    // --- One payment, told more than once
    private val day = LocalDate.of(2026, 3, 10)
    private suspend fun account(n: String, k: AccountKind, minor: Long) = ledger.account((ledger.createAccount(n, k, minor, day) as CommandResult.Success).entryId)!!
    private suspend fun match(id: String) = capture.matches(pending()).getValue(id)
    private suspend fun drafted(source: String, key: String, text: String, time: Long = at) = (capture.ingest(source, key, text, time) as CaptureResult.Drafted).id
    private suspend fun total() = db.ledger().balances(day.toEpochDay()).first().filter { it.kind.isLiquid }.sumOf { it.balanceMinor }
    private val minute = 60_000L

    @Test fun aSecondSourceAfterConfirmingIsOfferedTheEntryAndNotPosted() = runBlocking {
        val bank = account("Bank", AccountKind.BANK, 1_000_000)
        val sms = drafted("sms", "1", "PKR 1,250 debited from a/c **1234 at Example Mart"); ledger.confirmDraft(sms, EntryCommand.Expense(bank, 125_000, "food"), EntryDetails(day))
        val mail = drafted("mail", "2", "You paid Rs. 1,250 at Example Mart", at + 40 * minute)
        assertTrue("POSSIBLE_DUPLICATE" in pending().single().reasons)
        assertTrue(capture.link(mail, match(mail).entries.single().id)); assertEquals(0, pending().size); assertEquals(875_000L, total())
        // The same shop again from the same source is a second purchase.
        val again = drafted("sms", "3", "PKR 1,250 debited from a/c **1234 at Example Mart", at + 60 * minute); assertTrue(match(again).entries.isEmpty())
    }
    @Test fun aReferenceSeenAfterConfirmingIsKeptAsEvidence() = runBlocking {
        val bank = account("Bank", AccountKind.BANK, 1_000_000)
        val sms = drafted("sms", "1", "PKR 1,250 debited. Ref ABC-9911"); val entry = (ledger.confirmDraft(sms, EntryCommand.Expense(bank, 125_000, "food"), EntryDetails(day)) as CommandResult.Success).entryId
        assertEquals(CaptureResult.AlreadySeen, capture.ingest("mail", "2", "PKR 1,250 debited. Ref ABC-9911. Available balance PKR 8,750", at + minute))
        assertEquals(1, capture.linkedTo(db.ledger().entry(entry)!!.logicalEventId).size); assertEquals(0, pending().size); assertEquals(875_000L, total())
    }
    @Test fun aCutOffAlertIsCompletedByTheFullOne() = runBlocking {
        capture.ingest("mail", "1", "Your account was debited PKR 1,2… Ref ABC-7700", at); assertNull(pending().single().amountMinor)
        assertEquals(CaptureResult.AlreadySeen, capture.ingest("sms", "2", "Your account **1234 was debited PKR 1,250 at Example Mart. Ref ABC-7700", at + minute))
        pending().single().let { assertEquals(125_000L, it.amountMinor); assertEquals("1234", it.accountHint); assertFalse("UNREADABLE" in it.reasons) }
    }
    @Test fun aCutOffAlertWithoutAReferenceIsOnlyOffered() = runBlocking {
        val first = drafted("mail", "1", "Your account was debited PKR 1,2…"); val full = drafted("sms", "2", "Your account was debited PKR 1,250 at Example Mart", at + minute)
        assertEquals(first, match(full).twin?.id); assertTrue(capture.merge(full, first)); assertEquals(125_000L, pending().single().amountMinor)
    }
    @Test fun sourcesThatDisagreeAreShown() = runBlocking {
        drafted("mail", "1", "PKR 1,250 debited. Ref ABC-5500"); val b = drafted("sms", "2", "PKR 1,350 debited. Ref ABC-5500", at + minute)
        assertTrue("SOURCES_DISAGREE" in pending().first { it.id == b }.reasons); assertEquals(2, pending().size)
    }
    @Test fun anIgnoredPaymentToldAgainSaysSo() = runBlocking {
        assertTrue(capture.ignore(drafted("sms", "1", "PKR 640 debited at Example Mart"))); drafted("mail", "2", "You paid Rs. 640 at Example Mart", at + minute)
        assertTrue("IGNORED_BEFORE" in pending().single().reasons)
        assertTrue(capture.ignore(drafted("sms", "3", "PKR 999 debited. Ref QQQ-1000"))); assertEquals(CaptureResult.AlreadySeen, capture.ingest("mail", "4", "PKR 999 debited. Ref QQQ-1000", at))
    }
    @Test fun bothSidesOfATransferEnteredByHandAreRecognised() = runBlocking {
        val bank = account("Bank", AccountKind.BANK, 1_000_000); val wallet = account("Wallet", AccountKind.DIGITAL_WALLET, 0)
        ledger.post(EntryCommand.Transfer(bank, wallet, 500_000), EntryDetails(day), "t")
        val out = drafted("sms", "1", "PKR 5,000 debited from your a/c **1234"); val into = drafted("sms", "2", "PKR 5,000 credited to your wallet **9876", at + minute)
        listOf(out, into).forEach { assertTrue(capture.link(it, match(it).entries.single().id)) }
        assertEquals(0, pending().size); assertEquals(1_000_000L, total())
    }
    @Test fun theOtherSideOfATransferArrivingLateIsRecognised() = runBlocking {
        val bank = account("Bank", AccountKind.BANK, 1_000_000); val wallet = account("Wallet", AccountKind.DIGITAL_WALLET, 0)
        ledger.confirmDraft(drafted("sms", "1", "PKR 5,000 debited from your a/c **1234"), EntryCommand.Transfer(bank, wallet, 500_000), EntryDetails(day))
        val into = drafted("sms", "2", "PKR 5,000 credited to your wallet **9876", at + 90 * minute); assertFalse("POSSIBLE_DUPLICATE" in pending().single().reasons)
        assertEquals("Wallet", match(into).entries.single().accountName)
    }
    @Test fun theLastChoiceForANameIsRemembered() = runBlocking {
        val bank = account("Bank", AccountKind.BANK, 1_000_000)
        ledger.confirmDraft(drafted("sms", "1", "PKR 300 debited from a/c **1234 at Example Mart"), EntryCommand.Expense(bank, 30_000, "food"), EntryDetails(day))
        match(drafted("sms", "2", "PKR 450 debited from a/c **1234 at EXAMPLE MART", at + 60 * minute)).let { assertEquals("food", it.usualCategory); assertEquals(bank.id, it.usualAccount) }
    }
}
