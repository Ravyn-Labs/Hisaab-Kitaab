package com.example.hisaabkitaab.domain.ledger

/** One account as the figures need it. */
data class Holding(val kind: AccountKind, val minor: Long)

/**
 * What each headline figure means. Every screen, the widget and the planner use these, so the same words always give the same number.
 *
 * - Combined balance: recorded money today in cash, bank and digital wallet accounts. It carries over from month to month.
 * - Money set aside in funds, or held for someone else, is inside that total and is named there. It is never added on top.
 * - Card debt, loans, broker money and entries dated later are outside it and are listed on their own.
 */
object Figures {
    fun combined(all: Iterable<Holding>): Long = all.filter { it.kind.isLiquid }.fold(0L) { a, h -> Math.addExact(a, h.minor) }
    /** What is owed on cards. A card that was paid too much is not a debt, and not cash either. */
    fun cardDebt(all: Iterable<Holding>): Long = all.filter { it.kind == AccountKind.CREDIT_CARD }.fold(0L) { a, h -> Math.addExact(a, maxOf(0L, -h.minor)) }
}
