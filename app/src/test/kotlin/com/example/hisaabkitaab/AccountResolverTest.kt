package com.example.hisaabkitaab

import com.example.hisaabkitaab.domain.capture.*
import com.example.hisaabkitaab.domain.ledger.AccountKind
import org.junit.Assert.*
import org.junit.Test

/** Which account an alert is put against, and when the user is asked instead. All accounts are invented. */
class AccountResolverTest {
    private val cash = Place("cash", "Cash", AccountKind.CASH); private val mb = Place("mb", "Meezan Bank", AccountKind.BANK); private val jc = Place("jc", "JazzCash", AccountKind.DIGITAL_WALLET)
    private val meezan = BankSenders.byId("meezanbank")!!; private val jazz = BankSenders.byId("jazzcash")!!
    private fun pick(bank: BankSender?, places: List<Place>, hint: String? = null, usual: String? = null, rule: RuledAccount? = null, credit: Boolean? = true) = AccountResolver.resolve(bank, credit, hint, places, usual, rule)

    @Test fun eachBankGetsItsOwnAccount() { val all = listOf(cash, mb, jc); assertEquals("mb", pick(meezan, all).accountId); assertEquals("jc", pick(jazz, all).accountId); assertEquals(jazz, pick(jazz, all).bank) }
    @Test fun neverCashOrAnotherBank() {
        assertEquals(AccountPick(null, AccountQuestion.NONE), pick(jazz, listOf(cash, mb))); assertEquals(AccountQuestion.NONE, pick(jazz, listOf(cash)).question)
        assertNull(pick(jazz, listOf(cash, mb), "3333", usual = "mb").accountId); assertNull(pick(jazz, listOf(cash, mb), "3333", usual = "cash").accountId)
        assertNull(pick(jazz, listOf(jc.copy(archived = true), mb)).accountId)
    }
    @Test fun twoAccountsAtOneBankAreAskedAboutUnlessSomethingTellsThemApart() {
        val two = listOf(mb.copy(masked = "2222"), mb.copy(id = "mb2", name = "Meezan Bank 2"))
        assertEquals(AccountQuestion.WHICH, pick(meezan, two).question); assertEquals("mb", pick(meezan, two, "2222").accountId); assertEquals("mb", pick(meezan, two, "222").accountId)
        assertEquals("mb2", pick(meezan, two, "4444", usual = "mb2").accountId); assertNull(pick(meezan, two, "4444").accountId)
        assertNull(pick(meezan, two.take(1), "4444").accountId) // The only one there has another number.
    }
    @Test fun aRuleForAShopCannotMoveABanksAlert() {
        val all = listOf(cash, mb, jc)
        assertEquals("jc", pick(jazz, all, rule = RuledAccount("mb", false)).accountId); assertEquals("jc", pick(jazz, all, rule = RuledAccount("mb", true)).accountId)
        val salary = mb.copy(id = "s", name = "My salary")
        assertNull(pick(meezan, listOf(cash, salary), rule = RuledAccount("s", false)).accountId); assertEquals("s", pick(meezan, listOf(cash, salary), rule = RuledAccount("s", true)).accountId)
    }
    @Test fun aRenamedAccountIsAskedAboutAndThenRemembered() { val salary = mb.copy(name = "My salary"); assertEquals(AccountQuestion.NONE, pick(meezan, listOf(cash, salary)).question); assertEquals("mb", pick(meezan, listOf(cash, salary), "2222", usual = "mb").accountId) }
    @Test fun anUnknownOriginIsNeverAssumed() { assertEquals(AccountQuestion.WHICH, pick(null, listOf(mb)).question); assertEquals("mb", pick(null, listOf(mb, jc), "9", usual = "mb").accountId); assertEquals("mb", pick(null, listOf(mb.copy(masked = "2222"), jc), "2222").accountId) }
    @Test fun moneyDoesNotArriveOnACreditCard() { val card = Place("c", "HBL Credit Card", AccountKind.CREDIT_CARD); val hbl = BankSenders.byId("hbl")!!; assertNull(pick(hbl, listOf(card)).accountId); assertEquals("c", pick(hbl, listOf(card), credit = false).accountId) }
    @Test fun appsAreKnownByTheirExactPackageOnly() {
        assertEquals("Meezan Bank", BankSenders.ofPackage("invo8.meezan.mb")?.name); assertEquals("SadaPay", BankSenders.ofPackage("com.sadapay.app")?.name)
        listOf("invo8.meezan.mb.fake", "com.jazzcash", "com.techlogix.mobilinkcustomer2", "").forEach { assertNull(it, BankSenders.ofPackage(it)) }
        assertEquals(BankSenders.all.size, BankSenders.all.map { it.id }.toSet().size)
    }
}
