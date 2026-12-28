package com.example.hisaabkitaab

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.EntryCommand
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** The scale, the bar that grows, and the number pad. */
@OptIn(ExperimentalTestApi::class)
class HomeTest : ScreenTest() {
    private fun quick(type: String, vararg keys: String) { icon("Add"); tap(type); keys.forEach { k -> if (k == "000") repeat(3) { tap("0") } else tap(k) } }
    private fun scale() = ui.onNode(SemanticsMatcher("scale") { n -> n.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Image }).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
    /** Opened directly, because the row may sit behind the bar. Its buttons must then be where a finger can reach them. */
    private fun row(t: String) { ui.onNode(hasText(t) and hasClickAction()).press(); ui.waitForIdle() }
    private fun rows() = runBlocking { services.db.ledger().activity("", 50).first() }

    /** The headline, today's money in the accounts. The two test accounts start with 100,000. */
    private fun combined(minor: String) = wait(minor)

    @Test fun typingSavingAndUndoing() {
        combined("100,000"); quick("Receive", "9", "000"); wait("Balance after saving"); combined("109,000"); tap("Add money received"); gone("Balance after saving"); combined("109,000"); assertTrue(scale().contains("Received Rs. 9,000"))
        messageGone()
        quick("Expense", "4", "2", "000"); combined("67,000"); assertEquals(0, rows().count { it.amountMinor == 4_200_000L }) // Nothing is recorded by typing.
        shell("input keyevent 4"); combined("109,000"); assertTrue(scale().contains("personal spending Rs. 0")) // Cancelled: exactly as it was
        quick("Expense", "4", "2", "000"); ui.onNode(hasText("Groceries") and hasClickAction()).performScrollTo().performClick()
        tap("Add expense"); wait("Groceries added, Rs. 42,000"); combined("67,000"); assertTrue(scale().contains("personal spending Rs. 42,000")); assertEquals("Groceries", rows().first().categoryName)
        tap("Undo"); combined("109,000"); assertEquals(0, rows().count { it.amountMinor == 4_200_000L }); assertTrue(scale().contains("personal spending Rs. 0"))
    }
    @Test fun homeSaysNothingAboutPlansOrBeingAhead() {
        quick("Receive", "9", "000"); tap("Add money received"); combined("109,000"); listOf("ahead", "overspent", "Available to spend", "Per day", "See calculation", "until ").forEach { t -> assertTrue(t, shown().none { it.contains(t, true) }); assertFalse(scale().contains(t, true)) }
    }
    @Test fun anEmptyAmountIsRefusedAndBackDropsIt() {
        quick("Expense"); tap("Add expense"); wait("Enter an amount")
        listOf("5", ".", "2", "5", "9").forEach { tap(it) }; combined("99,994.75") // A third decimal is not taken.
        icon("Delete last digit"); combined("99,994.80"); shell("input keyevent 4"); combined("100,000"); assertEquals(0, rows().count { it.type.name == "EXPENSE" })
    }
    @Test fun moreDetailsKeepsWhatWasTyped() {
        quick("Expense", "7", "7"); tap("More"); tap("More details"); wait("Save and add another"); wait("77"); type("Description", "Tea"); saved(); combined("99,923"); assertEquals("Tea", rows().first().title)
    }
    @Test fun theAccountsAddUpToTheTotalAndLaterMoneyIsLeftOut() {
        runBlocking { val bank = services.ledger.account(services.db.ledger().balances().first().single { it.name == "Bank" }.id)!!
            services.ledger.post(EntryCommand.Expense(bank, 1_000_000, "food"), EntryDetails(LocalDate.now().plusDays(3), "Planned"), "later"); services.ledger.post(EntryCommand.Income(bank, 500_000, "income.salary"), EntryDetails(LocalDate.now(), "Pay"), "now") }
        combined("105,000"); icon("Account breakdown"); wait("Not in this total"); wait("Dated after today"); wait("−Rs. 10,000"); assertTrue(scale().contains("personal spending Rs. 0")); wait("not a live bank feed")
    }
    @Test fun aSideListsWhatIsOnItAndEditsKeepTheRest() {
        runBlocking {
            val bank = services.db.ledger().balances().first().single { it.name == "Bank" }; val from = services.ledger.account(bank.id)!!
            services.ledger.post(EntryCommand.Expense(from, 30_000, "food.groceries"), EntryDetails(LocalDate.now(), "Bread", "from the corner"), "k1") as CommandResult.Success
            services.ledger.post(EntryCommand.Expense(from, 90_000, "food.groceries"), EntryDetails(LocalDate.now(), "Rice", ""), "k2") as CommandResult.Success
            services.ledger.post(EntryCommand.Income(from, 500_000, "income.salary"), EntryDetails(LocalDate.now(), "Pay", ""), "k3") as CommandResult.Success
        }
        combined("103,800"); tap("Spending"); wait("Shop or person"); gone("Pay")
        // Every way of grouping adds up to the same pan.
        wait("2 entries, 100%"); tap("Account"); wait("Bank"); wait("2 entries, 100%"); tap("Shop or person"); wait("Rice"); wait("75%"); tap("Category")
        row("Groceries"); row("Bread"); icon("Edit amount"); wait("Edit Bread"); repeat(3) { icon("Delete last digit") }; listOf("8", "0", "0").forEach { tap(it) }; combined("103,300"); tap("Save"); gone("Edit Bread"); combined("103,300")
        val bread = rows().single { it.title == "Bread" }; assertEquals(80_000L, bread.amountMinor); assertEquals("from the corner", bread.notes); assertEquals("Groceries", bread.categoryName)
        reveal("Bread"); row("Bread"); tap("Reverse"); wait("Reverse this transaction?"); ui.onAllNodes(hasText("Reverse") and hasClickAction() and hasAnyAncestor(isDialog())).onLast().press(); gone("Bread"); assertEquals(1, rows().count { it.type.name == "EXPENSE" })
        ui.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToIndex(0); tap("Spending"); row("Groceries"); row("Groceries"); tap("Account"); row("Bank")
    }
    @Test fun nothingWaitingLeavesNoGapAndTheKeysStayPut() {
        val dp = app.resources.displayMetrics.density; fun top(t: String) = ui.onNode(hasText(t)).fetchSemanticsNode().positionInRoot.y / dp
        ui.onNodeWithText("Recent activity").assertExists(); val sheet = ui.onNode(SemanticsMatcher("scale") { n -> n.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Image }).fetchSemanticsNode().boundsInRoot.bottom / dp + 14 // The counter in front of the sheet.
        assertTrue("${top("Recent activity") - sheet} dp", top("Recent activity") - sheet < 34)
        // A warning makes the card grow upwards only.
        quick("Expense"); val key = ui.onNode(hasText("5") and hasClickAction()).fetchSemanticsNode().positionInRoot.y; tap("Add expense"); wait("Enter an amount"); assertEquals(key, ui.onNode(hasText("5") and hasClickAction()).fetchSemanticsNode().positionInRoot.y, 1f)
    }
    @Test fun nothingHasToBeChosenBeforeSaving() {
        quick("Expense", "7", "5"); tap("Add expense"); wait("Other added"); quick("Receive", "9"); tap("Add money received"); wait("Received Rs. 9")
        val all = rows().filter { it.type.name != "OPENING" }; assertEquals(2, all.size); assertTrue(all.all { it.categoryName == "Other" && it.clock() != null })
        // A category used a moment ago does not take over from Other the next time.
        quick("Expense", "8"); ui.onNode(hasText("Groceries") and hasClickAction()).performScrollTo().performClick(); tap("Add expense"); wait("Groceries added"); quick("Expense", "6"); tap("Add expense"); wait("Other added, Rs. 6")
    }
    @Test fun aPaymentShowsItsTimeAndCanBeFiledAgain() {
        val yesterday = LocalDate.now().minusDays(1)
        runBlocking { val from = services.ledger.account(services.db.ledger().balances().first().single { it.name == "Bank" }.id)!!
            services.ledger.post(EntryCommand.Expense(from, 30_000, "food.groceries"), EntryDetails(LocalDate.now(), "Bread", "corner"), "n1"); services.ledger.post(EntryCommand.Expense(from, 10_000, "food.groceries"), EntryDetails(yesterday, "Rice"), "n2") }
        val now = rows(); assertNotNull(now.single { it.title == "Bread" }.clock()); assertNull(now.single { it.title == "Rice" }.clock()) // Typed in today for yesterday: nobody knows when.
        reveal("Bread"); assertTrue(shown().none { it.contains("Groceries") }); row("Bread"); wait("Paid today at"); wait("corner"); ui.onNode(hasText("From") and hasText("Bank")).assertExists()
        ui.onNode(hasText("Category") and hasText("Groceries")).assertExists(); file("Shopping"); wait("Updated")
        val bread = rows().single { it.title == "Bread" }; assertEquals("Shopping", bread.categoryName); assertEquals("corner", bread.notes); assertEquals(30_000L, bread.amountMinor); assertNotNull(bread.clock()); assertEquals(9_960_000, balance("Bank"))
    }
    @Test fun hiddenAmountsStayHidden() {
        quick("Receive", "9", "000"); tap("Add money received"); combined("109,000"); messageGone(); icon("Hide amounts"); gone("109,000")
        assertEquals("Scale. Amounts are hidden.", scale()); assertTrue(shown().none { it.contains("9,000") })
        quick("Expense", "5", "0", "0"); assertEquals("Scale. Amounts are hidden.", scale()); tap("Add expense"); wait("added, Rs. ••••"); assertTrue(shown().none { it.contains("500") })
        icon("Show amounts"); combined("108,500")
    }
    private fun shell(c: String) { androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(c).close(); ui.waitForIdle() }
}
