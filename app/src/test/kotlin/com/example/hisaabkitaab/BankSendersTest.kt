package com.example.hisaabkitaab

import com.example.hisaabkitaab.domain.capture.*
import org.junit.Assert.*
import org.junit.Test

class BankSendersTest {
    /** A bank's icon can only be shown when the manifest names its app, and it should name nothing else. */
    @Test fun theManifestNamesExactlyTheBankApps() { val named = Regex("<package android:name=\"([^\"]+)\"").findAll(java.io.File("src/main/AndroidManifest.xml").readText()).map { it.groupValues[1] }.toList()
        org.junit.Assert.assertEquals(BankSenders.all.flatMap { it.packages }.sorted(), named.sorted()) }
    @Test fun everyNumberBelongsToOneBank() {
        val seen = BankSenders.all.flatMap { it.senders }.map(SmsSender::normalize)
        assertEquals(seen.size, seen.toSet().size); assertTrue(seen.all { it.isNotEmpty() && it.length <= SmsSender.MAX })
        BankSenders.all.forEach { b -> assertEquals(b, BankSenders.of(b.name)); b.senders.forEach { assertEquals(b, BankSenders.ofSender(it)) } }
    }
    @Test fun accountNamesFindTheirBank() = mapOf("Meezan Bank 2" to "Meezan Bank", "my hbl salary" to "HBL", "HBL Konnect" to "HBL Konnect", "Konnect by HBL" to "HBL Konnect", "Habib Metro" to "HabibMetro", "Bank Al-Habib" to "Bank AL Habib", "Habib Bank" to "HBL",
        "MCB" to "MCB Bank", "BOP" to "Bank of Punjab", "Jazz Cash" to "JazzCash", "Alfalah card" to "Bank Alfalah", "MCB Islamic" to "MCB Islamic Bank", "HBL Microfinance Bank" to "HBL Microfinance Bank", "Bank Islami" to "BankIslami", "UBank" to "U Bank", "JS Bank" to "JS Bank", "DOST by Mobilink" to "Mobilink Bank").forEach { (account, bank) -> assertEquals(account, bank, BankSenders.of(account)?.name) }
    /** A wrong match would read somebody else's messages, or miss the right ones without saying so. */
    @Test fun similarNamesAreNotGuessed() = listOf("HBL Asset", "MCB Funds", "NBP Funds", "Cash", "Bank", "", "Habib", "Dubble", "Shopping", "Samba dance class").forEach { assertNull(it, BankSenders.of(it)) }
    @Test fun aNumberNoBankConfirmedIsNeverOnByItself() {
        assertTrue(BankSenders.all.filter { it.proof == Proof.LISTED }.none { it.byDefault })
        assertEquals(listOf("Meezan Bank", "JazzCash"), BankSenders.among(listOf("Cash", "Meezan Bank", "Meezan Bank 2", "JazzCash")).map { it.name })
    }
    @Test fun everyAppBelongsToOneBankAndEveryBankHasAMark() { val apps = BankSenders.all.flatMap { it.packages }; assertEquals(apps.size, apps.toSet().size); assertTrue(apps.size >= 35)
        BankSenders.all.forEach { b -> assertTrue(b.name, b.mark.length in 1..3); b.packages.forEach { assertEquals(b, BankSenders.ofPackage(it)) } } }
}
