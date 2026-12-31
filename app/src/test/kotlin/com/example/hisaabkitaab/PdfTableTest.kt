package com.example.hisaabkitaab

import com.example.hisaabkitaab.data.importexport.*
import org.junit.Assert.*
import org.junit.Test
import java.io.StringReader
import java.time.LocalDate

/** Statements as words with positions, the way a PDF gives them. All of them are invented and none is a real bank's layout. */
class PdfTableTest {
    private val late = LocalDate.of(2027, 1, 1)
    /** Text columns start at their place, figures end at theirs. Each letter is six units wide. */
    private class Sheet(val page: Int, val columns: Map<String, Float> = mapOf("Date" to 50f, "Description" to 130f, "Debit" to -340f, "Credit" to -430f, "Balance" to -520f)) {
        val words = ArrayList<Word>(); var y = 100f
        fun at(x: Float, text: String) { var left = if (x < 0) -x - text.length * 6 else x; text.split(' ').forEach { w -> words += Word(page, w, left, y, left + w.length * 6, y + 10); left += w.length * 6 + 3 } }
        fun line(vararg cells: String, gap: Float = 24f) { columns.values.zip(cells).forEach { (x, t) -> if (t.isNotEmpty()) at(x, t) }; y += gap }
        fun head() = line(*columns.keys.toTypedArray()); fun free(text: String, x: Float = 50f, gap: Float = 24f) { at(x, text); y += gap }
    }
    private fun build(vararg s: Sheet) = PdfTable.build(s.flatMap { it.words })
    private fun file(vararg s: Sheet) = (build(*s) as PdfTableResult.Found).file
    private fun plan(f: StatementFile, style: DateStyle = DateStyle.ISO) = StatementPlanner.plan(f, f.columns, style, "acc", false, late)
    private fun first() = Sheet(1).apply { free("Example Bank"); free("Statement in PKR October 2026"); head(); line("", "Opening balance", "", "", "1000.00"); line("2026-10-02", "Campus Cafe", "125.50", "", "874.50"); line("2026-10-03", "Project payment", "", "750.00", "1624.50"); y = 700f; free("Synthetic"); at(-520f, "Page 1 of 2") }
    private fun second(bus: String = "1574.50") = Sheet(2).apply { free("Example Bank"); free("Statement in PKR October 2026"); head(); line("2026-10-04", "Bus fare", "50.00", "", bus); line("2026-10-04", "Bus fare", "50.00", "", "1524.50"); line("2026-10-05", "Book return", "", "25.50", "1550.00"); line("", "Closing balance", "", "", "1550.00"); y = 700f; at(-520f, "Page 2 of 2") }

    @Test fun twoPagesBecomeOneTable() = plan(file(first(), second())).run {
        assertEquals(listOf(-12_550L, 75_000L, -5_000L, -5_000L, 2_550L), rows.map { it.signedMinor }); assertEquals(100_000L, opening); assertEquals(155_000L, closing); assertEquals(emptyList<Any>(), problems + gaps.toList()); assertTrue(verified); assertEquals(5, rows.map { it.stableKey }.toSet().size) }
    @Test fun theOrderTheTextIsStoredInMeansNothing() { val f = file(first(), second()); val words = (first().words + second().words).shuffled(java.util.Random(7)); assertEquals(f.rows, (PdfTable.build(words) as PdfTableResult.Found).file.rows) }
    @Test fun aPdfAndACsvOfTheSameMonthGiveTheSameRows() {
        val csv = "Date,Description,Debit,Credit,Balance\n,Opening balance,,,1000.00\n2026-10-02,Campus Cafe,125.50,,874.50\n2026-10-03,Project payment,,750.00,1624.50\n2026-10-04,Bus fare,50.00,,1574.50\n2026-10-04,Bus fare,50.00,,1524.50\n2026-10-05,Book return,,25.50,1550.00\n,Closing balance,,,1550.00"
        assertEquals(plan(StatementPlanner.detect(Csv.read(StringReader(csv)))!!).rows.map { it.stableKey }, plan(file(first(), second())).rows.map { it.stableKey }) }
    @Test fun onePaisaIsNamedOnceAndWithItsPlace() { val f = file(first(), second("1574.51")); plan(f).run { assertEquals(false, checked); assertFalse(verified); val (n, what) = problems.single(); assertEquals(StatementProblem.BALANCE, what); assertEquals(157_451L to 157_450L, gaps[n]); assertEquals(RowPlace(2, 1), f.place(n)) } }
    @Test fun aLongDescriptionGoesOnBelowAndASecondPageMayHaveNoHeading() {
        val a = Sheet(1).apply { head(); line("2026-10-02", "Transfer to a friend", "1,250.00", "", "8,750.00", gap = 12f); at(130f, "for the shared dinner 14"); y += 24f }
        val b = Sheet(2).apply { line("2026-10-03", "Tea", "50.00", "", "8,700.00") }
        plan(file(a, b)).run { assertEquals(listOf("Transfer to a friend for the shared dinner 14", "Tea"), rows.map { it.title }); assertEquals(listOf(-125_000L, -5_000L), rows.map { it.signedMinor }); assertEquals(true, checked) } }
    @Test fun currencySignsAndSidesStayWithTheirFigure() {
        val cols = mapOf("Date" to 50f, "Particulars" to 130f, "Amount" to -360f, "Balance" to -500f)
        val s = Sheet(1, cols).apply { head(); line("02/10/2026", "Shop", "Rs. 1,000.00 DR", "9,000.00 CR"); line("03/10/2026", "Pay", "500.00 CR", "9,500.00 CR") }
        plan(file(s), DateStyle.DAY_FIRST).run { assertEquals(listOf(-100_000L, 50_000L), rows.map { it.signedMinor }); assertEquals(true, checked) } }
    @Test fun wrappedHeadingsAndBankDatesPreserveBothSides() {
        val s = Sheet(1).apply {
            line("Transaction", "Transaction", "Withdrawal", "Deposit", "Running", gap = 13f)
            line("Date", "Details", "Amount", "Amount", "Balance")
            line("02-OCT-2026", "Shop", "1,250.00", "", "8,750.00Cr")
            line("03-Oct-26", "Salary", "", "500.00", "9,250.00Cr")
        }
        val f = file(s)
        assertEquals(listOf(DateStyle.LONG), ImportPlanner.dateStyles(f.rows, f.columns.date))
        plan(f, DateStyle.LONG).run {
            assertEquals(listOf(-125_000L, 50_000L), rows.map { it.signedMinor })
            assertEquals(listOf("Shop", "Salary"), rows.map { it.title })
            assertEquals(925_000L, closing)
            assertTrue(verified)
        }
    }

