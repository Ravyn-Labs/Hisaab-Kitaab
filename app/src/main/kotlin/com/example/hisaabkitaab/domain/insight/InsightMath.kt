package com.example.hisaabkitaab.domain.insight

import com.example.hisaabkitaab.domain.recurring.Cadence
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class DaySpend(val day: LocalDate, val minor: Long)
/** [perDay] so far, and [projected] by the end if that goes on. An estimate, never a recorded total. */
data class Pace(val spent: Long, val perDay: Long, val projected: Long, val elapsed: Int, val days: Int)
data class Unusual(val id: String, val title: String, val minor: Long, val usual: Long)
data class SpendEntry(val id: String, val title: String, val categoryId: String, val day: LocalDate, val minor: Long)
data class PriceChange(val title: String, val before: Long, val now: Long)

/** A stretch of days and the equally long stretch it is fairly compared with. */
data class Window(val start: LocalDate, val endExclusive: LocalDate, val beforeStart: LocalDate, val beforeEnd: LocalDate)
/** The category that moved most. [before] is zero when it is new, and then no percentage would mean anything. */
data class Shift(val categoryId: String, val now: Long, val before: Long) { val by get() = now - before }

object InsightMath {
    const val MIN_DAYS = 5

    /**
     * A month that is still running is compared with the same number of days of the month before, not with all of it.
     * Dates the user picked are compared with the days just before them.
     */
    fun window(start: LocalDate, endExclusive: LocalDate, today: LocalDate, custom: Boolean): Window {
        val end = if (!custom && today >= start && today < endExclusive) today.plusDays(1) else endExclusive
        val days = ChronoUnit.DAYS.between(start, end)
        if (custom) return Window(start, end, start.minusDays(days), start)
        val before = start.minusMonths(1)
        return Window(start, end, before, if (end == endExclusive) start else minOf(before.plusDays(days), start))
    }

    /** One change worth mentioning, or none: at least a tenth of what was spent before and more than Rs. 100. An increase comes first. */
    fun shift(now: Map<String, Long>, before: Map<String, Long>): Shift? {
        val total = before.values.sumOf { maxOf(0, it) }; if (total <= 0) return null
        val all = (now.keys + before.keys).map { Shift(it, now[it] ?: 0, before[it] ?: 0) }.filter { Math.abs(it.by) >= maxOf(10_000L, total / 10) }
        return all.filter { it.by > 0 }.maxByOrNull { it.by } ?: all.minByOrNull { it.by }
    }

    /**
     * Null in the first [MIN_DAYS] days, when one shop trip would decide everything. A payment of more than half of everything spent, such
     * as rent, happens once, so it is counted once and only the rest is carried forward.
     */
    fun pace(spending: List<DaySpend>, start: LocalDate, endExclusive: LocalDate, today: LocalDate): Pace? {
        val days = ChronoUnit.DAYS.between(start, endExclusive).toInt(); val elapsed = ChronoUnit.DAYS.between(start, today).toInt() + 1
        val list = spending.filter { it.day in start..today }; val spent = list.sumOf { it.minor }
        if (elapsed < MIN_DAYS || elapsed > days || spent <= 0) return null
        val once = list.filter { it.minor * 2 > spent }.sumOf { it.minor }
        val perDay = (spent - once).coerceAtLeast(0) / elapsed
        return Pace(spent, perDay, spent + perDay * (days - elapsed), elapsed, days)
    }

    /** Percent of income kept, below zero when more was spent. Null without income: a share of nothing says nothing. */
    fun savingsRate(income: Long, spending: Long): Int? {
        if (income <= 0) return null
        val earned = BigDecimal.valueOf(income)
        return (earned - BigDecimal.valueOf(spending)).movePointRight(2)
            .divide(earned, 0, RoundingMode.FLOOR)
            .coerceIn(BigDecimal.valueOf(-999), BigDecimal.valueOf(100)).toInt()
    }

    /** At least three times the middle of the category's earlier entries, and only when there are enough of them to say what is usual. */
    fun unusual(now: List<SpendEntry>, history: List<SpendEntry>, enough: Int = 5): List<Unusual> {
        val past = history.groupBy { it.categoryId }.mapValues { (_, l) -> l.map { it.minor }.sorted() }
        return now.mapNotNull { e -> past[e.categoryId]?.takeIf { it.size >= enough }?.let { l -> val usual = l[l.size / 2]; if (usual > 0 && e.minor >= usual * 3) Unusual(e.id, e.title, e.minor, usual) else null } }.sortedByDescending { it.minor - it.usual }
    }

    fun yearly(minor: Long, cadence: Cadence, every: Int): Long = when (cadence) { Cadence.WEEKLY -> minor * 52 / every; Cadence.MONTHLY -> minor * 12 / every; Cadence.YEARLY -> minor / every }
    /** The last two payments of one regular item, when they differ. */
    fun priceChange(title: String, paid: List<Long>): PriceChange? = if (paid.size < 2 || paid[paid.size - 1] == paid[paid.size - 2]) null else PriceChange(title, paid[paid.size - 2], paid.last())
}
