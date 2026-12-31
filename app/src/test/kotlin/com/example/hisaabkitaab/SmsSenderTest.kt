package com.example.hisaabkitaab

import com.example.hisaabkitaab.domain.capture.*
import org.junit.Assert.*
import org.junit.Test

class SmsSenderTest {
    private val approved = setOf("8001", "Example Bank")

    @Test fun ignoresCaseSpacingAndInvisibleMarks() = listOf("8001", " 80 01 ", "\u20688001\u2069", "example bank", "EXAMPLE-BANK").forEach { assertTrue(it, SmsSender.matches(it, approved)) }
    @Test fun onlyWholeNamesMatch() = listOf("800", "18001", "8001 (2 messages)", "+928001", "Example", "Example Bank Alerts", "Ali", "", " - ").forEach { assertFalse(it, SmsSender.matches(it, approved)) }
    @Test fun nothingMatchesAnEmptyList() { assertFalse(SmsSender.matches("8001", emptySet())); assertFalse(SmsSender.matches("", setOf("", "-"))) }
    @Test fun shortCodeBesideAnAmountWouldBeMisread() {
        // Why the listener passes an SMS body without its sender.
        val alone = (AlertParser.parse("PKR 850 spent at Example Cafe") as ParseResult.Candidate).observation
        val prefixed = (AlertParser.parse("8001. PKR 850 spent at Example Cafe") as ParseResult.Candidate).observation
        assertEquals(85_000L, alone.amountMinor); assertNotEquals(85_000L, prefixed.amountMinor)
    }
    @Test fun onlyTheNewestOfSeveralUnreadMessagesIsRead() {
        val new = "PKR 60,000 credited to your account"
        assertEquals(new, SmsSender.newest(new, "PKR 850 spent at Example Cafe\nYour OTP is 445566\n$new"))
        assertEquals(new, SmsSender.newest(new, new)); assertEquals(new, SmsSender.newest(new, null)); assertEquals(new, SmsSender.newest(null, new)); assertEquals(new, SmsSender.newest(" ", new)); assertNull(SmsSender.newest(null, null))
        assertEquals("a shortened preview gives way to the full message", "$new. Ref 12345", SmsSender.newest("PKR 60,000 credited…", "$new. Ref 12345"))
        assertEquals("one message of several lines stays whole", "Spent\n$new", SmsSender.newest("Spent\n$new", "Spent\n$new"))
    }
    @Test fun messagingStyleCanIdentifyAContactByItsExactShortCode() {
        val askari = setOf("8870")
        fun accepted(name: String, uri: String?): Boolean {
            val sender = SmsSender.identity(name, uri) ?: return false
            return SmsSender.matches(SmsSender.withoutCount(sender, askari), askari)
        }
        assertTrue(accepted("Askari Bank", "tel:8870"))
        assertTrue(accepted("\u20688870 (2)\u2069", null))
        assertFalse(accepted("8870", "tel:18870"))
        assertFalse(accepted("Askari Bank", null))
        assertFalse(accepted("Other", "content://contacts/8870"))
    }

    @Test fun aCountBehindAnApprovedSenderIsLeftOut() {
        val mine = setOf("8079", "BOP Info")
        listOf("8079 (2)" to "8079", "8079(12)" to "8079", "BOP Info (3)" to "BOP Info").forEach { (shown, name) -> assertEquals(name, SmsSender.withoutCount(shown, mine).toString()) }
        listOf("18079 (2)", "2 new messages", "8079 (2 messages)", "8079 (0)", "8079 (123)", "(2)", "Ali (2)", "8558 (2)").forEach { assertEquals(it, SmsSender.withoutCount(it, mine).toString()); assertFalse(SmsSender.matches(SmsSender.withoutCount(it, mine), mine)) }
    }
}
