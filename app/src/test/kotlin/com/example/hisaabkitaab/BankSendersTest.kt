package com.example.hisaabkitaab

import com.example.hisaabkitaab.domain.capture.*
import org.junit.Assert.*
import org.junit.Test

class BankSendersTest {
    @Test fun everyNumberBelongsToOneBank() {
        val seen = BankSenders.all.flatMap { it.senders }.map(SmsSender::normalize)
        assertEquals(seen.size, seen.toSet().size); assertTrue(seen.all { it.isNotEmpty() && it.length <= SmsSender.MAX })
        BankSenders.all.forEach { b -> assertEquals(b, BankSenders.of(b.name)); b.senders.forEach { assertEquals(b, BankSenders.ofSender(it)) } }
    }
    @Test fun accountNamesFindTheirBank() = mapOf("Meezan Bank 2" to "Meezan Bank", "my hbl salary" to "HBL", "HBL Konnect" to "HBL Konnect", "Konnect by HBL" to "HBL Konnect", "Habib Metro" to "HabibMetro", "Bank Al-Habib" to "Bank AL Habib", "Habib Bank" to "HBL",
        "MCB" to "MCB Bank", "BOP" to "Bank of Punjab", "Jazz Cash" to "JazzCash", "Alfalah card" to "Bank Alfalah").forEach { (account, bank) -> assertEquals(account, bank, BankSenders.of(account)?.name) }
    /** A wrong match would read somebody else's messages, or miss the right ones without saying so. */
    @Test fun similarNamesAreNotGuessed() = listOf("MCB Islamic", "HBL Microfinance Bank", "Cash", "Bank", "", "Habib", "Dubble", "Shopping", "BankIslami").forEach { assertNull(it, BankSenders.of(it)) }
    @Test fun aNumberNoBankConfirmedIsNeverOnByItself() {
        assertTrue(BankSenders.all.filter { it.proof == Proof.LISTED }.none { it.byDefault })
        assertEquals(listOf("Meezan Bank", "JazzCash"), BankSenders.among(listOf("Cash", "Meezan Bank", "Meezan Bank 2", "JazzCash")).map { it.name })
    }
}
