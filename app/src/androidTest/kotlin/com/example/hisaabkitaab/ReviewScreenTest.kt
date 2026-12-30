package com.example.hisaabkitaab

import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Review as the user sees it: which bank, how much, who, and where it will go. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ReviewScreenTest : ScreenTest() {
    private val mz = "invo8.meezan.mb"; private val jz = "com.techlogix.mobilinkcustomer"
    private fun add(n: String, k: AccountKind) = runBlocking { services.ledger.createAccount(n, k, 0, LocalDate.now()) }
    private fun tell(app: String, key: String, text: String) = runBlocking { services.capture.ingest(app, key, text, System.currentTimeMillis(), Channel.NOTIFICATION) }
    private fun meezan() = tell(mz, "m", "PKR 100.00 received from AMINA NOOR (MBL AC xxx1111) to your A/C xxx2222")
    private fun jazz() = tell(jz, "j", "Rs 100 received from AMINA NOOR AC ********1111 in your JazzCash Mobile Account:00000003333 via Raast. TID: TEST9001")
    private fun drafts() = runBlocking { services.db.capture().pending().first() }
    private fun review(bank: String) = ui.onAllNodes(hasText("Review") and hasClickAction()).let { val at = if (drafts().first().source == (if (bank == "JazzCash") jz else mz)) 0 else 1; it[at].performScrollTo().press() }

    @Test fun reviewShowsOnlyPaymentsAndASplitIsBehindNotANormalPayment() {
        icon("Review inbox")
        wait("Nothing to review")
        add("Meezan Bank", AccountKind.BANK)
        tell(mz, "split", "Your account ending 1234 was debited PKR 600.00 at TEST CAFE. Ref HKTEST1234")
        wait("At TEST CAFE")
        assertTrue(shown().none { it == "Split bill" || it == "Notification capture" })
        tap("Review"); tap("Not a normal payment?"); tap("Split bill")
        wait("Total bill")
        tap("Save and add people later")
        wait("Split breakdown")
        assertEquals(0, drafts().size)
        assertEquals(-60_000L, balance("Meezan Bank"))
        tap("Add people")
        type("Person's name", "Sami")
        tap("Add")
        saved()
        wait("Split breakdown")
        wait("Sami")
        assertEquals(-60_000L, balance("Meezan Bank"))
        assertEquals(30_000L, runBlocking { services.db.people().people().first().single { it.name == "Sami" }.owesMe })
    }

    @Test fun B01_twoCardsTwoBanksTwoAccounts() { add("Meezan Bank", AccountKind.BANK); add("JazzCash", AccountKind.DIGITAL_WALLET); meezan(); Thread.sleep(5); jazz(); icon("Review inbox")
        wait("Received into JazzCash ••3333"); wait("Received into Meezan Bank ••2222"); assertEquals(2, ui.onAllNodesWithText("From Amina Noor").fetchSemanticsNodes().size)
        assertTrue(shown().none { it.contains("same payment", true) || it == "Other" || it.contains("duplicate", true) || it.contains("1111") })
        for (bank in listOf("JazzCash", "Meezan Bank")) { review(bank); wait("Received today at"); ui.onNode(hasText("Into") and hasText(bank)).assertExists(); ui.onNode(hasText("Category") and hasText("Other")).assertExists(); saved(); assertEquals(10_000L, balance(bank)) }
        assertEquals(10_000_000L, balance("Bank")); assertEquals(0, drafts().size) }
    @Test fun B10_whatIPickStaysAndIgnoreCanBeTakenBack() { add("Meezan Bank", AccountKind.BANK); add("JazzCash", AccountKind.DIGITAL_WALLET); meezan(); jazz(); icon("Review inbox"); wait("Received into JazzCash")
        review("Meezan Bank"); wait("Received today at"); pick("Into", "Cash"); ui.onNode(hasText("Into") and hasText("Cash")).assertExists(); save(); runCatching { save() }; ui.waitUntilDoesNotExist(hasText("Save") and hasClickAction(), 10_000)
        assertEquals(10_000L, balance("Cash")); assertEquals(0L, balance("Meezan Bank")); assertEquals(0L, balance("JazzCash")); messageGone()
        tap("Ignore"); wait("Alert ignored"); assertEquals(0, drafts().size); tap("Undo"); wait("Received Rs. 100"); assertEquals(1, drafts().size) }
    @Test fun aBankWithoutAnAccountIsAskedAbout() { jazz(); icon("Review inbox"); wait("You have no JazzCash account here yet."); ui.onNodeWithText("Record it").assertDoesNotExist(); tap("Review"); wait("You have no JazzCash account"); save(); wait("Choose"); assertEquals(1, drafts().size); assertEquals(10_000_000L, balance("Bank"))
        androidx.test.espresso.Espresso.pressBack(); tap("Add JazzCash account"); ui.waitUntilAtLeastOneExists(hasText("JazzCash") and hasSetTextAction(), 10_000); tap("Add account"); wait("Received into JazzCash"); assertEquals(0L, balance("JazzCash")) }
    @Test fun anUnusualPaymentIsOneTapFurther() { add("JazzCash", AccountKind.DIGITAL_WALLET); jazz(); icon("Review inbox"); review("JazzCash"); wait("Not a normal payment?"); assertTrue(shown().none { it == "Paid back to me" })
        tap("Not a normal payment?"); wait("Between my own accounts"); wait("Refund"); wait("Borrowed"); ui.onNode(hasText("Between my own accounts") and hasClickAction()).performScrollTo().press(); wait("Fee (optional)"); ui.onNode(hasText("To") and hasText("JazzCash")).assertExists(); pick("From", "Bank"); saved()
        assertEquals(10_000L, balance("JazzCash")); assertEquals(9_990_000L, balance("Bank")); assertEquals(0, drafts().size) }
    @Test fun aCategoryPickedHereCanBeRemembered() { add("JazzCash", AccountKind.DIGITAL_WALLET); jazz(); icon("Review inbox"); review("JazzCash"); wait("Received today at"); assertTrue(shown().none { it.contains("Always") }); file("Freelance"); val box = hasText("Freelance", substring = true) and hasText("Amina Noor", substring = true); ui.onNode(box).performScrollTo().press(); saved()
        assertEquals("Freelance", runBlocking { services.db.ledger().activity("", 5).first() }.first { it.title == "Amina Noor" }.categoryName); assertEquals("income.freelance", runBlocking { services.db.rules().rules().first() }.single().categoryId) }
    @Test fun D02_anEntryIsCalledWhatItIs() { val bank = runBlocking { services.ledger.account(services.db.ledger().balances().first().single { it.name == "Bank" }.id)!! }
        fun post(minor: Long, cat: String, title: String, key: String) = runBlocking { services.ledger.post(EntryCommand.Income(bank, minor, cat), EntryDetails(LocalDate.now(), title), key) }
        post(11_100, "income.other", "", "a"); post(22_200, "income.other", "Amina Noor", "b"); post(33_300, "income.salary", "", "c"); tab("Activity"); wait("Money received"); wait("Amina Noor"); wait("Salary"); assertTrue(shown().none { it == "Other" || it == "Income" }) }
    @Test fun D01_everyWayToAddOpensAndGoesBack() {
        for ((label, inside) in listOf("Expense" to "from Bank", "Receive" to "into Bank", "Transfer" to "Fee (optional)", "Split bill" to "Total bill", "Refund" to "no expense to refund")) { icon("Add"); wait("Move money between accounts"); tap(label); ui.waitUntilAtLeastOneExists(hasText(inside, substring = true) or hasContentDescription(inside), 15_000); androidx.test.espresso.Espresso.closeSoftKeyboard(); ui.waitForIdle()
            if (label == "Expense" || label == "Receive") icon("Back") else androidx.test.espresso.Espresso.pressBack(); ui.waitUntilDoesNotExist(hasText(inside, substring = true) or hasContentDescription(inside), 15_000) }
        icon("Add"); tap("Lend or borrow"); wait("Someone owes me"); icon("Back"); wait("Track money you lend"); tap("Lend or borrow"); wait("I borrowed money"); gone("Paid back to me"); gone("I paid back"); tap("I lent money"); wait("Person's name"); assertEquals(0, runBlocking { services.db.ledger().activity("", 9).first() }.count { it.type != EntryType.OPENING }) }
}
