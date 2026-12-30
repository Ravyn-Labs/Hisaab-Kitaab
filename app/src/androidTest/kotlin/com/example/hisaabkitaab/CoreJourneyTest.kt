package com.example.hisaabkitaab

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.hisaabkitaab.app.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** M1 exit journey through the real UI and encrypted database. Requires cleared app data. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class CoreJourneyTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    /** Pressed directly: with the keyboard open the form moves, and a tap by position can miss. */
    private fun SemanticsNodeInteraction.press() { performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) }
    private fun waitText(t: String) = ui.waitUntilAtLeastOneExists(hasText(t, substring = true), 15_000)
    private fun tap(t: String) { waitText(t); ui.onAllNodes(hasText(t) and hasClickAction()).onLast().press() }
    private fun field(label: String) = ui.onNode(hasText(label) and hasSetTextAction())
    private fun pick(label: String, option: String) {
        ui.onNode(hasText(label) and hasClickAction()).performScrollTo().press()
        ui.waitUntilAtLeastOneExists(hasText(option) and hasAnyAncestor(isPopup()), 5_000)
        ui.onNode(hasText(option) and hasClickAction() and hasAnyAncestor(isPopup())).performScrollTo().press()
        ui.waitUntilDoesNotExist(isPopup(), 5_000)
    }
    private fun account(kind: String, name: String, balance: String) {
        pick("Type", kind); field("Name").performTextReplacement(name)
        ui.onNode(hasSetTextAction() and (hasText("Current balance") or hasText("Current amount owed"))).performTextInput(balance)
        ui.onAllNodes(hasText("Add account") and hasClickAction()).onLast().performScrollTo().press()
    }
    private fun entry(type: String, amount: String, from: String, second: Pair<String, String>, fromLabel: String) {
        ui.onNode(hasContentDescription("Add") and hasClickAction()).press(); ui.waitForIdle(); tap("Transfer"); waitText("Save and add another")
        ui.onNode(hasText(type) and isSelectable() and !hasAnyAncestor(isPopup())).press()
        field("Amount").performTextInput(amount); pick(fromLabel, from); pick(second.first, second.second)
        ui.onNodeWithText("Save").press()
        ui.waitUntilDoesNotExist(hasText("Save and add another"), 10_000)
    }

    @Test fun accountsSpendingTransferAndCardRepayment() {
        tap("Start fresh"); waitText("Where do you keep money?"); tap("Other"); waitText("Name"); field("Name").performTextReplacement("Test Bank"); ui.onNode(hasSetTextAction() and hasContentDescription("Current balance", substring = true)).performTextInput("20000"); ui.onNode(hasSetTextAction() and hasContentDescription("Current balance", substring = true)).performImeAction(); waitText("Rs. 20,000"); tap("Continue"); waitText("Automatically detect bank transactions?"); tap("Set it up"); waitText("Which banks?"); tap("Back"); tap("Not now"); tap("Remind me later"); waitText("Combined balance")
        tap("Wallets"); tap("Add account"); account("Credit card", "Test Card", ""); waitText("Test Card")
        tap("Add account"); waitText("Current balance"); field("Name").performTextReplacement("Pocket")
        ui.onAllNodes(hasText("Add account") and hasClickAction()).onLast().performScrollTo().press(); waitText("Pocket")
        entry("Expense", "1200", "Test Bank", "Category" to "Groceries", "Paid from")
        entry("Transfer", "5000", "Test Bank", "To" to "Pocket", "From")
        entry("Expense", "3000", "Test Card", "Category" to "Shopping", "Paid from")
        entry("Transfer", "3000", "Test Bank", "To" to "Test Card", "From")
        tap("Wallets"); waitText("Rs. 10,800"); waitText("Rs. 5,000")
        tap("Home"); waitText("Rs. 15,800"); waitText("Rs. 4,200")
    }
}
