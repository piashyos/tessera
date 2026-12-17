package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import app.tessera.ui.journal.components.JournalCreateButtonTags
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.center
import androidx.compose.ui.test.click
import androidx.core.view.drawToBitmap
import app.tessera.core.preferences.JournalViewMode
import app.tessera.ui.journal.components.JournalCellTags
import app.tessera.ui.journal.components.JournalEntryCardTags
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h812dp-port-xxhdpi")
class JournalScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { JournalHost(rule) }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun rootBounds(): Rect = rule.onRoot().fetchSemanticsNode().boundsInRoot

    private fun frame(count: Int = 1) = repeat(count) { rule.mainClock.advanceTimeByFrame() }

    private fun settle() = rule.mainClock.advanceTimeBy(3_000)

    private fun open(date: LocalDate, kindTag: String) {
        rule.onNodeWithTag(kindTag, useUnmergedTree = true).performClick()
        frame()
    }

    private fun assertNear(expected: Rect, actual: Rect, tolerance: Float = 3f) {
        assertEquals("left", expected.left, actual.left, tolerance)
        assertEquals("top", expected.top, actual.top, tolerance)
        assertEquals("right", expected.right, actual.right, tolerance)
        assertEquals("bottom", expected.bottom, actual.bottom, tolerance)
    }

    private fun strictlyBetween(outer: Rect, inner: Rect, probe: Rect): Boolean =
        probe.left > outer.left && probe.left < inner.left &&
            probe.top > outer.top && probe.top < inner.top &&
            probe.right < outer.right && probe.right > inner.right &&
            probe.bottom < outer.bottom && probe.bottom > inner.bottom

    private fun movesToward(from: Rect, to: Rect, probe: Rect): Boolean {
        fun between(a: Float, b: Float, x: Float) = x >= minOf(a, b) - 1f && x <= maxOf(a, b) + 1f
        return between(from.left, to.left, probe.left) && between(from.right, to.right, probe.right) &&
            between(from.top, to.top, probe.top) && between(from.bottom, to.bottom, probe.bottom) &&
            probe.top > from.top && probe.bottom < from.bottom
    }

    private fun feedHost(classic: Boolean = false, dark: Boolean = false) {
        rule.mainClock.autoAdvance = false
        host.show(journalContent(days = sampleDays()), classic = classic, dark = dark)
        frame(2)
    }

    private fun calendarHost(
        today: LocalDate = JournalToday,
        days: Map<LocalDate, List<String>> = sampleDays(),
        classic: Boolean = false,
        fontScale: Float = 1f,
    ) {
        rule.mainClock.autoAdvance = false
        host.show(journalContent(JournalViewMode.Calendar, today, days), classic = classic, fontScale = fontScale)
        frame(2)
    }

    @Test fun loadingShowsNoCardsAndThenContentAppears() {
        rule.mainClock.autoAdvance = false
        host.show(JournalState.Loading(JournalViewMode.Feed, JournalToday))
        frame(3)
        rule.onNodeWithTag(JournalScreenTags.card(JournalToday)).assertDoesNotExist()
        rule.onNodeWithTag(JournalScreenTags.Feed).assertDoesNotExist()
        host.update(journalContent(days = sampleDays()))
        frame()
        val before = rule.activity.window.decorView.drawToBitmap()
        frame(3)
        val middle = rule.activity.window.decorView.drawToBitmap()
        settle()
        val after = rule.activity.window.decorView.drawToBitmap()
        rule.onNodeWithTag(JournalScreenTags.card(JournalToday)).assertExists()
        assertFalse("content must be fading in", middle.sameAs(after))
        assertFalse("content must be fading in", before.sameAs(middle))
    }

    @Test fun anUnknownViewHidesTheToggleOnLoadingAndTheFirstContentStandsInItsViewWithoutATransition() {
        rule.mainClock.autoAdvance = false
        host.show(JournalState.Loading(JournalViewMode.Feed, JournalToday, viewModeKnown = false))
        frame(3)
        rule.onAllNodesWithTag(JournalScreenTags.ViewToggle, useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag(JournalScreenTags.Feed).assertCountEquals(0)
        host.update(journalContent(JournalViewMode.Calendar, JournalToday, sampleDays()))
        val widths = mutableListOf<Float>()
        repeat(40) {
            frame()
            rule.onAllNodesWithTag(JournalScreenTags.Feed).assertCountEquals(0)
            val toggles = rule.onAllNodesWithTag(JournalScreenTags.ViewToggle, useUnmergedTree = true).fetchSemanticsNodes()
            if (toggles.isNotEmpty()) widths += toggles.first().boundsInRoot.width
        }
        rule.onNodeWithTag(JournalScreenTags.Calendar).assertExists()
        rule.onNodeWithTag(JournalScreenTags.ViewToggle).assertContentDescriptionEquals("Show list")
        assertTrue("toggle never appeared", widths.isNotEmpty())
        assertTrue("toggle appeared at full size at once: $widths", widths.min() < widths.max() - 1f)
    }

    @Test fun aWarmFeedCacheShowsTheToggleFromTheFirstLoadingFrame() {
        rule.mainClock.autoAdvance = false
        host.show(JournalState.Loading(JournalViewMode.Feed, JournalToday, viewModeKnown = true))
        frame()
        rule.onAllNodesWithTag(JournalScreenTags.ViewToggle, useUnmergedTree = true).assertCountEquals(1)
        val widths = mutableListOf(bounds(JournalScreenTags.ViewToggle).width)
        host.update(journalContent(days = sampleDays()))
        repeat(20) {
            frame()
            widths += bounds(JournalScreenTags.ViewToggle).width
        }
        assertTrue("toggle must not scale in: $widths", widths.max() - widths.min() < 1f)
    }

    @Test fun aWarmCalendarCacheShowsTheCalendarToggleOnLoadingAndSwitchesNoViews() {
        rule.mainClock.autoAdvance = false
        host.show(JournalState.Loading(JournalViewMode.Calendar, JournalToday))
        frame(2)
        rule.onNodeWithTag(JournalScreenTags.ViewToggle).assertContentDescriptionEquals("Show list")
        rule.onAllNodesWithTag(JournalScreenTags.Feed).assertCountEquals(0)
        host.update(journalContent(JournalViewMode.Calendar, JournalToday, sampleDays()))
        repeat(12) {
            frame()
            rule.onAllNodesWithTag(JournalScreenTags.Feed).assertCountEquals(0)
            rule.onNodeWithTag(JournalScreenTags.ViewToggle).assertContentDescriptionEquals("Show list")
        }
        rule.onNodeWithTag(JournalScreenTags.Calendar).assertExists()
    }

    @Test fun savedCalendarViewIsTheFirstFrameWithoutAnimation() {
        calendarHost()
        rule.onNodeWithTag(JournalScreenTags.Calendar).assertExists()
        rule.onNodeWithTag(JournalScreenTags.Feed).assertDoesNotExist()
        val first = rule.activity.window.decorView.drawToBitmap()
        settle()
        assertTrue("first frame must already be final", first.sameAs(rule.activity.window.decorView.drawToBitmap()))
    }

    @Test fun viewSwitchFadesBetweenFeedAndCalendar() {
        feedHost()
        val start = rule.activity.window.decorView.drawToBitmap()
        rule.onNodeWithTag(JournalScreenTags.ViewToggle).performClick()
        host.sync()
        frame(3)
        rule.onNodeWithTag(JournalScreenTags.Feed).assertExists()
        rule.onNodeWithTag(JournalScreenTags.Calendar).assertExists()
        val middle = rule.activity.window.decorView.drawToBitmap()
        settle()
        val end = rule.activity.window.decorView.drawToBitmap()
        rule.onNodeWithTag(JournalScreenTags.Feed).assertDoesNotExist()
        assertFalse(start.sameAs(middle))
        assertFalse(middle.sameAs(end))
        assertEquals(1, host.toggles)
    }

    @Test fun newDayCardSlidesInAndNeighbourMoves() {
        rule.mainClock.autoAdvance = false
        host.show(journalContent(days = sampleDays() - dec(13)))
        frame(2)
        val before = bounds(JournalScreenTags.card(dec(11))).top
        host.update(journalContent(days = sampleDays()))
        frame(3)
        rule.onNodeWithTag(JournalScreenTags.card(dec(13))).assertExists()
        val middle = bounds(JournalScreenTags.card(dec(11))).top
        settle()
        val after = bounds(JournalScreenTags.card(dec(11))).top
        assertTrue("neighbour must be moving: $before < $middle < $after", before < middle && middle < after)
    }

    @Test fun removedDayCardClosesTheGapWithAnimation() {
        feedHost()
        val before = bounds(JournalScreenTags.card(dec(8))).top
        host.update(journalContent(days = sampleDays() - dec(11)))
        frame(3)
        val middle = bounds(JournalScreenTags.card(dec(8))).top
        settle()
        val after = bounds(JournalScreenTags.card(dec(8))).top
        rule.onNodeWithTag(JournalScreenTags.card(dec(11))).assertDoesNotExist()
        assertTrue("gap must close gradually: $before > $middle > $after", before > middle && middle > after)
    }

    @Test fun openFromCardGrowsFromCardBoundsToScreen() {
        feedHost()
        val card = bounds(JournalScreenTags.card(dec(13)))
        open(dec(13), JournalScreenTags.card(dec(13)))
        assertNear(card, bounds(JournalTags.Container))
        frame(8)
        val middle = bounds(JournalTags.Container)
        assertTrue("mid frame must lie between card and screen: $card $middle", strictlyBetween(rootBounds(), card, middle))
        settle()
        assertNear(rootBounds(), bounds(JournalTags.Container))
    }

    @Test fun openFromCellGrowsFromCellBoundsToScreen() {
        calendarHost()
        val cell = bounds(JournalScreenTags.cell(dec(8)))
        open(dec(8), JournalScreenTags.cell(dec(8)))
        assertNear(cell, bounds(JournalTags.Container))
        frame(8)
        assertTrue(strictlyBetween(rootBounds(), cell, bounds(JournalTags.Container)))
        settle()
        assertNear(rootBounds(), bounds(JournalTags.Container))
    }

    @Test fun backInTheMiddleOfOpeningTurnsAroundFromCurrentBounds() {
        feedHost()
        val card = bounds(JournalScreenTags.card(dec(13)))
        open(dec(13), JournalScreenTags.card(dec(13)))
        frame(8)
        val current = bounds(JournalTags.Container)
        rule.runOnUiThread { host.layer.close() }
        frame(2)
        val next = bounds(JournalTags.Container)
        assertTrue("must shrink from $current toward $card, was $next", movesToward(current, card, next))
    }

    @Test fun closeLandsOnTheCardAndRemovesTheLayer() {
        feedHost()
        val card = bounds(JournalScreenTags.card(dec(13)))
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        rule.runOnUiThread { host.layer.close() }
        frame(2)
        rule.onNodeWithTag(JournalTags.Container).assertExists()
        settle()
        rule.onNodeWithTag(JournalTags.Container).assertDoesNotExist()
        assertNull(host.layer.openDay)
        assertNear(card, bounds(JournalScreenTags.card(dec(13))))
    }

    @Test fun transitionTitleTravelsFromCardToHeader() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        val start = bounds(JournalTags.Title)
        frame(8)
        val middle = bounds(JournalTags.Title)
        settle()
        val end = bounds(JournalTags.Title)
        assertTrue("x: ${start.left} < ${middle.left} < ${end.left}", start.left < middle.left && middle.left < end.left)
        assertTrue("y: ${start.top} .. ${middle.top} .. ${end.top}", middle.top != start.top && middle.top != end.top)
        assertEquals(1, rule.onAllNodes(hasTestTag(JournalTags.Title)).fetchSemanticsNodes().size)
    }

    @Test fun darkenedLayerBehindInTesseraOnly() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        frame(8)
        rule.onNodeWithTag(JournalTags.Dim).assertExists()
        rule.onNodeWithTag(JournalScreenTags.Feed).assertExists()
    }

    @Test fun noDarkeningInClassic() {
        feedHost(classic = true)
        open(dec(13), JournalScreenTags.card(dec(13)))
        frame(8)
        rule.onNodeWithTag(JournalTags.Dim).assertDoesNotExist()
        rule.onNodeWithTag(JournalScreenTags.Feed).assertExists()
        assertTrue(strictlyBetween(rootBounds(), bounds(JournalScreenTags.card(dec(13))), bounds(JournalTags.Container)))
    }

    @Test fun cellContentFadesAndHeaderTitleAppears() {
        calendarHost()
        val cell = bounds(JournalScreenTags.cell(dec(8)))
        open(dec(8), JournalScreenTags.cell(dec(8)))
        val chipCenter = rule.onAllNodes(
            hasTestTag(JournalCellTags.Chip) and hasAnyAncestor(hasTestTag(JournalTags.SourceCopy)),
            useUnmergedTree = true,
        )[0].fetchSemanticsNode().boundsInRoot.center
        val chipColor = pixel(chipCenter)
        val seen = (1..10).map {
            frame()
            pixel(chipCenter)
        }
        settle()
        val end = pixel(chipCenter)
        assertTrue("start chip colour $chipColor", chipColor != end)
        assertTrue("chip must be partly faded on some frame: $chipColor $seen $end", seen.any { it != chipColor && it != end })
        assertTrue(cell.width > 0f)
    }

    private fun pixel(point: Offset): Int =
        rule.activity.window.decorView.drawToBitmap().getPixel(point.x.toInt(), point.y.toInt())

    @Test fun dragOnHeaderSlowTenPercentStaysOpen() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val height = rootBounds().height
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
            swipe(center, center + Offset(0f, height * 0.10f), durationMillis = 1_500)
        }
        settle()
        assertNotNull(host.layer.openDay)
        assertNear(rootBounds(), bounds(JournalTags.Container))
    }

    @Test fun dragOnHeaderTwentyPercentCloses() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val height = rootBounds().height
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
            swipe(center, center + Offset(0f, height * 0.20f), durationMillis = 600)
        }
        settle()
        assertNull(host.layer.openDay)
    }

    @Test fun fastShortFlingOnHeaderCloses() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val height = rootBounds().height
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
            swipe(center, center + Offset(0f, height * 0.08f), durationMillis = 40)
        }
        settle()
        assertNull("fling of 8% at ~1500 dp/s must close", host.layer.openDay)
    }

    @Test fun aShortFlingOfSixEightMillisecondEventsOnTheHeaderCloses() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val height = rootBounds().height
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput { down(center) }
        repeat(6) {
            rule.mainClock.advanceTimeBy(8, ignoreFrameDuration = true)
            rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
                moveBy(Offset(0f, height * 0.08f / 6f), delayMillis = 0)
            }
        }
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput { up() }
        settle()
        assertNull("fling of 8% in six 8 ms events must close", host.layer.openDay)
    }

    @Test fun theDayTitleIsOneHeadingNodeAtRestAndAfterTheOpening() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        val inHeader = hasAnyAncestor(hasTestTag(JournalDayTags.Header))
        rule.onAllNodes(heading and inHeader, useUnmergedTree = true).assertCountEquals(1)
        val label = rule.onNode(heading and inHeader, useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].first().text
        rule.onAllNodes(heading and hasText(label), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test fun theSourceCopyAndTheDayBodyAreNeverBothNearlyInvisibleWhileOpening() {
        feedHost()
        rule.onNodeWithTag(JournalScreenTags.card(dec(13)), useUnmergedTree = true).performClick()
        var frames = 0
        while (host.layer.progress < 1f && frames++ < 120) {
            frame()
            val p = host.layer.progress.coerceIn(0f, 1f)
            val sum = sourceCopyAlpha(p) + dayBodyAlpha(p)
            assertTrue("progress $p copy+body opacity $sum", sum >= 0.5f)
        }
        assertTrue(frames < 120)
    }

    @Test fun theCardTitleIsPlacedOnTheCardOnTheFirstFramesAfterTheTap() {
        feedHost()
        val card = bounds(JournalScreenTags.card(dec(13)))
        rule.onNodeWithTag(JournalScreenTags.card(dec(13)), useUnmergedTree = true).performClick()
        repeat(3) { index ->
            frame()
            val title = bounds(JournalTags.Title)
            assertTrue("frame $index: title $title is not placed", title.width > 0f && title.height > 0f)
            if (index == 0) {
                assertTrue(
                    "frame 0: title $title outside the card $card",
                    title.left >= card.left - 2f && title.top >= card.top - 2f && title.right <= card.right + 2f && title.bottom <= card.bottom + 2f,
                )
            }
            assertEquals(1f, flyingTitleAlpha(true, host.layer.progress.coerceIn(0f, 1f), false), 0f)
        }
    }

    @Test fun thePlusStartsReturningAsSoonAsTheMonthStartsFolding() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val folded = bounds(JournalDayTags.Block).height
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()
        val expanded = bounds(JournalDayTags.Block).height
        assertTrue(expanded > folded + 1f)
        rule.onAllNodesWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        var shown = false
        repeat(60) {
            frame()
            val height = bounds(JournalDayTags.Block).height
            val nodes = rule.onAllNodesWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).fetchSemanticsNodes()
            if (height > folded + 4f && height < expanded - 4f && nodes.isNotEmpty() && nodes.first().boundsInRoot.width > 0f) shown = true
        }
        assertTrue("no frame with the plus while the month was between expanded and folded", shown)
    }

    @Test fun thePlusStartsReturningAsSoonAsTheMonthStartsFoldingBySwipe() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val folded = bounds(JournalDayTags.Block).height
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()
        val expanded = bounds(JournalDayTags.Block).height
        assertTrue(expanded > folded + 1f)
        rule.onAllNodesWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithTag(JournalDayTags.Month).performTouchInput {
            down(center)
            repeat(4) { moveBy(Offset(0f, -(expanded - folded) * 0.175f), delayMillis = 50) }
            advanceEventTime(150)
            up()
        }
        var shown = false
        var between = 0
        val trace = mutableListOf<Float>()
        val traceNodes = mutableListOf<Int>()
        repeat(60) {
            frame()
            val height = bounds(JournalDayTags.Block).height
            trace += height
            traceNodes += rule.onAllNodesWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).fetchSemanticsNodes().size
            val nodes = rule.onAllNodesWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).fetchSemanticsNodes()
            if (height > folded + 4f && height < expanded - 4f) {
                between++
                if (nodes.isNotEmpty() && nodes.first().boundsInRoot.width > 0f) shown = true
            }
        }
        assertTrue("no frame between expanded and folded: $trace folded $folded expanded $expanded", between > 0)
        assertTrue("no frame with the plus: $trace $traceNodes", shown)
    }

    @Test fun aMonthPulledNearlyFoldedAndReleasedShowsThePlusWithinThreeFrames() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val folded = bounds(JournalDayTags.Block).height
        val probe = bounds(JournalCreateButtonTags.Button).let { androidx.compose.ui.geometry.Offset(it.left + it.width * 0.12f, it.top + it.height / 2f) }
        fun probeColor(): Color {
            var argb = 0
            rule.runOnUiThread {
                val view = rule.activity.window.decorView
                val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(bitmap))
                argb = bitmap.getPixel(probe.x.toInt(), probe.y.toInt())
            }
            return Color(argb)
        }
        fun distance(a: Color, b: Color) = kotlin.math.abs(a.red - b.red) + kotlin.math.abs(a.green - b.green) + kotlin.math.abs(a.blue - b.blue)
        val lit = probeColor()
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()
        val expanded = bounds(JournalDayTags.Block).height
        rule.onNodeWithTag(JournalDayTags.Month).performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(0f, -(expanded - folded) * 0.22f), delayMillis = 50) }
            advanceEventTime(150)
        }
        val heldHeight = bounds(JournalDayTags.Block).height
        assertTrue("folded $folded held $heldHeight expanded $expanded", heldHeight <= folded + (expanded - folded) * 0.05f + 1f)
        rule.onAllNodesWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).assertCountEquals(0)
        val bare = probeColor()
        assertTrue("the probe sees no difference between the plus and the background: $lit $bare", distance(lit, bare) > 0.05f)
        rule.onNodeWithTag(JournalDayTags.Month).performTouchInput { up() }
        val widths = mutableListOf<Float>()
        val seen = mutableListOf<Float>()
        repeat(8) {
            frame()
            seen += distance(probeColor(), bare) / distance(lit, bare)
            val nodes = rule.onAllNodesWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).fetchSemanticsNodes()
            widths += if (nodes.isEmpty()) 0f else nodes.first().boundsInRoot.width
        }
        settle()
        val full = bounds(JournalCreateButtonTags.Button).width
        val framesToTheNode = widths.indexOfFirst { it > 0f } + 1
        assertTrue("the plus node came on frame $framesToTheNode after the release, widths $widths", framesToTheNode in 1..2)
        val framesToThePlus = widths.indexOfFirst { it > full * 0.6f + 0.5f } + 1
        assertTrue("the plus came on frame $framesToThePlus after the release, widths $widths full $full", framesToThePlus in 1..4)
        val framesToTheAlpha = seen.indexOfFirst { it > 0.04f } + 1
        assertTrue("the plus got opacity on frame $framesToTheAlpha after the release, opacity $seen", framesToTheAlpha in 1..5)
    }

    @Test fun thePlusScalesInAfterTheMonthFolds() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()
        rule.onAllNodesWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        val widths = mutableListOf<Float>()
        repeat(150) {
            frame()
            val nodes = rule.onAllNodesWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true)
            if (nodes.fetchSemanticsNodes().isNotEmpty()) widths += bounds(JournalCreateButtonTags.Button).width
        }
        assertTrue("plus never appeared", widths.isNotEmpty())
        assertTrue("plus appeared at full size at once: $widths", widths.min() < widths.max() - 1f)
    }

    @Test fun closingRightAfterTheDayLeftTheVisibleMonthStillGoesIntoItsCell() {
        calendarHost()
        open(dec(8), JournalScreenTags.cell(dec(8)))
        settle()
        repeat(2) {
            val before = host.layer.openDay
            rule.onNodeWithTag(JournalDayTags.Strip).performTouchInput {
                swipe(start = center - Offset(300f, 0f), end = center + Offset(300f, 0f), durationMillis = 120)
            }
            var guard = 0
            while (host.layer.openDay == before && guard++ < 120) frame()
            assertTrue("the strip did not change the day", host.layer.openDay != before)
            if (it == 0) settle()
        }
        assertEquals(LocalDate.of(2026, 11, 24), host.layer.openDay)
        host.layer.close()
        repeat(90) {
            frame()
            assertEquals("closed through the fade, not into the cell", 0f, host.layer.dismiss, 0f)
        }
        settle()
        assertNull(host.layer.openDay)
    }

    private fun headerFlingEightPercent(holdMillis: Long) {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val height = rootBounds().height
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
            down(center)
            repeat(4) { moveBy(Offset(0f, height * 0.08f / 4f), delayMillis = 10) }
            if (holdMillis > 0L) advanceEventTime(holdMillis)
            up()
        }
        settle()
    }

    @Test fun aFlingOf8PercentThenAHundredMillisecondsStillMakesTheScreenStay() {
        headerFlingEightPercent(100L)
        assertNotNull(host.layer.openDay)
    }

    @Test fun aFlingOf8PercentWithoutAPauseStillClosesTheScreen() {
        headerFlingEightPercent(0L)
        assertNull(host.layer.openDay)
    }

    @Test fun theDragOffsetKeepsUpWithTheFingerWhileTheHeaderMovesUnderIt() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val travel = rootBounds().height * 0.10f
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput { down(center) }
        repeat(10) {
            rule.mainClock.advanceTimeBy(16, ignoreFrameDuration = true)
            rule.onNodeWithTag(JournalDayTags.Header).performTouchInput { moveBy(Offset(0f, travel / 10f), delayMillis = 0) }
        }
        rule.mainClock.advanceTimeBy(16, ignoreFrameDuration = true)
        val slop = 8f * rule.density.density
        assertTrue("dragY ${host.layer.dragY} travel $travel", host.layer.dragY >= (travel - slop) * 0.9f)
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput { up() }
        settle()
    }

    private fun closeByPullReleasedAfter(framesBeforeUp: Int) {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val height = rootBounds().height
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput { down(center) }
        repeat(8) {
            rule.onNodeWithTag(JournalDayTags.Header).performTouchInput { moveBy(Offset(0f, height * 0.25f / 8f), delayMillis = 16) }
            frame()
        }
        frame(framesBeforeUp)
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput { up() }
        val seen = mutableListOf<Float>()
        var guard = 0
        while (host.layer.openDay != null && guard++ < 200) {
            frame()
            if (host.layer.openDay != null) seen += host.layer.progress
        }
        assertNull(host.layer.openDay)
        assertEquals("never faded: $seen", 0f, host.layer.dismiss, 0f)
        assertTrue("closing did not land into the card by a motion: $seen", seen.count { it > 0.05f && it < 0.95f } >= 3)
        assertTrue("progress must fall steadily: $seen", seen.zipWithNext().all { (a, b) -> b <= a + 0.001f })
    }

    @Test fun aPullCloseReleasedAtOnceLandsIntoTheCardByAMotion() = closeByPullReleasedAfter(0)

    @Test fun aPullCloseReleasedAfterOneFrameLandsIntoTheCardByAMotion() = closeByPullReleasedAfter(1)

    @Test fun aPullCloseReleasedAfterThreeFramesLandsIntoTheCardByAMotion() = closeByPullReleasedAfter(3)

    private fun backEvent(progress: Float) = androidx.activity.BackEventCompat(0f, 0f, progress, androidx.activity.BackEventCompat.EDGE_LEFT)

    private fun onBackDispatcher(block: androidx.activity.OnBackPressedDispatcher.() -> Unit) {
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.block() }
    }

    @Test fun thePredictiveBackLandsRowsOfTheCardInGraduallyWhileTheDayMelts() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        onBackDispatcher { dispatchOnBackStarted(backEvent(0f)) }
        frame()
        onBackDispatcher { dispatchOnBackProgressed(backEvent(0.4f)) }
        frame(2)
        onBackDispatcher { onBackPressed() }
        val alphas = mutableListOf<Float>()
        var guard = 0
        while (host.layer.openDay != null && guard++ < 300) {
            frame()
            val p = host.layer.progress.coerceIn(0f, 1f)
            if (host.layer.openDay != null && host.layer.closing && p in 0.3f..0.7f) alphas += host.layer.copyAlpha()
        }
        assertNull(host.layer.openDay)
        assertTrue("too few landing frames between 0.3 and 0.7: $alphas", alphas.size >= 2)
        assertTrue("card rows must be partly visible mid-landing: $alphas", alphas.all { it > 0f && it < 1f })
    }

    @Test fun theSourceVanishingMidCloseKeepsTheContainerOnItsWayIntoTheCard() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        host.layer.close()
        frame(3)
        val before = bounds(JournalTags.Container)
        assertTrue("container ${before} must be shrinking", before.width < rootBounds().width - 4f)
        host.layer.unregisterSource(dec(13), null)
        frame()
        val after = bounds(JournalTags.Container)
        assertTrue("container jumped from $before to $after", after.width <= before.width + 4f)
        settle()
        assertNull(host.layer.openDay)
    }

    @Test fun dragFollowsFingerAndShrinksScreen() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val full = bounds(JournalTags.Container)
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
            down(center)
            moveBy(Offset(0f, 300f))
            moveBy(Offset(0f, 100f))
        }
        frame(2)
        val dragged = bounds(JournalTags.Container)
        assertTrue(dragged.width < full.width && dragged.height < full.height)
        assertTrue(dragged.top > full.top)
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput { up() }
        settle()
    }

    private class DayCalls {
        var created = 0
        var freeTaps = 0
        var edits = 0
        val editing get() = JournalEditing(
            onCreate = { created++ },
            onFreeTap = { _, _ -> freeTaps++ },
            onStartEdit = { _, _ -> edits++ },
        )
        val total get() = created + freeTaps + edits
    }

    private fun assertNoDayCalls(calls: DayCalls, day: LocalDate?) {
        assertEquals("create ${calls.created} freeTap ${calls.freeTaps} edit ${calls.edits}", 0, calls.total)
        rule.onAllNodesWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).assertCountEquals(0)
        assertEquals(day, host.layer.openDay)
    }

    private fun secondTapMidOpening(cardTag: String, delayMs: Long, calendar: Boolean) {
        val calls = DayCalls()
        host.editing = calls.editing
        host.doubleTapTimeoutMillis = 0L
        if (calendar) calendarHost() else feedHost()
        val centre = bounds(cardTag).center
        rule.onNodeWithTag(cardTag, useUnmergedTree = true).performClick()
        frame(1)
        rule.mainClock.advanceTimeBy(delayMs)
        val day = host.layer.openDay
        assertTrue("the day must still be opening: ${host.layer.progress}", host.layer.progress < 1f)
        rule.onRoot().performTouchInput { click(centre) }
        settle()
        assertNoDayCalls(calls, day)
        rule.onAllNodesWithTag(JournalTags.Container).assertCountEquals(1)
    }

    private fun tapOnTheCreateButtonAfterTheOpeningSettled(windowMillis: Long): DayCalls {
        val calls = DayCalls()
        host.editing = calls.editing
        host.doubleTapTimeoutMillis = windowMillis
        feedHost()
        rule.onNodeWithTag(JournalScreenTags.card(dec(13)), useUnmergedTree = true).performClick()
        frame(2)
        settle()
        assertTrue(host.layer.progress >= 1f)
        rule.onNodeWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).performTouchInput { click(center) }
        frame(2)
        return calls
    }

    @Test fun aTapAfterTheOpeningFinishedButInsideTheDoubleTapWindowOfTheFirstTapIsAbsorbed() {
        val calls = tapOnTheCreateButtonAfterTheOpeningSettled(windowMillis = 60_000L)
        assertEquals("create ${calls.created}", 0, calls.total)
    }

    @Test fun aTapAfterTheOpeningFinishedAndOutsideTheWindowIsHandledAsUsual() {
        val calls = tapOnTheCreateButtonAfterTheOpeningSettled(windowMillis = 300L)
        assertEquals(1, calls.created)
    }

    @Test fun theFirstTapRecordsItsPointerTimeOnTheLayer() {
        feedHost()
        assertEquals(Long.MIN_VALUE, host.layer.firstSourceDown)
        val before = rule.mainClock.currentTime
        rule.onNodeWithTag(JournalScreenTags.card(dec(13)), useUnmergedTree = true).performTouchInput { click(center) }
        assertTrue("recorded ${host.layer.firstSourceDown} clock $before", host.layer.firstSourceDown >= before)
    }

    @Test fun theWindowGateHoldsUntilTheDoubleTapTimeoutAfterTheFirstRelease() {
        feedHost()
        host.layer.recordSourceDown(1_000L)
        assertTrue(host.layer.blocksDown(1_000L, 300L))
        assertFalse(host.layer.blocksDown(999L, 300L))
        host.layer.recordSourceUp(1_050L)
        assertTrue(host.layer.blocksDown(1_349L, 300L))
        assertFalse(host.layer.blocksDown(1_350L, 300L))
    }

    @Test fun theFirstTapRecordsTheTimeOfItsDownAndOfItsUpOnTheLayer() {
        feedHost()
        assertEquals(Long.MIN_VALUE, host.layer.firstSourceDown)
        rule.onNodeWithTag(JournalScreenTags.card(dec(13)), useUnmergedTree = true).performTouchInput { down(center) }
        val atDown = host.layer.firstSourceDown
        assertTrue("down not recorded", atDown != Long.MIN_VALUE)
        assertEquals(Long.MIN_VALUE, host.layer.firstSourceUp)
        rule.onNodeWithTag(JournalScreenTags.card(dec(13)), useUnmergedTree = true).performTouchInput {
            advanceEventTime(100)
            up()
        }
        assertEquals(atDown, host.layer.firstSourceDown)
        assertTrue("up ${host.layer.firstSourceUp} down $atDown", host.layer.firstSourceUp >= atDown + 100)
    }

    @Test fun closingTheDayWhoseOnlyEntryWasRemovedDoesNotFlyIntoTheNeighbourCard() {
        feedHost()
        open(dec(11), JournalScreenTags.card(dec(11)))
        settle()
        host.update(journalContent(days = sampleDays() - dec(11)))
        settle()
        val neighbour = bounds(JournalScreenTags.card(dec(8)))
        host.layer.close()
        var maxDismiss = 0f
        var guard = 0
        while (host.layer.openDay != null && guard++ < 200) {
            frame()
            if (host.layer.openDay == null) break
            maxDismiss = maxOf(maxDismiss, host.layer.dismiss)
            val container = bounds(JournalTags.Container)
            val onNeighbour = kotlin.math.abs(container.left - neighbour.left) < 4f &&
                kotlin.math.abs(container.top - neighbour.top) < 4f &&
                kotlin.math.abs(container.right - neighbour.right) < 4f &&
                kotlin.math.abs(container.bottom - neighbour.bottom) < 4f
            assertFalse("container $container sits on the neighbour card $neighbour", onNeighbour)
        }
        assertNull(host.layer.openDay)
        assertTrue("the screen must have faded out, dismiss $maxDismiss", maxDismiss > 0f)
    }

    @Test fun closingTheDayInTheMiddleOfTheOpeningContinuesTheRowsAlphaWithoutAJump() {
        feedHost()
        rule.onNodeWithTag(JournalScreenTags.card(dec(13)), useUnmergedTree = true).performClick()
        var guard = 0
        while (host.layer.progress < 0.5f && guard++ < 100) frame()
        assertTrue("progress ${host.layer.progress}", host.layer.progress in 0.4f..0.7f)
        val alphas = mutableListOf(host.layer.copyAlpha())
        host.layer.close()
        repeat(4) {
            frame()
            alphas += host.layer.copyAlpha()
        }
        val jumps = alphas.zipWithNext { a, b -> kotlin.math.abs(b - a) }
        assertTrue("alpha jumped: $alphas", jumps.take(2).all { it <= 0.1f })
    }

    @Test fun closingFromTheFullyOpenDayKeepsTheOriginalClosingCurve() {
        assertEquals(1f - ramp(0.5f, 0.2f, 0.8f), sourceCopyAlpha(0.5f, closing = true, closeFrom = 1f), 0.0001f)
        assertEquals(1f, sourceCopyAlpha(0.1f, closing = true, closeFrom = 0.2f), 0f)
        assertEquals(1f, sourceCopyAlpha(0.05f, closing = true, closeFrom = 0.1f), 0f)
    }

    @Test fun aSecondFingerKeepsTheFlingFromClosingTheDayWhenTheFirstOneWasLiftedFast() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val height = rootBounds().height
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
            down(0, center)
            down(1, center + Offset(60f, 0f))
            repeat(4) { moveBy(0, Offset(0f, height * 0.08f / 4f), delayMillis = 10) }
            up(0)
            advanceEventTime(100)
            up(1)
        }
        settle()
        assertNotNull(host.layer.openDay)
    }

    @Test fun aFlingOfTheSecondFingerAfterTheFirstOneLeftClosesTheDay() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val height = rootBounds().height
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
            down(0, center)
            down(1, center + Offset(60f, 0f))
            moveBy(0, Offset(0f, 40f), delayMillis = 16)
            up(0)
            repeat(4) { moveBy(1, Offset(0f, height * 0.08f / 4f), delayMillis = 10) }
            up(1)
        }
        settle()
        assertNull(host.layer.openDay)
    }

    @Test fun theFirstTapTimesAreForgottenWhenTheDayIsClosed() {
        feedHost()
        rule.onNodeWithTag(JournalScreenTags.card(dec(13)), useUnmergedTree = true).performClick()
        settle()
        assertTrue(host.layer.firstSourceDown != Long.MIN_VALUE)
        host.layer.close()
        settle()
        assertNull(host.layer.openDay)
        assertEquals(Long.MIN_VALUE, host.layer.firstSourceDown)
        assertEquals(Long.MIN_VALUE, host.layer.firstSourceUp)
    }

    private fun headerBurstFling(delays: List<Long>) {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val step = 228f / (delays.size - 1)
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
            down(center)
            delays.dropLast(1).forEach { moveBy(Offset(0f, step), delayMillis = it) }
            advanceEventTime(delays.last())
            up()
        }
        settle()
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    private fun headerDeviceFling(times: List<Long>, batchFrom: Int, upAt: Long) {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val step = 228f / times.size
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
            down(center)
            var t = 0L
            for (i in 0 until batchFrom) {
                moveBy(Offset(0f, step), delayMillis = times[i] - t)
                t = times[i]
            }
            val lastIndex = times.lastIndex
            val relative = (batchFrom until lastIndex).map { minOf(times[it] - times[lastIndex], -1L) }
            val coordinates = (batchFrom until lastIndex).map { center + Offset(0f, step * (it + 1)) }
            updatePointerTo(0, center + Offset(0f, step * times.size))
            moveWithHistory(relative, coordinates, delayMillis = times[lastIndex] - t)
            advanceEventTime(upAt - times[lastIndex])
            up()
        }
        settle()
    }

    @Test fun aDeviceFlingOfTheFirstQaSeriesWithTheBatchInOneEventClosesTheDay() {
        headerDeviceFling(listOf(11, 17, 24, 53, 54, 54), batchFrom = 3, upAt = 57)
        assertNull(host.layer.openDay)
    }

    @Test fun aDeviceFlingOfTheSecondQaSeriesWithTheBatchInOneEventClosesTheDay() {
        headerDeviceFling(listOf(9, 17, 54, 54, 55, 55), batchFrom = 2, upAt = 61)
        assertNull(host.layer.openDay)
    }

    @Test fun aDeviceFlingOfTheThirdQaSeriesWithTheBatchInOneEventClosesTheDay() {
        headerDeviceFling(listOf(8, 19, 25, 50, 51, 51), batchFrom = 3, upAt = 77)
        assertNull(host.layer.openDay)
    }

    @Test fun aSlowPullOfTenPercentWithoutAFlingBringsTheScreenBack() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val travel = rootBounds().height * 0.10f
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(0f, travel / 20f), delayMillis = 40) }
            up()
        }
        settle()
        assertNotNull(host.layer.openDay)
    }

    @Test fun aRegisteredCardOfADayMissingFromTheFeedIsNotALandingPlace() {
        feedHost()
        open(dec(11), JournalScreenTags.card(dec(11)))
        settle()
        assertNotNull(host.layer.sourceRect(dec(11)))
        assertTrue(host.layer.hasSource(dec(11)))
        rule.runOnUiThread { host.layer.feedDates = setOf(JournalToday, dec(13)) }
        assertNull(host.layer.sourceRect(dec(11)))
        assertFalse(host.layer.hasSource(dec(11)))
        assertNotNull(host.layer.sourceRect(dec(13)))
    }

    @Test fun aTapWhoseReleaseNeverCameStopsBlockingAfterTheHoldLimit() {
        feedHost()
        host.layer.recordSourceDown(1_000L)
        assertTrue(host.layer.blocksDown(5_000L, 300L))
        assertFalse(host.layer.blocksDown(11_000L, 300L))
    }

    @Test fun aBurstyFlingFromTheFirstQaSeriesClosesTheDay() {
        headerBurstFling(listOf(11, 6, 7, 29, 0, 0, 3))
        assertNull(host.layer.openDay)
    }

    @Test fun aBurstyFlingFromTheSecondQaSeriesClosesTheDay() {
        headerBurstFling(listOf(9, 8, 37, 0, 0, 0, 6))
        assertNull(host.layer.openDay)
    }

    @Test fun aBurstyFlingFromTheThirdQaSeriesClosesTheDay() {
        headerBurstFling(listOf(8, 11, 6, 25, 0, 0, 26))
        assertNull(host.layer.openDay)
    }

    @Test fun anEvenFlingWithoutABurstClosesTheDay() {
        headerBurstFling(listOf(9, 9, 9, 9, 9, 9, 10))
        assertNull(host.layer.openDay)
    }

    @Test fun aSecondTapOnCardAfter100msDoesNotReachTheDayScreen() {
        secondTapMidOpening(JournalScreenTags.card(dec(13)), 100L, calendar = false)
    }

    @Test fun aSecondTapOnCardAfter150msDoesNotReachTheDayScreen() {
        secondTapMidOpening(JournalScreenTags.card(dec(13)), 150L, calendar = false)
    }

    @Test fun aSecondTapOnCardAfter250msDoesNotReachTheDayScreen() {
        secondTapMidOpening(JournalScreenTags.card(dec(13)), 250L, calendar = false)
    }

    @Test fun aSecondTapOnCellAfter100msDoesNotReachTheDayScreen() {
        secondTapMidOpening(JournalScreenTags.cell(dec(8)), 100L, calendar = true)
    }

    @Test fun aSecondTapOnCellAfter150msDoesNotReachTheDayScreen() {
        secondTapMidOpening(JournalScreenTags.cell(dec(8)), 150L, calendar = true)
    }

    @Test fun aSecondTapOnCellAfter250msDoesNotReachTheDayScreen() {
        secondTapMidOpening(JournalScreenTags.cell(dec(8)), 250L, calendar = true)
    }

    @Test fun doubleTapOnCardOpensOneScreen() {
        feedHost()
        rule.onNodeWithTag(JournalScreenTags.card(dec(13))).performClick()
        rule.onNodeWithTag(JournalScreenTags.card(dec(13))).performClick()
        frame(2)
        rule.onAllNodesWithTag(JournalTags.Container).assertCountEquals(1)
        assertEquals(dec(13), host.layer.openDay)
    }

    @Test fun todayButtonOnlyOnAnotherDayAndTapSelectsToday() {
        feedHost()
        open(JournalToday, JournalScreenTags.card(JournalToday))
        settle()
        rule.onNodeWithTag(JournalDayTags.TodayButton).assertDoesNotExist()
        rule.runOnUiThread { host.layer.select(dec(11)) }
        host.sync()
        frame(2)
        rule.onNodeWithTag(JournalDayTags.TodayButton).assertExists()
        val mid = bounds(JournalDayTags.TodayButton)
        settle()
        val end = bounds(JournalDayTags.TodayButton)
        assertTrue("button must scale in: ${mid.width} < ${end.width}", mid.width < end.width)
        rule.onNodeWithTag(JournalDayTags.TodayButton).performClick()
        settle()
        assertEquals(JournalToday, host.layer.openDay)
        rule.onNodeWithTag(JournalDayTags.TodayButton).assertDoesNotExist()
    }

    @Test fun selectingAnotherDayHidesItsCardAndRevealsThePrevious() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        rule.runOnUiThread { host.layer.select(dec(8)) }
        host.sync()
        frame(2)
        assertEquals(dec(8), host.layer.openDay)
        assertNotNull(host.layer.sourceRect(dec(8)))
        assertNotNull(host.layer.sourceRect(dec(13)))
    }

    @Test fun closeWithoutCardFadesAwayInstead() {
        feedHost()
        rule.runOnUiThread { host.layer.open(dec(9)) }
        settle()
        assertNull(host.layer.sourceRect(dec(9)))
        rule.runOnUiThread { host.layer.close() }
        frame(3)
        rule.onNodeWithTag(JournalTags.Container).assertExists()
        settle()
        rule.onNodeWithTag(JournalTags.Container).assertDoesNotExist()
        assertNull(host.layer.openDay)
    }

    @Test fun cellsShowChipsAndMoreCounter() {
        val aug = LocalDate.of(2026, 8, 20)
        calendarHost(
            today = aug,
            days = mapOf(
                LocalDate.of(2026, 8, 10) to List(3) { "Item $it" },
                LocalDate.of(2026, 8, 12) to List(5) { "Item $it" },
            ),
        )
        fun count(date: LocalDate, tag: String) = rule.onAllNodes(
            hasTestTag(tag) and hasAnyAncestor(hasTestTag(JournalScreenTags.cell(date))),
            useUnmergedTree = true,
        ).fetchSemanticsNodes().size
        assertEquals(3, count(LocalDate.of(2026, 8, 10), JournalCellTags.Chip))
        assertEquals(0, count(LocalDate.of(2026, 8, 10), JournalCellTags.More))
        assertEquals(2, count(LocalDate.of(2026, 8, 12), JournalCellTags.Chip))
        assertEquals(1, count(LocalDate.of(2026, 8, 12), JournalCellTags.More))
    }

    @Test fun scaledFontKeepsChipsInsideTheCell() {
        val aug = LocalDate.of(2026, 8, 20)
        calendarHost(
            today = aug,
            days = mapOf(LocalDate.of(2026, 8, 12) to List(7) { "Item $it" }),
            fontScale = 1.3f,
        )
        val date = LocalDate.of(2026, 8, 12)
        val cell = rule.onNodeWithTag(JournalScreenTags.cell(date), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val inner = rule.onAllNodes(
            (hasTestTag(JournalCellTags.Chip) or hasTestTag(JournalCellTags.More)) and hasAnyAncestor(hasTestTag(JournalScreenTags.cell(date))),
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
        assertTrue(inner.isNotEmpty())
        inner.forEach {
            val b = it.boundsInRoot
            assertTrue("$b inside $cell", b.top >= cell.top - 1f && b.bottom <= cell.bottom + 1f && b.left >= cell.left - 1f && b.right <= cell.right + 1f)
        }
    }

    @Test fun futureCellHasNoClickAndPastEmptyCellOpens() {
        calendarHost()
        rule.onNode(hasContentDescription("Tuesday, December 15, no entries")).assertIsNotEnabled()
        rule.onNode(hasContentDescription("Wednesday, December 9, no entries")).performClick()
        frame(2)
        assertEquals(dec(9), host.layer.openDay)
    }

    @Test fun cellAnnouncesDateAndEntryCount() {
        calendarHost()
        rule.onNode(hasContentDescription("Friday, December 11, 1 entry")).assertExists()
        rule.onNode(hasContentDescription("Monday, December 14, 3 entries")).assertExists()
    }

    private fun regionSum(rect: Rect): Long {
        val bitmap = rule.activity.window.decorView.drawToBitmap()
        var sum = 0L
        for (x in rect.left.toInt() until rect.right.toInt()) {
            for (y in rect.top.toInt() until rect.bottom.toInt()) {
                val color = bitmap.getPixel(x, y)
                sum += (color shr 16 and 0xFF) + (color shr 8 and 0xFF) + (color and 0xFF)
            }
        }
        return sum
    }

    private fun manyDays(): Map<LocalDate, List<String>> =
        sampleDays() + (1..25).associate { LocalDate.of(2026, 11, it) to listOf("Note $it") }

    @Test fun longPastYearTitleEndsBeforeTheTodayButtonAtScaledFont() {
        rule.mainClock.autoAdvance = false
        host.show(journalContent(days = sampleDays()), fontScale = 1.3f)
        frame(2)
        rule.runOnUiThread { host.layer.open(LocalDate.of(2025, 9, 28)) }
        host.sync()
        settle()
        val title = bounds(JournalTags.Title)
        val button = bounds(JournalDayTags.TodayButton)
        assertTrue("title ${title.right} must end before button ${button.left}", title.right <= button.left + 1f)
        assertTrue(title.width > 0f)
    }

    @Test fun todayButtonKeepsItsAspectOnTheMidTransitionFrame() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        frame(8)
        val mid = bounds(JournalDayTags.TodayButton)
        settle()
        val rest = bounds(JournalDayTags.TodayButton)
        val midRatio = mid.width / mid.height
        val restRatio = rest.width / rest.height
        assertTrue("mid ${mid.width} vs rest ${rest.width}", mid.width < rest.width)
        assertEquals(restRatio, midRatio, restRatio * 0.05f)
    }

    @Test fun dragMovesTheScreenTopWithTheFinger() {
        feedHost()
        open(dec(13), JournalScreenTags.card(dec(13)))
        settle()
        val dragY = rootBounds().height * 0.10f
        rule.runOnUiThread {
            host.layer.onDragStart()
            host.layer.dragBy(dragY)
        }
        host.sync()
        frame(2)
        val rect = bounds(JournalTags.Container)
        assertEquals(dragY, rect.top, 2f)
        assertEquals(rootBounds().width * 0.9f, rect.width, 3f)
        assertEquals((rootBounds().width - rect.width) / 2f, rect.left, 2f)
    }

    @Test fun closeWithoutCardClearsTheListWithTheFadeAndReleasesTouches() {
        feedHost()
        rule.runOnUiThread { host.layer.open(dec(9)) }
        settle()
        assertNull(host.layer.sourceRect(dec(9)))
        assertEquals(1f, host.layer.behind, 1e-3f)
        rule.runOnUiThread { host.layer.close() }
        val behind = mutableListOf<Float>()
        var containerFrames = 0
        repeat(240) {
            frame()
            val present = rule.onAllNodes(hasTestTag(JournalTags.Container)).fetchSemanticsNodes().isNotEmpty()
            if (present) {
                containerFrames++
                behind += host.layer.behind
                assertTrue("layer must leave once faded: ${host.layer.dismiss}", host.layer.dismiss < 1f)
            }
        }
        assertTrue(containerFrames > 3)
        assertTrue("behind must clear along the fade: $behind", behind.any { it < 1f } && behind.zipWithNext().all { (a, b) -> b <= a + 1e-3f })
        rule.onNodeWithTag(JournalTags.Container).assertDoesNotExist()
        rule.onNodeWithTag(JournalTags.Dim).assertDoesNotExist()
        assertNull(host.layer.openDay)
        rule.onNodeWithTag(JournalScreenTags.card(dec(13))).performClick()
        frame(2)
        assertEquals(dec(13), host.layer.openDay)
    }

    @Test fun entryCountLabelFadesInWhenTheFirstEntryArrives() {
        rule.mainClock.autoAdvance = false
        host.show(journalContent(days = sampleDays() - JournalToday))
        frame(2)
        val inCard = hasAnyAncestor(hasTestTag(JournalScreenTags.card(JournalToday)))
        rule.onAllNodes(hasText("1 entry") and inCard, useUnmergedTree = true).assertCountEquals(0)
        fun titleWidth() = rule.onAllNodes(hasText("Today") and inCard, useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot.width
        val before = titleWidth()
        host.update(journalContent(days = sampleDays() + (JournalToday to listOf("Fresh"))))
        frame(2)
        val label = rule.onAllNodes(hasText("1 entry") and inCard, useUnmergedTree = true)
        label.assertCountEquals(1)
        val card = bounds(JournalScreenTags.card(JournalToday))
        val area = Rect(card.left + card.width * 0.6f, card.top, card.right, card.top + card.height * 0.4f)
        val widths = mutableListOf<Float>()
        val seen = (1..10).map {
            frame()
            widths += titleWidth()
            regionSum(area)
        }
        settle()
        val end = regionSum(area)
        val after = titleWidth()
        assertTrue("label must be fading in: $seen $end", seen.any { it != end } && seen.distinct().size >= 3)
        assertTrue("title must give way gradually: $before $widths $after", after < before - 1f && widths.any { it < before - 1f && it > after + 1f })
    }

    @Test fun cellChipsFadeWhenAnEntryIsAdded() {
        calendarHost(days = emptyMap())
        val cell = bounds(JournalScreenTags.cell(dec(8)))
        val start = regionSum(cell)
        host.update(journalContent(JournalViewMode.Calendar, JournalToday, mapOf(dec(8) to listOf("Added"))))
        val seen = (1..10).map {
            frame()
            regionSum(cell)
        }
        settle()
        val end = regionSum(cell)
        assertTrue("start $start end $end", start != end)
        assertTrue("chip must fade in: $seen", seen.any { it != start && it != end })
    }

    @Test fun midnightScrollsToTheNewTodayAndTheOldOneBecomesYesterday() {
        feedHost()
        val firstTop = bounds(JournalScreenTags.card(JournalToday)).top
        host.update(journalContent(today = dec(15), days = sampleDays()))
        frame(3)
        val middle = bounds(JournalScreenTags.card(JournalToday)).top
        settle()
        val after = bounds(JournalScreenTags.card(JournalToday)).top
        val newToday = bounds(JournalScreenTags.card(dec(15)))
        assertEquals("new Today card must sit at the top of the feed", firstTop, newToday.top, 2f)
        assertTrue("old card must slide down: $firstTop < $middle < $after", firstTop < middle && middle < after)
        rule.onNodeWithTag(JournalScreenTags.card(JournalToday)).assertTextContains("Yesterday", substring = true)
        rule.onNodeWithTag(JournalScreenTags.card(dec(15))).assertTextContains("Today", substring = true)
    }

    @Test fun midnightFadesTheNewTodayCardIn() {
        feedHost()
        val before = bounds(JournalScreenTags.card(JournalToday))
        host.update(journalContent(today = dec(15), days = sampleDays()))
        frame(2)
        val area = bounds(JournalScreenTags.card(dec(15)))
        val probe = Rect(area.left, area.top, area.right, minOf(area.bottom, area.top + before.height))
        val seen = (1..8).map {
            frame()
            regionSum(probe)
        }
        settle()
        val end = regionSum(probe)
        assertTrue("new card must appear with animation: $seen $end", seen.any { it != end } && seen.distinct().size >= 3)
    }

    @Test fun openDayAfterMidnightShowsYesterdayAndTheTodayButton() {
        feedHost()
        open(JournalToday, JournalScreenTags.card(JournalToday))
        settle()
        rule.onNodeWithTag(JournalDayTags.TodayButton).assertDoesNotExist()
        host.update(journalContent(today = dec(15), days = sampleDays()))
        frame(2)
        settle()
        rule.onNode(
            hasText("Yesterday") and hasAnyAncestor(hasTestTag(JournalDayTags.Header)),
            useUnmergedTree = true,
        ).assertExists()
        rule.onNodeWithTag(JournalDayTags.TodayButton).assertExists()
    }

    @Test fun hiddenSourceShowsTheFeedBackgroundAndOthersStayVisibleWhileTheLayerIsDragged() {
        feedHost()
        open(JournalToday, JournalScreenTags.card(JournalToday))
        settle()
        rule.runOnUiThread { host.layer.select(dec(8)) }
        host.sync()
        frame(2)
        val dragY = rootBounds().height * 0.10f
        rule.runOnUiThread {
            host.layer.onDragStart()
            host.layer.dragBy(dragY)
        }
        host.sync()
        frame(3)
        val probeX = (rootBounds().width * 0.0463f).toInt()
        val referenceX = (rootBounds().width * 0.0133f).toInt()
        fun differsFromBackground(date: LocalDate): Boolean {
            val b = bounds(JournalScreenTags.card(date))
            val y = b.center.y.toInt()
            val bitmap = rule.activity.window.decorView.drawToBitmap()
            return bitmap.getPixel(probeX, y) != bitmap.getPixel(referenceX, y)
        }
        assertFalse("hidden card of the open day must show the feed background", differsFromBackground(dec(8)))
        assertTrue("card of the day left behind must be visible", differsFromBackground(JournalToday))
    }

    @Test fun todayButtonScrollsTheFeedToTodayAndCloseLandsOnItsCard() {
        rule.mainClock.autoAdvance = false
        host.show(journalContent(days = manyDays()))
        frame(2)
        rule.onNodeWithTag(JournalScreenTags.Feed).performScrollToIndex(15)
        frame(3)
        rule.onNodeWithTag(JournalScreenTags.card(JournalToday)).assertDoesNotExist()
        val opened = journalContent(days = manyDays()).feed[15].date
        open(opened, JournalScreenTags.card(opened))
        settle()
        rule.onNodeWithTag(JournalDayTags.TodayButton).performClick()
        host.sync()
        frame(3)
        settle()
        assertEquals(JournalToday, host.layer.openDay)
        val card = bounds(JournalScreenTags.card(JournalToday))
        assertTrue("today card must be on screen: $card", card.top >= 0f && card.bottom <= rootBounds().height)
        rule.runOnUiThread { host.layer.close() }
        var last: Rect? = null
        repeat(240) {
            frame()
            if (rule.onAllNodes(hasTestTag(JournalTags.Container)).fetchSemanticsNodes().isNotEmpty()) {
                last = bounds(JournalTags.Container)
            }
        }
        assertNear(card, checkNotNull(last), tolerance = 12f)
        rule.onNodeWithTag(JournalTags.Container).assertDoesNotExist()
    }
}