    @Test fun dateOnSecondLineWithAmountsOnFirstAndNoRepeatedHeading() {
        val s = Sheet(1).apply {
            line("Posting", "Particulars", "Debit", "Credit", "Balance", gap = 13f)
            line("Date", "", "(PKR)", "(PKR)", "(PKR)")
            line("2026-10-02", "Shop", "125.00", "", "875.00")
        }
        val next = Sheet(2).apply { line("2026-10-03", "Deposit", "", "50.00", "925.00") }
        val f = file(s, next)
        assertEquals(RowPlace(2, 1), f.place(3))
        assertTrue(plan(f).verified)
    }

    @Test fun abbreviatedHeadingsAndSeparateDrCrAreNotLost() {
        val s = Sheet(1).apply {
            line("Txn Dt", "Narration", "Amt", "Dr/Cr", "Bal")
            line("02/10/2026", "Shop", "1,000.00", "DR", "9,000.00")
            line("03/10/2026", "Pay", "500.00", "CR", "9,500.00")
        }
        plan(file(s), DateStyle.DAY_FIRST).run {
            assertEquals(listOf(-100_000L, 50_000L), rows.map { it.signedMinor })
            assertTrue(verified)
        }
    }

    @Test fun attachedDebitAndCreditMarkersKeepTheirSigns() {
        val s = Sheet(1, mapOf("Date" to 50f, "Particulars" to 130f, "Amount" to -360f, "Balance" to -500f)).apply {
            head()
            line("2026-10-02", "Shop", "1,000.00DR", "9,000.00CR")
            line("2026-10-03", "Pay", "500.00(CR)", "9,500.00CR")
        }
        val p = plan(file(s))
        assertEquals(listOf(-100_000L, 50_000L), p.rows.map { it.signedMinor })
        assertTrue(p.verified)
    }

    @Test fun mixedColumnOrderAcrossPagesCannotSilentlyReversePayments() {
        val a = Sheet(1).apply { head(); line("2026-10-02", "Shop", "100.00", "", "900.00") }
        val b = Sheet(2).apply {
            line("Date", "Description", "Credit", "Debit", "Balance")
            line("2026-10-03", "Pay", "500.00", "", "1,400.00")
        }
        assertEquals(PdfTableResult.NoTable, build(a, b))
    }

    @Test fun incompleteOrForeignAmountColumnsAreNotImportedAsRupeeIncome() {
        fun example(vararg labels: String) = Sheet(1).apply {
            line("Date", "Details", *labels)
            line("2026-10-02", "Shop", "100.00", "", "900.00")
        }
        assertEquals(PdfTableResult.NoTable, build(example("Amount", "Amount", "Balance")))
        assertEquals(PdfTableResult.NoTable, build(example("Debit Amount", "", "Balance")))
        assertEquals(PdfTableResult.ForeignCurrency, build(example("Debit", "Credit", "Balance (USD)")))
    }

    @Test fun newestFirstIsTurnedRound() { val s = Sheet(1).apply { head(); line("2026-10-04", "B", "100.00", "", "850.00"); line("2026-10-03", "A", "", "50.00", "950.00") }; plan(file(s)).run { assertEquals(listOf("A", "B"), rows.map { it.title }); assertEquals(true, checked) } }
    @Test fun whatCannotBeReadIsShownNotGuessed() {
        val s = Sheet(1).apply { head(); line("2026-10-02", "Good", "100.00", "", "900.00"); line("2026-10-03", "Dollars", "USD 5.00", "", "890.00"); line("2026-99-03", "No such day", "10.00", "", "880.00"); line("2026-10-05", "Three decimals", "1.234", "", "878.00") }
        plan(file(s)).run { assertEquals(1, rows.size); assertEquals(listOf(StatementProblem.AMOUNT, StatementProblem.DATE, StatementProblem.AMOUNT), problems.filter { it.second != StatementProblem.BALANCE }.map { it.second }); assertFalse(verified) } }
    @Test fun statementsThatAreNotOneRupeeAccountAreTurnedAway() {
        fun top(vararg t: String) = Sheet(1).apply { t.forEach { free(it) }; head(); line("2026-10-02", "A", "1.00", "", "9.00") }
        assertEquals(PdfTableResult.ForeignCurrency, build(top("Currency: USD"))); assertEquals(PdfTableResult.SeveralAccounts, build(top("Account No: 0000001111", "Account No: 0000002222"))); assertTrue(build(top("Account No: 0000001111", "Currency: PKR")) is PdfTableResult.Found)
        assertEquals(PdfTableResult.NoText, PdfTable.build(emptyList())); assertEquals(PdfTableResult.NoTable, build(Sheet(1).apply { free("Dear customer"); free("Nothing here on 2026-10-02 of 50.00") })); assertEquals(PdfTableResult.NoTable, build(Sheet(1).apply { head() })) }
}
