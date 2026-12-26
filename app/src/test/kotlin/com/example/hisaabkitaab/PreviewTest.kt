package com.example.hisaabkitaab

import com.example.hisaabkitaab.domain.budget.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PreviewTest {
    private val today = LocalDate.of(2026, 12, 26); private val last = LocalDate.of(2026, 12, 31)
    private fun inputs(liquid: Long, left: Long?, card: Long = 0) = PlanInputs(liquid, 0, 0, card, 0, 0, left)

    /** 113,000 in, 64,195.25 out and a budget of 75,000, then 20,000 tried. */
    @Test fun theFiguresInTheBrief() = PurchaseSimulator.preview(11_300_000, 6_419_525, 2_000_000, false, false, 7_500_000L - 6_419_525, inputs(51_047_900, 7_500_000L - 6_419_525), today, last).run {
        assertEquals(2_880_475L, surplus); assertEquals(-919_525L, budgetLeft); assertEquals(0L, daily) }
    @Test fun recordingMatchesThePreview() {
        val before = inputs(10_000_000, 5_000_000); val p = PurchaseSimulator.preview(0, 0, 600_000, false, false, 5_000_000, before, today, last)
        assertEquals(SpendingPlanner.plan(inputs(9_400_000, 4_400_000), today, last).daily, p.daily); assertEquals(4_400_000L, p.budgetLeft)
    }
    @Test fun aCardPurchaseRaisesTheDebtInstead() = assertEquals(SpendingPlanner.plan(inputs(1_000_000, null, 400_000), today, last).daily, PurchaseSimulator.preview(0, 0, 400_000, false, true, null, inputs(1_000_000, null), today, last).daily)
    @Test fun incomeLeavesTheBudgetAlone() = PurchaseSimulator.preview(0, 100, 600, true, false, 50, inputs(1_000, 50), today, last).run { assertEquals(500L, surplus); assertEquals(50L, budgetLeft); assertEquals(8L, daily) }
    @Test fun calculator() {
        fun v(s: String) = PadCalculator.evaluate(s)?.toPlainString()
        assertEquals("350.00", v("100+250")); assertEquals("700.00", v("100+200×3")); assertEquals("33.33", v("100÷3")); assertEquals("0.30", v("0.1+0.2")); assertEquals("5.00", v("5")); assertEquals("100.00", v("100÷3×3"))
        assertEquals("100.00", v("100+")); assertEquals("1.50", v("1+.5")); assertNull(v("")); assertNull(v("5−5")); assertNull(v("5−9")); assertNull(v("5÷0")); assertNull(v("5+×2")); assertNull(v("."))
    }
    @org.junit.Test fun aRunningMonthIsComparedWithTheSameDaysOfTheLast() {
        fun d(m: Int, day: Int) = java.time.LocalDate.of(2026, m, day)
        val m = com.example.hisaabkitaab.domain.insight.InsightMath
        m.window(d(12, 1), d(12, 31).plusDays(1), d(12, 10), false).let { org.junit.Assert.assertEquals(listOf(d(12, 1), d(12, 11), d(11, 1), d(11, 11)), listOf(it.start, it.endExclusive, it.beforeStart, it.beforeEnd)) }
        m.window(d(3, 1), d(4, 1), d(3, 30), false).let { org.junit.Assert.assertEquals(d(3, 1), it.beforeEnd) } // February is shorter, so all of it
        m.window(d(3, 1), d(4, 1), d(6, 1), false).let { org.junit.Assert.assertEquals(d(2, 1) to d(3, 1), it.beforeStart to it.beforeEnd) }
        m.window(d(5, 10), d(5, 20), d(6, 1), true).let { org.junit.Assert.assertEquals(d(4, 30) to d(5, 10), it.beforeStart to it.beforeEnd) }
    }
    @org.junit.Test fun onlyAChangeWorthMentioningIsMentioned() { val m = com.example.hisaabkitaab.domain.insight.InsightMath
        org.junit.Assert.assertNull(m.shift(mapOf("a" to 90_000L), emptyMap())) // Nothing to compare with
        org.junit.Assert.assertNull(m.shift(mapOf("a" to 104_000L), mapOf("a" to 100_000L)))
        org.junit.Assert.assertEquals("b", m.shift(mapOf("a" to 50_000L, "b" to 40_000L), mapOf("a" to 100_000L))!!.categoryId)
        org.junit.Assert.assertEquals(-50_000L, m.shift(mapOf("a" to 50_000L), mapOf("a" to 100_000L))!!.by)
    }
}
