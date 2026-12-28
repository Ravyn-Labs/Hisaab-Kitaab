package com.example.hisaabkitaab

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.hisaabkitaab.data.local.Channel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** After a fling to either end, everything on screen must come to rest and stay there. Watched for two seconds each time. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ScrollEndTest : ScreenTest() {
    private fun alerts(n: Int) = runBlocking { repeat(n) { i -> services.capture.ingest("invo8.meezan.mb", "k$i", "PKR ${200 + i}.00 received from A PERSON WITH QUITE A LONG NAME $i to your A/C xxx2222", System.currentTimeMillis() - i * 3_600_000L, Channel.NOTIFICATION) } }

    /** Where every piece of text is, by what it says. */
    private fun places() = ui.onAllNodes(SemanticsMatcher("text") { it.config.getOrNull(SemanticsProperties.Text) != null }, useUnmergedTree = true).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString() to it.positionInRoot }

    /** Position changes seen between samples after the fling has had time to end. */
    private fun unrest(node: SemanticsNodeInteraction, up: Boolean): Int {
        node.performTouchInput { if (up) swipe(Offset(centerX, height * .85f), Offset(centerX, height * .1f), 90) else swipe(Offset(centerX, height * .15f), Offset(centerX, height * .9f), 90) }
        ui.mainClock.advanceTimeBy(3_000); ui.waitForIdle()
        var before = places(); var moved = 0
        repeat(20) { Thread.sleep(100); ui.waitForIdle(); val now = places(); if (now != before) moved++; before = now }
        return moved
    }

    @Test fun reviewListComesToRest() {
        val seen = ArrayList<String>()
        for (n in listOf(1, 12)) { alerts(n); icon("Review inbox"); wait("Paste bank message".takeIf { n == 1 } ?: "Rs. 200")
            repeat(3) { r -> for (up in listOf(true, false)) unrest(ui.onAllNodes(hasScrollAction()).onFirst(), up).let { if (it > 0) seen += "$n alerts, round $r, up=$up: moved $it times" } } }
        assertTrue(seen.joinToString("\n"), seen.isEmpty())
    }
    /** Save is pinned under the form, so where it stands is where the sheet stands. Watched on every frame, from the fling until well after it. */
    @Test fun aFormThatReachedItsEndStaysWhereItIs() {
        alerts(1); icon("Review inbox"); tap("Review"); tap("Not a normal payment?"); wait("All details")
        fun edge() = ui.onNode(hasContentDescription("Drag handle")).fetchSemanticsNode().positionInRoot.y
        val still = edge(); ui.mainClock.autoAdvance = false
        repeat(10) { n -> ui.onNode(hasScrollAction() and hasAnyDescendant(hasText("All details"))).performTouchInput { swipe(Offset(centerX, height * .8f), Offset(centerX, height * .1f), 90) }
            repeat(60) { f -> ui.mainClock.advanceTimeByFrame(); assertTrue("review, fling $n, frame $f: moved from $still to ${edge()}", Math.abs(edge() - still) < 1f) } }
        ui.mainClock.autoAdvance = true; ui.waitForIdle(); ui.onNodeWithText("All details").performScrollTo().press(); wait("More details")
        fun top() = ui.onNode(hasText("Save") and hasClickAction()).fetchSemanticsNode().positionInRoot.y
        fun flings(what: String) { val rest = top(); ui.mainClock.autoAdvance = false
            repeat(10) { n -> ui.onNode(hasScrollAction() and hasAnyDescendant(hasSetTextAction())).performTouchInput { swipe(Offset(centerX, height * .8f), Offset(centerX, height * .1f), 90) }
                repeat(60) { f -> ui.mainClock.advanceTimeByFrame(); assertTrue("$what, fling $n, frame $f: moved from $rest to ${top()}", Math.abs(top() - rest) < 1f) } }
            ui.mainClock.autoAdvance = true; ui.waitForIdle() }
        flings("short form"); ui.onNodeWithText("More details").performScrollTo().press(); ui.waitForIdle(); ui.onNode(hasText("Notes (optional)")).performScrollTo(); flings("long form")
        ui.onNode(hasText("Notes (optional)") and hasSetTextAction()).performClick(); ui.waitForIdle(); Thread.sleep(800); ui.waitForIdle(); flings("with the keyboard"); ui.onNodeWithText("Save").assertIsDisplayed()
    }
}
