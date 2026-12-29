package com.example.hisaabkitaab

import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.data.importexport.*
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.capture.*
import com.example.hisaabkitaab.domain.recurring.*
import java.time.LocalDate
import java.util.Random
import com.example.hisaabkitaab.feature.Pad
import com.example.hisaabkitaab.domain.insight.DaySpend
import com.example.hisaabkitaab.domain.insight.InsightMath
import org.junit.Assert.*
import org.junit.Test

class BoundaryStressTest {
    private val today = LocalDate.of(2026, 12, 29)
    private fun statement(vararg rows: String): StatementPlan {
        val file = StatementPlanner.detect(Csv.read((listOf("Date,Details,Amount,Balance") + rows).joinToString("\n").reader()))!!
        return StatementPlanner.plan(file, file.columns, DateStyle.ISO, "bank", latest = today)
    }

    @Test fun unreadableMiddleBalanceCannotVerify() {
        val p = statement("2026-01-01,A,10,110", "2026-01-02,B,-5,unreadable", "2026-01-03,C,20,125")
        assertFalse(p.verified)
        assertTrue(3 to StatementProblem.BALANCE in p.problems)
        assertEquals(3, p.rows.size)
    }

    @Test fun missingDateCannotHideAnInvalidPayment() {
        val p = statement("2026-01-01,A,10,110", ",Meal,10O,210", "2026-01-03,C,20,130")
        assertFalse(p.verified)
        assertTrue(p.problems.any { it.first == 3 })
    }

    @Test fun neverReverseDistinctDatesToHideAnIncorrectBalance() {
        val p = statement("2026-01-01,A,10,110", "2026-01-02,B,20,100")
        assertFalse(p.verified)
        assertEquals("A", p.rows.first().title)
    }

    @Test fun aClosingMismatchIsReportedEvenWithoutRunningBalances() {
        val p = statement(",Opening balance,,100", "2026-01-01,A,10,", ",Closing balance,,120")
        assertEquals(false, p.checked)
    }

    @Test fun amountsUseConsistentGrouping() {
        for (s in listOf("123,45,678", "1,234,56,789", "1,23,456,789"))
            assertTrue(s, Money.parse(s) is Money.ParseResult.Invalid)
        assertEquals(Money.ParseResult.Ok(0), Money.parseSigned("0,000.00"))
    }

    @Test fun hugePastedAmountIsRejectedWithoutExhaustingTheStack() {
        assertTrue(Money.parse("1" + ",000".repeat(20000)) is Money.ParseResult.Invalid)
    }

    @Test fun resolvedHistoryDoesNotHideCurrentBill() {
        val start = today.minusWeeks(500).toEpochDay()
        val bill = RecurringEntity("r", "Rent", false, 100, "rent", cadence = Cadence.WEEKLY, anchorDay = start, activeFrom = start, createdAt = 0)
        val resolved = List(500) { Resolved("r", start + 7L * it) }
        assertEquals(listOf(today.toEpochDay()), dueItems(listOf(bill), resolved, today).map { it.dueDay })
    }

    @Test fun monthEndSuggestionRecoversAfterFebruary() {
        val history = listOf("2025-12-31", "2026-01-31", "2026-02-28").map {
            PastEntry("Rent", false, "rent", "bank", 500, LocalDate.parse(it))
        }
        assertEquals(LocalDate.of(2026, 3, 31), RecurrenceDetector.detect(history, LocalDate.of(2026, 3, 1)).single().next)
    }

    private fun read(message: String) = (AlertParser.parse(message) as ParseResult.Candidate).observation

    @Test fun labelledIncomingPaymentAndZeroBalance() {
        val o = read("Type: Payment Received\nAmount: PKR 500\nStatus: Completed\nBalance: 0.00")
        assertEquals(Direction.CREDIT, o.direction)
        assertEquals(0L, o.balanceMinor)
    }

    @Test fun foreignBalanceAndFeeAreNotRupees() {
        val o = read("PKR 100 debited from your account ending 1234. Current balance USD 200. Fee USD 5")
        assertNull(o.balanceMinor)
        assertNull(o.feeMinor)
        assertEquals(10000L, o.amountMinor)
    }

    @Test fun neverUseTruncatedFigures() {
        assertNull(read("PKR 100 debited from your account ending 1234. Available balance PKR 250…").balanceMinor)
        assertNull(read("PKR 00000000000000000000123 debited from your account ending 1234").amountMinor)
    }

    @Test fun randomMoneyAndSplitRoundTrips() {
        val rng = Random(745)
        repeat(10000) {
            val minor = 1 + Math.floorMod(rng.nextLong(), Money.MAX_MINOR)
            assertEquals(Money.ParseResult.Ok(-minor), Money.parseSigned(Money.toInput(-minor)))
            val a = rng.nextInt(10001)
            val b = rng.nextInt(10001 - a)
            val weights = listOf(a, b, 10000 - a - b)
            val shares = Money.splitByBasisPoints(minor, weights)
            assertEquals(minor, shares.sum())
            shares.forEachIndexed { i, share -> assertTrue(kotlin.math.abs(share * 10000 - minor * weights[i]) < 10000) }
        }
    }

    @Test fun overspendingCannotWrapIntoSavings() {
        assertEquals(-999, InsightMath.savingsRate(1, 30_000_000))
        assertEquals(50, InsightMath.savingsRate(200_000_000_000_000_000L, 100_000_000_000_000_000L))
    }

    @Test fun refundCannotProduceNegativeDailySpendingForecast() {
        val month = today.withDayOfMonth(1)
        val entries = listOf(DaySpend(month, 10000), DaySpend(month.plusDays(1), -9000))
        val pace = InsightMath.pace(entries, month, month.plusMonths(1), month.plusDays(5))!!
        assertTrue(pace.perDay >= 0)
        assertTrue(pace.projected >= pace.spent)
    }

    @Test fun keypadDoesNotDropTheLastDigitOfMaximumAmount() {
        val pad = Pad()
        "10000000000".forEach { pad.press(it.toString()) }
        assertEquals(Money.MAX_MINOR, pad.minor)
        pad.press("1")
        assertTrue(pad.parsed is Money.ParseResult.Invalid)
    }

    @Test fun groupedOpeningZero() {
        assertEquals(Money.ParseResult.Ok(0), Money.parseSigned("0,000.00"))
    }

    @Test fun validMultiYearCyclesAndLeapDates() {
        val first = LocalDate.of(1996, 1, 1)
        for (i in 0L..4000L) {
            val date = first.plusDays(i)
            val anchor = date.minusMonths(18)
            val end = date.plusMonths(5)
            val occurrences = Recurrence.dueDates(anchor, Cadence.MONTHLY, 1, date, end)
            assertEquals((17L..24L).map { anchor.plusMonths(it) }.filter { it in date..end }, occurrences)
        }
    }
}
