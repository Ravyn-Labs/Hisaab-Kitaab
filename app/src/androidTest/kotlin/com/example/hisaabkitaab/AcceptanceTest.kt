package com.example.hisaabkitaab

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.data.importexport.*
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import com.example.hisaabkitaab.feature.DataViewModel
import com.example.hisaabkitaab.app.LedgerServices
import com.example.hisaabkitaab.platform.widgets.figuresFlow
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** A student's month from beginning to end. After every step the combined balance, income and spending are read the way each screen reads them. */
@RunWith(AndroidJUnit4::class)
class AcceptanceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val context: Context = inst.targetContext
    private val name = "test-acceptance.db"
    private lateinit var db: AppDatabase; private lateinit var services: LedgerServices
    private val ledger get() = services.ledger; private val capture get() = services.capture
    private val day = LocalDate.now(); private val noon = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(); private val minute = 60_000L
    private lateinit var meezan: LedgerAccount; private lateinit var jazz: LedgerAccount
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 3 }, name); services = LedgerServices(db); ledger.ensureDefaults() }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }

    private fun CommandResult.id() = (this as CommandResult.Success).entryId
    private suspend fun post(c: EntryCommand, title: String = "", on: LocalDate = day) = ledger.post(c, EntryDetails(on, title), java.util.UUID.randomUUID().toString()).id()
    private suspend fun alert(source: String, text: String, at: Long = noon) = (capture.ingest(source, "$at", text, at) as CaptureResult.Drafted).id
    private suspend fun match(id: String) = capture.matches(capture.pending.first()).getValue(id)
    private suspend fun open(m: Long = 800_000, j: Long = 200_000) {
        ledger.createAccounts(listOf(NewAccount("Meezan Bank", AccountKind.BANK, m, day), NewAccount("JazzCash", AccountKind.DIGITAL_WALLET, j, day)), "setup").id()
        meezan = ledger.account("setup:0")!!; jazz = ledger.account("setup:1")!!
    }
    /** Home and Wallets, the scale, the widget, Insights and Activity have to agree. */
    private suspend fun expect(combined: Long, income: Long, spending: Long, step: String) {
        val month = Period.monthly(day); val from = month.start.toEpochDay(); val to = day.toEpochDay() + 1
        val accounts = db.ledger().balances().first(); assertEquals("$step: combined", combined * 100, Figures.combined(accounts.map { Holding(it.kind, it.balanceMinor) }))
        assertEquals("$step: accounts add up", combined * 100, accounts.filter { it.kind.isLiquid }.sumOf { it.balanceMinor })
        val t = db.ledger().periodTotals(from, to).first(); assertEquals("$step: income", income * 100, t.income); assertEquals("$step: spending", spending * 100, t.spending)
        val w = db.ledger().weights(from, to).first(); assertEquals("$step: scale", income * 100 to spending * 100, w.sumOf { it.income } to w.sumOf { it.spending })
        assertEquals("$step: insights", spending * 100, db.ledger().spendingByCategory(from, to).first().sumOf { it.totalMinor })
        figuresFlow(db, flowOf(1)).first()!!.let { assertEquals("$step: widget", combined * 100 to spending * 100, it.combined to it.spent) }
    }
    private suspend fun balance(a: LedgerAccount) = db.ledger().balances().first().single { it.id == a.id }.balanceMinor / 100

    /** Everything before the purchase that is told twice. */
    private suspend fun upToThePurchase() {
        open(); expect(10_000, 0, 0, "opening")
        ledger.confirmDraft(alert("sms", "PKR 20,000 credited to your a/c **1234"), EntryCommand.Income(meezan, 2_000_000, "income.allowance"), EntryDetails(day)).id(); expect(30_000, 20_000, 0, "parents")
        db.manage().insertCategory(CategoryEntity("campus", "Campus food", CategoryDirection.EXPENSE, null, displayOrder = 1000))
        post(EntryCommand.Expense(jazz, 35_000, "campus"), "Biryani with friends"); expect(29_650, 20_000, 350, "campus food")
        db.ledger().activity("biryani", 5).first().single().let { assertEquals("Campus food", it.categoryName); assertEquals("JazzCash", it.accountNames) }
        val out = alert("sms", "PKR 5,000 debited from your a/c **1234", noon + 5 * minute); val into = alert("jazz", "Rs. 5,000 received in your wallet **9876", noon + 6 * minute)
        assertEquals(into, match(out).pair?.id); repeat(2) { ledger.confirmTransfer(out, into, meezan, jazz, "fees").id() }; assertEquals(0, capture.pending.first().size); expect(29_650, 20_000, 350, "transfer")
        post(EntryCommand.Income(meezan, 300_000, "income.allowance"), "Extra"); expect(32_650, 23_000, 350, "extra pocket money")
    }
    private val sms = "PKR 1,250 debited from your a/c **1234 at Example Mart"; private val mail = "You paid Rs. 1,250 at Example Mart from your account"
    private suspend fun buy(draft: String) = ledger.confirmDraft(draft, EntryCommand.Expense(meezan, 125_000, "food.groceries"), EntryDetails(day, "Example Mart")).id()
    private suspend fun statementChangesNothing() {
        val vm = DataViewModel(services, context.contentResolver); val f = File(context.cacheDir, "a.csv"); f.writeText("Example Bank\nDate,Description,Debit,Credit,Balance\n$day,EXAMPLE MART,\"1,250.00\",,\"24,750.00\"\n")
        inst.runOnMainSync { vm.openCsv(Uri.fromFile(f)) }; withTimeout(20_000) { vm.busy.first { !it } }; f.delete()
        val s = vm.statement.value!!; val check = vm.checkStatement(StatementPlanner.plan(s, s.columns, DateStyle.ISO, meezan.id), meezan.id)
        assertEquals("the statement already has it", 1, check.matched.size + check.imported.size)
    }
    private suspend fun finished() { expect(31_400, 23_000, 1_600, "purchase"); assertEquals(24_750L, balance(meezan)); assertEquals(6_650L, balance(jazz)); statementChangesNothing(); expect(31_400, 23_000, 1_600, "statement") }

    @Test fun smsFirstThenEmailAfterConfirming() = runBlocking { upToThePurchase(); buy(alert("sms", sms, noon + 30 * minute))
        val second = alert("mail", mail, noon + 70 * minute); assertTrue(capture.link(second, match(second).entries.single().id)); finished() }
    @Test fun emailFirstBothWaiting() = runBlocking { upToThePurchase(); val first = alert("mail", mail, noon + 30 * minute); val second = alert("sms", sms, noon + 31 * minute)
        assertEquals(first, match(second).twin?.id); assertTrue(capture.merge(second, first)); assertEquals("1234", capture.pending.first().single().accountHint); buy(first); finished() }
    @Test fun writtenByHandFirst() = runBlocking { upToThePurchase(); post(EntryCommand.Expense(meezan, 125_000, "food.groceries"), "Groceries")
        listOf(alert("sms", sms, noon + 30 * minute), alert("mail", mail, noon + 31 * minute)).forEach { assertTrue(capture.link(it, match(it).entries.first { e -> e.title == "Groceries" }.id)) }; finished() }
    @Test fun aCutOffFirstAlert() = runBlocking { upToThePurchase(); val first = alert("mail", "Your account was debited Rs. 1,2… Ref MZN-88120", noon + 30 * minute)
        assertEquals(CaptureResult.AlreadySeen, capture.ingest("sms", "x", "$sms. Ref MZN-88120", noon + 31 * minute)); assertEquals(125_000L, capture.pending.first().single().amountMinor); buy(first); finished() }
    @Test fun anIgnoredAlertStaysIgnored() = runBlocking { upToThePurchase(); assertTrue(capture.ignore(alert("sms", sms, noon + 30 * minute))); assertEquals(CaptureResult.AlreadySeen, capture.ingest("sms", "${noon + 30 * minute}", sms, noon + 30 * minute))
        expect(32_650, 23_000, 350, "ignored"); assertEquals(0, capture.pending.first().size) }
    @Test fun twoRealPurchasesOfTheSameAmount() = runBlocking { upToThePurchase(); buy(alert("sms", sms, noon + 30 * minute)); val second = alert("sms", sms, noon + 90 * minute); assertTrue(match(second).entries.isEmpty()); buy(second); expect(30_150, 23_000, 2_850, "bought twice") }

    @Test fun cashCarriesOverButTheMonthStartsAgain() = runBlocking {
        val last = Period.monthly(day).start.minusDays(3)
        ledger.createAccounts(listOf(NewAccount("Meezan Bank", AccountKind.BANK, 500_000, last.minusDays(5))), "setup").id(); meezan = ledger.account("setup:0")!!
        post(EntryCommand.Income(meezan, 1_000_000, "income.allowance"), "", last); post(EntryCommand.Expense(meezan, 200_000, "food"), "", last); expect(13_000, 0, 0, "new month")
        post(EntryCommand.Expense(meezan, 900_000, "food"), "Planned", day.plusDays(2)); expect(13_000, 0, 0, "dated later")
    }
    @Test fun peopleCardsBrokersAndReversals() = runBlocking {
        open(1_000_000, 0); val card = ledger.account(ledger.createAccount("Card", AccountKind.CREDIT_CARD, 0, day).id())!!; val broker = ledger.account(ledger.createAccount("Broker", AccountKind.BROKER, 0, day).id())!!
        post(EntryCommand.Expense(card, 100_000, "shopping")); expect(10_000, 0, 1_000, "card purchase"); post(EntryCommand.Transfer(meezan, card, 100_000)); expect(9_000, 0, 1_000, "card repaid")
        val bought = post(EntryCommand.Expense(meezan, 50_000, "shopping")); expect(8_500, 0, 1_500, "purchase"); post(EntryCommand.Refund(meezan, 20_000, "shopping", 50_000)); expect(8_700, 0, 1_300, "refund")
        ledger.sendToBroker(meezan, broker, 200_000, day, "b").id(); expect(6_700, 0, 1_300, "broker")
        val ali = ledger.ensurePerson("Ali"); val owes = ledger.account(PersonBalance.receivable(ali))!!
        post(EntryCommand.SharedExpense(meezan, 90_000, 30_000, "food", listOf(owes to 60_000L))); expect(5_800, 0, 1_600, "split bill"); post(EntryCommand.RepaidToUser(meezan, owes, 60_000, 0)); expect(6_400, 0, 1_600, "paid back")
        val lent = post(EntryCommand.Lend(meezan, owes, 100_000)); expect(5_400, 0, 1_600, "lent"); assertTrue(ledger.reverse(lent) is CommandResult.Success); expect(6_400, 0, 1_600, "reversed"); assertNotNull(db.ledger().entry(bought))
    }
    /** A debit of 2,500 that leaves 47,500: starting there, or at 50,000 and taking it once, end the same. */
    @Test fun aReportedBalanceIsNotTakenTwice() = runBlocking {
        for (covered in listOf(true, false)) {
            val id = alert("sms$covered", "PKR 2,500 debited from your a/c **5555 at Example Mart. Closing balance PKR 47,500", noon)
            val a = ledger.openFromBalance("Bank $covered", AccountKind.BANK, id, covered).id(); val account = db.ledger().balances().first().single { it.name == "Bank $covered" }.id
            if (!covered) ledger.confirmDraft(id, EntryCommand.Expense(ledger.account(account)!!, 250_000, "food"), EntryDetails(day)).id()
            assertEquals("$covered $a", 4_750_000L, db.ledger().balances().first().single { it.id == account }.balanceMinor); assertTrue(capture.pending.first().none { it.id == id })
        }
        assertEquals(0L, db.ledger().periodTotals(day.toEpochDay(), day.toEpochDay() + 1).first().income)
    }
    @Test fun aBalanceNotGivenIsUnknownAndNotZero() = runBlocking { ledger.createAccounts(listOf(NewAccount("A", AccountKind.BANK, null, day), NewAccount("B", AccountKind.CASH, 0, day)), "k").id()
        assertEquals(mapOf("A" to false, "B" to true), db.ledger().balances().first().associate { it.name to it.known }); assertEquals(CommandResult.Success("k:0", true), ledger.createAccounts(listOf(NewAccount("A", AccountKind.BANK, null, day)), "k")) }
}
