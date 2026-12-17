package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp")
class JournalDayTabletTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { DayBodyHost(rule) }

    private fun sync() = rule.runOnUiThread { Snapshot.sendApplyNotifications() }

    private fun settle() {
        sync()
        rule.mainClock.advanceTimeBy(3_000)
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun cellY(date: LocalDate) = rule.onNode(
        hasContentDescription(formatJournalDate(date, JournalToday, java.util.Locale.ENGLISH), substring = true) and
            hasAnyAncestor(hasTestTag(JournalDayTags.Month)),
    ).fetchSemanticsNode().positionInRoot.y

    @Test fun theExpandedMonthOnATabletKeepsPortraitRowsAndShowsTheTimelineSlot() {
        rule.mainClock.autoAdvance = false
        host.show()
        sync()
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()

        assertEquals(44f, cellY(dec(14)) - cellY(dec(7)), 1f)
        val block = bounds(JournalDayTags.Block)
        val slot = bounds(JournalDayTags.Slot)
        assertTrue("the slot must stay visible: $slot", slot.height > 100f)
        assertTrue("the slot must start below the month block $block: $slot", slot.top >= block.bottom - 1f)
        assertTrue("the month must not fill the body: $block", block.height < 400f)
    }
}
