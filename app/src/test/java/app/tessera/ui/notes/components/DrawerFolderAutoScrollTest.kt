package app.tessera.ui.notes.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import app.tessera.core.ui.tessera.TesseraDrawerItemTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderPlacement
import app.tessera.domain.model.FolderTreeNode
import app.tessera.domain.model.withPlacement
import kotlin.math.roundToInt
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
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class DrawerFolderAutoScrollTest {
    @get:Rule
    val rule = createComposeRule()

    private val names = (1..12).map { "R%02d".format(it) }
    private var tree = names.map { FolderTreeNode(Folder(FolderId(it), it, null, 0L), emptyList()) }
    private val placements = mutableListOf<FolderPlacement>()
    private lateinit var scrollState: ScrollState

    private fun show(classic: Boolean, trailing: Dp = 0.dp) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                scrollState = rememberScrollState()
                Box(Modifier.height(300.dp)) {
                    Column(Modifier.fillMaxWidth().verticalScroll(scrollState)) {
                        Spacer(Modifier.height(120.dp))
                        DrawerFolderList(
                            folderTree = tree,
                            selectedFolderId = null,
                            reorderTick = 0,
                            onFolderSelect = {},
                            onEditFolder = {},
                            onCreateSubfolder = {},
                            onDeleteFolder = {},
                            onReorderFolder = { placement ->
                                placements += placement
                                tree = tree.withPlacement(placement)
                            },
                            scrollState = scrollState,
                        )
                        Spacer(Modifier.height(trailing))
                    }
                }
            }
        }
        frames(2)
    }

    private fun frames(count: Int) {
        repeat(count) { rule.mainClock.advanceTimeByFrame() }
        rule.activity().window.decorView.drawToBitmap()
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.activity() =
        (this as androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>).activity as androidx.activity.ComponentActivity

    private fun centerY(name: String) = rule.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.center.y

    private fun top(name: String) = rule.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.top

    private fun bottom(name: String) = rule.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.bottom

    private val viewportPx get() = scrollState.viewportSize.toFloat()

    private fun rowHeight(name: String) =
        rule.onNodeWithTag(TesseraDrawerItemTags.row(name)).fetchSemanticsNode().size.height.toFloat()

    private fun pressAndHold(name: String) {
        rule.onNodeWithTag(TesseraDrawerItemTags.row(name)).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(600)
    }

    private fun carry(dy: Float) {
        rule.onRoot().performTouchInput { moveBy(Offset(0f, dy), delayMillis = 16) }
    }

    private fun scrollToEnd() {
        rule.runOnUiThread { scrollState.dispatchRawDelta(100_000f) }
        frames(2)
    }

    private fun expectedIndexOf(name: String): Int {
        val mine = centerY(name)
        return names.filter { it != name }.count { centerY(it) < mine }
    }

    private class Grab(val name: String, val centerY: Float, val carry: Float, val pitch: Float, val firstTop: Float)

    private fun grab(name: String, next: String, carryTo: (Float) -> Float): Grab {
        val pitch = top(next) - top(name)
        val firstTop = top(name) + scrollState.value - names.indexOf(name) * pitch
        val centerY = centerY(name)
        pressAndHold(name)
        val carry = carryTo(centerY)
        carry(carry)
        frames(2)
        return Grab(name, centerY, carry, pitch, firstTop)
    }

    private fun releaseOver(grab: Grab, between: IntRange) {
        val blockCenter = grab.centerY + grab.carry + scrollState.value
        val expected = (((blockCenter - grab.firstTop) / grab.pitch) - 0.5f).roundToInt().coerceIn(0, names.size - 1)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1500)
        val placed = placements.single()
        assertEquals(FolderId(grab.name), placed.folderId)
        assertTrue("index ${placed.index} expected $expected", placed.index in (expected - 1)..(expected + 1))
        assertTrue("index ${placed.index}", placed.index in between)
    }

    private fun dragsDownThroughTheBottomEdge(classic: Boolean) {
        show(classic)
        assertEquals(0, scrollState.value)
        val grab = grab("R02", "R03") { viewportPx - bottom("R02") - 8f }
        val before = centerY("R02")
        frames(15)
        assertTrue("scroll ${scrollState.value}", scrollState.value > 100)
        assertEquals(before, centerY("R02"), 6f)
        releaseOver(grab, 3..10)
    }

    private fun dragsUpThroughTheTopEdge(classic: Boolean) {
        show(classic)
        scrollToEnd()
        val end = scrollState.value
        assertTrue(end > 0)
        val grab = grab("R11", "R12") { -(top("R11") - 8f) }
        val before = centerY("R11")
        frames(15)
        assertTrue("scroll ${scrollState.value} end $end", scrollState.value < end - 100)
        assertEquals(before, centerY("R11"), 6f)
        releaseOver(grab, 1..8)
    }

    private fun node(name: String, vararg children: String) =
        FolderTreeNode(Folder(FolderId(name), name, null, 0L), children.map { Folder(FolderId(it), it, FolderId(name), 0L) })

    private fun blockAtTheListTopDoesNotLeaveTheFinger(classic: Boolean) {
        show(classic)
        rule.runOnUiThread { scrollState.dispatchRawDelta(180f) }
        frames(2)
        pressAndHold("R02")
        carry(-600f)
        frames(2)
        val scrolled = scrollState.value
        val before = centerY("R02")
        assertTrue("scroll $scrolled", scrolled > 0)
        frames(60)
        assertEquals(scrolled, scrollState.value)
        assertEquals(before, centerY("R02"), 6f)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1500)
    }

    private fun tallBlockHeldStillDoesNotScroll(classic: Boolean) {
        tree = listOf(node("Tall", *(1..8).map { "T$it" }.toTypedArray()), node("R02"), node("R03"), node("R04"), node("R05"), node("R06"))
        show(classic)
        pressAndHold("Tall")
        frames(30)
        assertEquals(0, scrollState.value)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1500)
        assertEquals(0, scrollState.value)
        assertTrue(placements.isEmpty())
    }

    private fun nothingToScrollLetsTheLoopGoIdle(classic: Boolean) {
        tree = listOf(node("R01"), node("R02"), node("R03"))
        show(classic)
        assertEquals(false, scrollState.canScrollForward)
        pressAndHold("R03")
        carry(viewportPx - bottom("R03") - 8f)
        frames(5)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(0, scrollState.value)
        rule.onRoot().performTouchInput { up() }
        rule.waitForIdle()
        assertTrue(placements.isEmpty())
    }

    private fun hold(name: String, jitter: Boolean = false) {
        pressAndHold(name)
        if (jitter) {
            repeat(6) {
                carry(2f)
                frames(2)
                carry(-2f)
                frames(2)
            }
        }
        frames(30)
    }

    private fun releaseWritesNothing(scrolled: Int) {
        assertEquals(scrolled, scrollState.value)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1500)
        assertEquals(scrolled, scrollState.value)
        assertTrue(placements.toString(), placements.isEmpty())
    }

    private fun liftedInTheBottomZoneHeldStill(classic: Boolean, jitter: Boolean) {
        show(classic)
        assertTrue(bottom("R03") > viewportPx - 216f)
        hold("R03", jitter)
        releaseWritesNothing(0)
    }

    private fun liftedInTheTopZoneHeldStill(classic: Boolean, jitter: Boolean) {
        show(classic)
        scrollToEnd()
        val scrolled = scrollState.value
        val name = names.first { top(it) > 0f && top(it) < 216f }
        hold(name, jitter)
        releaseWritesNothing(scrolled)
    }

    private fun movingPastTheSlopStartsTheScroll(classic: Boolean) {
        show(classic)
        hold("R03")
        assertEquals(0, scrollState.value)
        carry(80f)
        frames(15)
        assertTrue("scroll ${scrollState.value}", scrollState.value > 50)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1500)
    }

    private fun topClampDoesNotShiftTheBlock(classic: Boolean, inset: Float = 8f) {
        show(classic)
        scrollToEnd()
        val start = centerY("R11")
        pressAndHold("R11")
        val carry = -(top("R11") - inset)
        carry(carry)
        frames(150)
        val stopped = scrollState.value
        frames(10)
        assertEquals(stopped, scrollState.value)
        assertEquals("scroll $stopped", start + carry, centerY("R11"), 3f)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1500)
    }

    private fun bottomClampDoesNotShiftTheBlock(classic: Boolean) {
        show(classic, trailing = 60.dp)
        val start = centerY("R02")
        pressAndHold("R02")
        val carry = viewportPx - bottom("R02") - 8f
        carry(carry)
        frames(150)
        val stopped = scrollState.value
        frames(10)
        assertEquals(stopped, scrollState.value)
        assertEquals("scroll $stopped", start + carry, centerY("R02"), 3f)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1500)
    }

    private fun movingBeforeLongPressScrollsTheDrawer(classic: Boolean) {
        show(classic)
        rule.onNodeWithTag(TesseraDrawerItemTags.row("R02")).performTouchInput { down(center) }
        carry(-150f)
        rule.mainClock.advanceTimeBy(700)
        frames(2)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1500)
        assertTrue("scroll ${scrollState.value}", scrollState.value > 50)
        assertTrue(placements.isEmpty())
    }

    private fun releaseStopsTheScroll(classic: Boolean) {
        show(classic)
        pressAndHold("R02")
        carry(viewportPx - bottom("R02") - 8f)
        frames(10)
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1500)
        val stopped = scrollState.value
        frames(30)
        assertEquals(stopped, scrollState.value)
    }

    @Test fun listTop_classic() = blockAtTheListTopDoesNotLeaveTheFinger(true)
    @Test fun listTop_tessera() = blockAtTheListTopDoesNotLeaveTheFinger(false)
    @Test fun tallBlock_classic() = tallBlockHeldStillDoesNotScroll(true)
    @Test fun tallBlock_tessera() = tallBlockHeldStillDoesNotScroll(false)
    @Test fun nothingToScroll_classic() = nothingToScrollLetsTheLoopGoIdle(true)
    @Test fun nothingToScroll_tessera() = nothingToScrollLetsTheLoopGoIdle(false)
    @Test fun liftedInBottomZone_classic() = liftedInTheBottomZoneHeldStill(true, false)
    @Test fun liftedInBottomZone_tessera() = liftedInTheBottomZoneHeldStill(false, false)
    @Test fun liftedInBottomZoneJitter_classic() = liftedInTheBottomZoneHeldStill(true, true)
    @Test fun liftedInBottomZoneJitter_tessera() = liftedInTheBottomZoneHeldStill(false, true)
    @Test fun liftedInTopZone_classic() = liftedInTheTopZoneHeldStill(true, false)
    @Test fun liftedInTopZone_tessera() = liftedInTheTopZoneHeldStill(false, false)
    @Test fun liftedInTopZoneJitter_classic() = liftedInTheTopZoneHeldStill(true, true)
    @Test fun liftedInTopZoneJitter_tessera() = liftedInTheTopZoneHeldStill(false, true)
    @Test fun pastTheSlop_classic() = movingPastTheSlopStartsTheScroll(true)
    @Test fun pastTheSlop_tessera() = movingPastTheSlopStartsTheScroll(false)
    @Test fun topClamp_classic() = topClampDoesNotShiftTheBlock(true)
    @Test fun topClamp_tessera() = topClampDoesNotShiftTheBlock(false)
    @Test fun topClampDeep_classic() = topClampDoesNotShiftTheBlock(true, 21f)
    @Test fun topClampDeep_tessera() = topClampDoesNotShiftTheBlock(false, 21f)
    @Test fun bottomClamp_classic() = bottomClampDoesNotShiftTheBlock(true)
    @Test fun bottomClamp_tessera() = bottomClampDoesNotShiftTheBlock(false)
    @Test fun bottomEdge_classic() = dragsDownThroughTheBottomEdge(true)
    @Test fun bottomEdge_tessera() = dragsDownThroughTheBottomEdge(false)
    @Test fun topEdge_classic() = dragsUpThroughTheTopEdge(true)
    @Test fun topEdge_tessera() = dragsUpThroughTheTopEdge(false)
    @Test fun moveBeforeLongPress_classic() = movingBeforeLongPressScrollsTheDrawer(true)
    @Test fun moveBeforeLongPress_tessera() = movingBeforeLongPressScrollsTheDrawer(false)
    @Test fun releaseStops_classic() = releaseStopsTheScroll(true)
    @Test fun releaseStops_tessera() = releaseStopsTheScroll(false)
}
