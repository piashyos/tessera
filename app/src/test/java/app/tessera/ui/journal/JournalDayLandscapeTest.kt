package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w812dp-h375dp-land-xxhdpi")
class JournalDayLandscapeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { DayBodyHost(rule) }

    private val august = LocalDate.of(2026, 8, 20)

    private val headerInset = 56.dp

    private fun sync() = rule.runOnUiThread { Snapshot.sendApplyNotifications() }

    private fun frame(count: Int = 1) = repeat(count) {
        sync()
        rule.mainClock.advanceTimeByFrame()
    }

    private fun settle() {
        sync()
        rule.mainClock.advanceTimeBy(3_000)
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun root(): Rect = rule.onRoot().fetchSemanticsNode().boundsInRoot

    private fun show(fontScale: Float) {
        rule.mainClock.autoAdvance = false
        host.today = august
        host.show(
            initialDate = august,
            fontScale = fontScale,
            topInset = headerInset,
            entries = mapOf(august to listOf("Alpha", "Beta"), LocalDate.of(2026, 8, 3) to listOf("Gamma")),
        )
        frame(3)
    }

    private fun expand() {
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()
    }

    private fun assertInside(rect: Rect, label: String) {
        val root = root()
        assertTrue("$label $rect must be inside $root", rect.left >= root.left - 1f && rect.top >= root.top - 1f && rect.right <= root.right + 1f && rect.bottom <= root.bottom + 1f)
    }

    private fun monthStaysInsideAndCoversTheSlot(fontScale: Float) {
        show(fontScale)
        expand()
        val root = root()
        val body = root.height - with(rule.density) { headerInset.toPx() }
        assertEquals(body, bounds(JournalDayTags.Block).height, 6f)
        assertTrue(rule.onNodeWithTag(JournalDayTags.Slot, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y >= root.bottom - 6f)
        assertInside(bounds(JournalDayTags.Month), "month")
        assertInside(bounds(JournalDayTags.Handle), "handle")
        val cells = rule.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag(JournalDayTags.Month)))
        cells.assertCountEquals(31 + 2)
        for (index in 0 until 33) assertInside(cells[index].fetchSemanticsNode().boundsInRoot, "cell $index")
        val dot = bounds(JournalDayTags.monthDot(august))
        val number = rule.onNode(hasText("20") and hasAnyAncestor(hasTestTag(JournalDayTags.Month)), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue("dot $dot must be to the right of the number $number", dot.left >= number.right - 1f)
        assertTrue("dot $dot must share the number's line $number", dot.center.y > number.top && dot.center.y < number.bottom)
        assertInside(dot, "dot")
        assertInside(number, "number")
    }

    @Test fun theMonthFillsTheHeightBelowTheHeaderAndCoversTheSlot() = monthStaysInsideAndCoversTheSlot(1f)

    @Test fun theMonthFitsWhenTheFontIsScaled() = monthStaysInsideAndCoversTheSlot(1.3f)

    @Test fun theMonthCollapsesByTheHandle() {
        show(1f)
        val collapsed = bounds(JournalDayTags.Block).height
        expand()
        expand()
        assertEquals(collapsed, bounds(JournalDayTags.Block).height, 2f)
        assertFalse(host.state.monthTargetExpanded)
    }

    @Test fun theMonthCollapsesBySwipingUp() {
        show(1f)
        val collapsed = bounds(JournalDayTags.Block).height
        expand()
        rule.onNodeWithTag(JournalDayTags.Month).performTouchInput { swipeUp() }
        settle()
        assertEquals(collapsed, bounds(JournalDayTags.Block).height, 2f)
    }

    @Test fun theMonthCollapsesByBack() {
        show(1f)
        val collapsed = bounds(JournalDayTags.Block).height
        expand()
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle()
        assertEquals(collapsed, bounds(JournalDayTags.Block).height, 2f)
    }

    @Test fun theCollapsedStripKeepsTheTimelineSlotAboveTheEdge() {
        show(1f)
        val root = root()
        assertTrue(bounds(JournalDayTags.Slot).top < root.bottom - 100f)
        rule.onAllNodes(hasTestTag(JournalDayTags.Month)).assertCountEquals(0)
    }
}
