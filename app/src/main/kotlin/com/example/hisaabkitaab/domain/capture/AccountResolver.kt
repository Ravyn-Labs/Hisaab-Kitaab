package com.example.hisaabkitaab.domain.capture

import com.example.hisaabkitaab.domain.ledger.AccountKind

/** One of the user's accounts, as far as choosing between them goes. */
data class Place(val id: String, val name: String, val kind: AccountKind, val archived: Boolean = false, /** Last digits of its own number, when known. */ val masked: String? = null)
/** An account a rule names. [scoped] when the rule asks for an account ending or a source, not only a shop. */
data class RuledAccount(val id: String, val scoped: Boolean)
/** Why there is no answer: several fit, or none does. */
enum class AccountQuestion { WHICH, NONE }
/** [bank] is set when the account was chosen because of where the alert came from. */
data class AccountPick(val accountId: String?, val question: AccountQuestion? = null, val bank: BankSender? = null)

/**
 * Which account an alert is about. The card, the form and the one-tap button all ask here, so they can never disagree.
 * Nothing is guessed: without a clear answer the user is asked, and a bank's alert never falls back to cash or to another bank.
 */
object AccountResolver {
    /** Two endings that could be the same account. Some banks show three digits and some four. */
    fun alike(a: String?, b: String?) = a == null || b == null || a.endsWith(b) || b.endsWith(a)

    /** [credit] is null when the alert does not say which way the money went. [usual] is what the user confirmed before for this bank and ending. */
    fun resolve(bank: BankSender?, credit: Boolean?, hint: String?, places: List<Place>, usual: String?, rule: RuledAccount?): AccountPick {
        val fits = places.filter { !it.archived && (it.kind.isLiquid || it.kind == AccountKind.CREDIT_CARD && credit != true) }
        fun of(p: Place) = BankSenders.of(p.name)
        // An account the user renamed no longer names its bank. It is neither ruled out nor assumed.
        val possible = if (bank == null) fits else fits.filter { p -> p.kind != AccountKind.CASH && of(p).let { it == null || it == bank } }
        val pool = if (bank == null) emptyList() else possible.filter { of(it) == bank }
        fun pick(id: String) = AccountPick(id, bank = bank?.takeIf { b -> pool.any { it.id == id } && b == of(pool.first { it.id == id }) })

        if (hint != null) possible.filter { it.masked != null && alike(it.masked, hint) }.singleOrNull()?.let { return pick(it.id) }
        usual?.takeIf { id -> possible.any { it.id == id && it.kind != AccountKind.CASH } }?.let { return pick(it) }
        rule?.takeIf { r -> if (bank == null) possible.any { it.id == r.id } else pool.any { it.id == r.id } || r.scoped && possible.any { it.id == r.id } }?.let { return pick(it.id) }
        if (bank == null) return AccountPick(null, AccountQuestion.WHICH)
        return when {
            pool.isEmpty() -> AccountPick(null, AccountQuestion.NONE)
            pool.size > 1 -> AccountPick(null, AccountQuestion.WHICH)
            // Its own number is known and is a different one.
            hint != null && pool[0].masked != null && !alike(pool[0].masked, hint) -> AccountPick(null, AccountQuestion.WHICH)
            else -> pick(pool[0].id)
        }
    }
}
