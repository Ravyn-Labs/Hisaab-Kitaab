package com.example.hisaabkitaab.domain.people

import java.time.LocalDate

/** [change] is above zero for a loan and below for a repayment or a write-off, in the order they happened. */
data class LoanEvent(val id: String, val day: LocalDate, val title: String, val change: Long)
data class LoanTerms(val due: LocalDate? = null, val installment: Long? = null, val everyMonths: Int = 1)
/** [nextAmount] is due on [nextDue]. Both are null when nothing was agreed. */
data class Loan(val id: String, val day: LocalDate, val title: String, val amount: Long, val left: Long, val terms: LoanTerms, val nextDue: LocalDate?, val nextAmount: Long?, val history: List<LoanEvent> = emptyList()) {
    fun overdue(today: LocalDate) = left > 0 && nextDue != null && nextDue < today
}

object Loans {
    /**
     * Splits what one person owes into the loans it came from. A repayment the user tied to a loan goes there; anything over, and any
     * repayment that was not tied, settles the oldest first. What is left always adds up to the person's total.
     */
    fun split(events: List<LoanEvent>, tied: Map<String, String>, terms: Map<String, LoanTerms>): List<Loan> {
        val loans = events.filter { it.change > 0 }.sortedBy { it.day }
        val left = loans.associateTo(LinkedHashMap()) { it.id to it.change }
        val history = mutableMapOf<String, MutableList<LoanEvent>>()
        fun allocate(payment: LoanEvent, id: String, amount: Long): Long {
            val balance = left[id] ?: return amount
            val used = minOf(balance, amount)
            if (used > 0) {
                left[id] = balance - used
                history.getOrPut(id) { mutableListOf() }.add(payment.copy(change = -used))
            }
            return amount - used
        }
        // Reserve explicit loan and split allocations before applying older unassigned payments.
        val loose = events.filter { it.change < 0 }.mapNotNull { p ->
            val rest = tied[p.id]?.let { allocate(p, it, -p.change) } ?: -p.change
            if (rest > 0) p to rest else null
        }
        var index = 0
        for ((payment, amount) in loose) {
            var rest = amount
            while (rest > 0 && index < loans.size) {
                val id = loans[index].id
                rest = allocate(payment, id, rest)
                if (left.getValue(id) == 0L) index++
            }
        }
        return loans.map { l ->
            val remaining = left.getValue(l.id); val t = terms[l.id] ?: LoanTerms()
            val part = t.installment?.takeIf { it > 0 }
            // An installment counts once it is fully paid, so a part payment does not move the date.
            val due = if (remaining == 0L) null else if (part == null) t.due else t.due?.plusMonths((l.change - remaining) / part * t.everyMonths)
            Loan(l.id, l.day, l.title, l.change, remaining, t, due, if (due == null) null else if (part == null) remaining else minOf(part - (l.change - remaining) % part, remaining),
                history[l.id].orEmpty().sortedBy { it.day })
        }
    }
}
