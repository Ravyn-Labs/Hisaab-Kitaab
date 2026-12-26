package com.example.hisaabkitaab

import androidx.compose.ui.test.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.capture.*
import com.example.hisaabkitaab.domain.ledger.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** From a bank's message to the right entry in the right account. Every message is invented. */
@OptIn(ExperimentalTestApi::class)
class AlertFlowTest : ScreenTest() {
    private val today = LocalDate.now().format(DateTimeFormatter.ofPattern("dd-MMM-yyyy", java.util.Locale.ENGLISH))
    private fun accounts() = runBlocking { services.ledger.createAccount("Meezan Bank", AccountKind.BANK, 5_000_000, LocalDate.now()); services.ledger.createAccount("JazzCash", AccountKind.DIGITAL_WALLET, 100_000, LocalDate.now()) }
    private fun arrives(text: String, bank: String? = null) = runBlocking { services.capture.ingest("test", text, text, System.currentTimeMillis(), Banks.byId(bank)) }
    private fun inbox() { ui.onNode(hasContentDescription("Review inbox") and hasClickAction()).performClick(); ui.waitForIdle() }
    private fun review() { wait("to review"); ui.onAllNodes(hasText("Review") and hasClickAction()).onFirst().performScrollTo().performClick(); wait("Title (optional)") }
    private fun entries() = runBlocking { services.db.ledger().activity("", 50).first() }.filter { it.type != EntryType.OPENING }

    @Test fun aShopPaymentIsFilledInAndTheAccountIsLearned() {
        accounts(); arrives("PKR 2,350.00 charged at IMTIAZ SUPER MARKET for card used, from A/C xxx4821 on $today at 08:42 TID:900111", "meezan"); inbox()
        wait("Imtiaz Super Market"); wait("Meezan Bank (4821)"); wait("Card or shop payment, POS"); wait("Groceries suggested"); review(); wait("Groceries"); wait("Meezan Bank"); saved()
        assertEquals(5_000_000L - 235_000, balance("Meezan Bank")); entries().single().run { assertEquals("Imtiaz Super Market", title); assertEquals("Groceries", categoryName) }
        // The next one is recognised by its account number, whatever the account is called now.
        runBlocking { val id = services.db.ledger().balances().first().single { it.name == "Meezan Bank" }.id; assertEquals(id, services.db.rules().all().single { it.accountHint == "4821" }.accountId) }
    }
    @Test fun cashFromAMachineIsNotSpending() {
        accounts(); arrives("PKR 10,000.00 cash withdrawn from HBL ATM GULSHAN from A/C xxx4821 on $today at 09:01 Fee: Rs.35", "meezan"); inbox(); wait("Cash withdrawal"); review(); saved()
        assertEquals(5_000_000L - 1_003_500, balance("Meezan Bank")); assertEquals(1_000_000L, balance("Cash")); assertEquals(EntryType.TRANSFER, entries().single().type)
    }
    @Test fun movingMoneyBetweenOwnAccountsIsRecordedOnce() {
        accounts(); arrives("PKR 5,000.00 sent to OMAR FAROOQ JAZZ-xxxCASH from your A/C xxx4821 on $today at 09:16 TID:310055", "meezan"); arrives("Rs 5000.00 received from OMAR FAROOQ, in your JazzCash account on $today at 09:17. TID: 700800900", "jazzcash")
        inbox(); wait("2 to review"); wait("between your own accounts"); wait("Record both as one transfer")
        // Both cards offer it. Pressed directly, because the lower one can be behind the menu at the bottom.
        ui.onAllNodes(hasText("Record both as one transfer") and hasClickAction()).onLast().press(); wait("Title (optional)"); saved(); wait("All clear")
        assertEquals(5_000_000L - 500_000, balance("Meezan Bank")); assertEquals(600_000L, balance("JazzCash")); assertEquals(1, entries().size)
    }
    @Test fun scamsAndCodesNeverReachTheInbox() {
        accounts(); listOf("Rs 5000 credited to your account by mistake. Please send it back to 03001234567", "482913 is your OTP for PKR 2,500 at DARAZ", "Your bill of Rs 4,499 is due on 10-Jan-2027").forEach { assertTrue(it, arrives(it) is CaptureResult.Ignored) }
        inbox(); wait("All clear"); tap("Paste a bank alert"); ui.waitUntilAtLeastOneExists(hasSetTextAction(), 5_000); ui.onNode(hasSetTextAction()).performTextReplacement("Mubarak ho! Aap ne Rs 50,000 jeeta hai. Call 03001234567"); tap("Read"); wait("looks like a scam"); assertTrue(entries().isEmpty())
    }
    @Test fun sendersAreTrustedByDefaultAndCanBeTurnedOff() {
        app.capture.clear(); app.capture.setEnabled(true)
        try { val c = app.capture
            assertTrue(c.allowsSender("8079")); assertTrue(c.allowsSender("HBL")); assertFalse(c.allowsSender("03001234567")); assertFalse(c.allowsSender("Ali")); assertFalse(c.allowsSender("HBL", "tel:+923001234567"))
            c.setBank("meezan", false); assertFalse(c.allowsSender("8079")); assertTrue(c.allowsSender("4250")); c.setDirectory(false); assertFalse(c.allowsSender("4250"))
            assertFalse(c.addSender("0300 1234567")); c.noteUnread("8424"); c.noteUnread("Ali"); c.noteUnread("03001234567"); assertEquals(setOf("8424"), c.unread.value); assertTrue(c.addSender("8424")); assertTrue(c.unread.value.isEmpty()); assertTrue(c.allowsSender("8424"))
        } finally { app.capture.clear() }
    }
}
