package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.JournalEntryId
import kotlin.math.abs
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val Px = 3f

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h812dp-port-xxhdpi")
class JournalTimelineTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { TimelineHost(rule) }

    private fun id(n: Int) = JournalEntryId("e$n")

    private fun start(
        entries: List<JournalLine>,
        now: Int? = null,
        fontScale: Float = 1f,
        height: androidx.compose.ui.unit.Dp = 600.dp,
    ) {
        rule.mainClock.autoAdvance = false
        host.show(entries, height = height, nowMinute = now, fontScale = fontScale)
        host.frame(3)
    }

    private val j04 = listOf(
        jline(0, minutes(13, 20), "Созвон с командой: план на неделю и разбор задач"),
        jline(1, minutes(14, 5), "Пишу спеку журнала"),
        jline(2, minutes(15, 30), "Кофе"),
    )

    private fun cardBottom(n: Int) = host.top(id(n)) + host.heightOf(JournalTimelineTags.card(id(n)))

    @Test
    fun theStackKeepsOneGapBetweenCardsWhateverTheTimeBetweenThem() {
        start(listOf(jline(0, minutes(8, 0)), jline(1, minutes(8, 5)), jline(2, minutes(19, 40))))
        val first = host.top(id(1)) - cardBottom(0)
        val second = host.top(id(2)) - cardBottom(1)
        assertEquals(8f * Px, first, Px)
        assertEquals(first, second, Px)
        onTime("08:00").assertCountEquals(1)
        onTime("08:05").assertCountEquals(1)
        onTime("19:40").assertCountEquals(1)
        onTime("10:00").assertCountEquals(0)
        onTime("09:00").assertCountEquals(0)
    }

    private fun onTime(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true)

    @Test
    fun everyCardHasItsTimeOnItsFirstLine() {
        start(j04, now = minutes(14, 7))
        j04.forEach { line ->
            val cardTop = host.top(line.id)
            val timeTop = host.timeTop(line.id)
            val timeCentre = timeTop + host.heightOf(JournalTimelineTags.time(line.id)) / 2
            assertTrue("time of ${line.id} sits on the first line", timeCentre > cardTop && timeCentre < cardTop + 36f * Px)
        }
    }

    @Test
    fun aRecordOnTheHourHasOneTimeNodeInTheStackAndOnTheRuler() {
        start(listOf(jline(0, minutes(13, 0)), jline(1, minutes(14, 5))))
        onTime("13:00").assertCountEquals(1)
        host.launch { jumpTo(1f) }
        host.frame(3)
        onTime("13:00").assertCountEquals(1)
        onTime("14:00").assertCountEquals(1)
    }

    @Test
    fun longTextIsShownInFullAndCardsDoNotOverlapInStackAndRuler() {
        val tall = (1..10).joinToString("\n") { "line $it" }
        val lines = listOf(
            jline(0, minutes(9, 0), tall),
            jline(1, minutes(9, 5), "after"),
            jline(2, minutes(9, 0), "same time later"),
        ).sortedWith(compareBy({ it.minuteOfDay }, { it.id.value }))
        start(lines)
        fun assertDisjoint(label: String) {
            val boxes = lines.map { host.top(it.id) to host.top(it.id) + host.heightOf(JournalTimelineTags.card(it.id)) }
            boxes.zipWithNext().forEachIndexed { index, (a, b) ->
                assertTrue("$label: card $index [${a.first}, ${a.second}] vs next ${b.first}", a.second <= b.first + 0.5f)
            }
        }
        assertDisjoint("stack")
        assertTrue(host.heightOf(JournalTimelineTags.card(id(0))) > 10 * 20f * Px)
        rule.onNodeWithText(tall, useUnmergedTree = true).assertExists()
        host.launch { jumpTo(1f) }
        host.frame(3)
        assertDisjoint("ruler")
    }

    @Test
    fun todayWithFewRecordsStartsAtTheBeginning() {
        start(j04, now = minutes(14, 7))
        assertEquals(0f, host.state.offsetPx, 0f)
    }

    @Test
    fun todayPutsTheNowRowOnAThirdOfTheTimeline() {
        val before = (0 until 30).map { jline(it, it * 10, "Before $it") }
        val after = (0 until 30).map { jline(100 + it, minutes(15) + it * 5, "After $it") }
        start(before + after, now = minutes(14, 7))
        val rowTop = host.topOf(JournalTimelineTags.NowRow) - host.topOf(TimelineHostTag)
        assertEquals(600f * Px / 3f, rowTop, Px)
        assertTrue(host.state.offsetPx > 0f)
    }

    @Test
    fun todayStopsAtTheEndWhenThereIsNothingBelowTheNowRow() {
        val before = (0 until 30).map { jline(it, it * 10, "Before $it") }
        start(before, now = minutes(14, 7))
        assertTrue(host.state.maxOffsetPx > 0f)
        assertEquals(host.state.maxOffsetPx, host.state.offsetPx, 0.5f)
    }

    @Test
    fun aPastDayStartsAtTheBeginning() {
        val many = (0 until 60).map { jline(it, it * 20, "Entry $it") }
        start(many, now = null)
        assertEquals(0f, host.state.offsetPx, 0f)
        assertTrue(host.state.maxOffsetPx > 0f)
    }

    @Test
    fun anEmptyDayStartsAtTheBeginning() {
        start(emptyList(), now = null)
        assertEquals(0f, host.state.offsetPx, 0f)
    }

    @Test
    fun theFirstFrameAlreadyHasTheFinalScroll() {
        val before = (0 until 30).map { jline(it, it * 10, "Before $it") }
        val after = (0 until 30).map { jline(100 + it, minutes(15) + it * 5, "After $it") }
        rule.mainClock.autoAdvance = false
        host.show(before + after, nowMinute = minutes(14, 7))
        rule.onRoot().fetchSemanticsNode()
        assertTrue(host.state.initialScrollDone)
        assertTrue("first measured frame is already scrolled: ${host.state.offsetPx}", host.state.offsetPx > 0f)
        assertEquals(host.state.offsetPx, host.state.scrollOffset, 0.5f)
    }

    @Test
    fun noTimelineWhileTheDayIsLoadingAndItAppearsOnTheInitialScroll() {
        val before = (0 until 30).map { jline(it, it * 10, "Before $it") }
        val after = (0 until 30).map { jline(100 + it, minutes(15) + it * 5, "After $it") }
        var lines by mutableStateOf<List<JournalLine>?>(null)
        rule.mainClock.autoAdvance = false
        host.show(emptyList(), content = { timelineState ->
            val bodyState = rememberJournalDayBodyState()
            JournalDayTimeline(
                date = JournalToday,
                today = JournalToday,
                nowMinute = minutes(14, 7),
                lines = lines,
                bodyState = bodyState,
                timelineState = timelineState,
            )
        })
        host.frame(3)
        rule.onNodeWithTag(JournalTimelineTags.Root, useUnmergedTree = true).assertDoesNotExist()
        host.set { lines = before + after }
        host.frame(2)
        rule.onNodeWithTag(JournalTimelineTags.Root, useUnmergedTree = true).assertExists()
        val rowTop = host.topOf(JournalTimelineTags.NowRow) - host.topOf(TimelineHostTag)
        assertEquals(600f * Px / 3f, rowTop, Px)
    }

    @Test
    fun theNowRowStandsBetweenThePastAndTheFutureRecords() {
        start(j04, now = minutes(14, 7))
        rule.onNodeWithText("14:07", useUnmergedTree = true).assertExists()
        val row = host.topOf(JournalTimelineTags.NowRow)
        val rowBottom = row + host.heightOf(JournalTimelineTags.NowRow)
        assertTrue(row >= cardBottom(1))
        assertTrue(rowBottom <= host.top(id(2)))
        assertTrue(host.top(id(1)) > host.top(id(0)))
        assertNotNull(host.state.lastGeometry)
    }

    @Test
    fun theNowPlateFollowsTheClockAndTheRowMovesUnderTheCard() {
        start(j04, now = minutes(14, 7))
        val before = host.topOf(JournalTimelineTags.NowRow)
        host.set { nowMinute = minutes(14, 8) }
        host.frame(2)
        rule.onNodeWithText("14:08", useUnmergedTree = true).assertExists()
        host.set { nowMinute = minutes(15, 30) }
        host.frame(4)
        val middle = host.topOf(JournalTimelineTags.NowRow)
        host.settle()
        host.frame(2)
        val after = host.topOf(JournalTimelineTags.NowRow)
        assertTrue("moved down: $before -> $after", after > before)
        assertTrue("mid-frame $middle between $before and $after", middle > before && middle < after)
        assertTrue(host.topOf(JournalTimelineTags.NowRow) >= cardBottom(2))
    }

    @Test
    fun aPastDayHasNoNowRow() {
        start(j04, now = null)
        rule.onNodeWithTag(JournalTimelineTags.NowRow, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theNowRowLeavesAtMidnightByShrinkingAndTheCardsCloseUp() {
        start(j04, now = minutes(14, 7))
        host.frame(2)
        val full = host.heightOf(JournalTimelineTags.NowRow).toFloat()
        val lastTop = host.top(id(2))
        host.set { nowMinute = null }
        host.frame(4)
        val middle = host.bounds(JournalTimelineTags.NowRow).height
        assertTrue("height $middle between 0 and $full", middle > 0f && middle < full)
        val alpha = host.state.frame.geometry!!.nowWeight
        assertTrue("alpha $alpha between 0 and 1", alpha > 0f && alpha < 1f)
        host.settle()
        host.frame(2)
        rule.onNodeWithTag(JournalTimelineTags.NowRow, useUnmergedTree = true).assertDoesNotExist()
        assertTrue(host.top(id(2)) < lastTop)
    }

    @Test
    fun anEmptyDayShowsTheHintAtTheTopAndItLeavesWithAFade() {
        start(emptyList(), now = null)
        rule.onNodeWithTag(JournalTimelineTags.Hint, useUnmergedTree = true).assertExists()
        val full = host.heightOf(JournalTimelineTags.HintSlot).toFloat()
        assertTrue(host.topOf(JournalTimelineTags.Hint) - host.topOf(TimelineHostTag) < 40f * Px)
        val fullInk = hintInk()
        host.set { entries = listOf(jline(0, minutes(9, 0))) }
        host.frame(3)
        val middle = host.heightOf(JournalTimelineTags.HintSlot).toFloat()
        assertTrue("hint height $middle between 0 and $full", middle > 0f && middle < full)
        val middleInk = hintInk()
        assertTrue("hint ink $middleInk between 0 and $fullInk", middleInk > 0 && middleInk < fullInk)
        host.settle()
        host.frame(2)
        rule.onNodeWithTag(JournalTimelineTags.Hint, useUnmergedTree = true).assertDoesNotExist()
    }

    private fun hintInk(): Int {
        val view = rule.activity.window.decorView
        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        val area = host.bounds(JournalTimelineTags.HintSlot)
        val background = bitmap.getPixel(area.left.toInt() + 1, area.top.toInt() + 1)
        var best = 0
        for (y in area.top.toInt() until area.bottom.toInt()) for (x in area.left.toInt() until area.right.toInt()) {
            val c = bitmap.getPixel(x, y)
            val d = maxOf(
                abs(android.graphics.Color.red(c) - android.graphics.Color.red(background)),
                abs(android.graphics.Color.green(c) - android.graphics.Color.green(background)),
                abs(android.graphics.Color.blue(c) - android.graphics.Color.blue(background)),
            )
            if (d > best) best = d
        }
        return best
    }

    @Test
    fun theFirstCardDoesNotJumpWhenTheHintLeaves() {
        start(emptyList(), now = null)
        host.set { entries = listOf(jline(0, minutes(9, 0))) }
        val tops = mutableListOf<Float>()
        var guard = 0
        do {
            host.frame()
            tops += host.top(id(0))
            guard++
        } while (guard < 300 && rule.onAllNodesWithTag(JournalTimelineTags.Hint, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        host.frame(3)
        tops += host.top(id(0))
        val steps = tops.zipWithNext { a, b -> abs(b - a) }
        assertTrue("the card travelled ${tops.first() - tops.last()}", tops.first() - tops.last() > 8f * Px)
        assertTrue("steps $steps", steps.max() < 4f * Px && steps.drop(steps.size / 2).all { it < Px })
    }

    @Test
    fun todayWithoutRecordsPutsTheHintUnderTheNowRow() {
        start(emptyList(), now = minutes(14, 7))
        val rowBottom = host.topOf(JournalTimelineTags.NowRow) + host.heightOf(JournalTimelineTags.NowRow)
        assertTrue(host.topOf(JournalTimelineTags.Hint) >= rowBottom - 0.5f)
    }

    @Test
    fun theRulerLabelsTheHoursAndKeepsEmptyHoursOneHeight() {
        start(listOf(jline(0, minutes(14, 5)), jline(1, minutes(15, 30)), jline(2, minutes(19, 0))), now = null)
        onTime("15:00").assertCountEquals(0)
        host.launch { jumpTo(1f) }
        host.frame(3)
        onTime("14:00").assertCountEquals(1)
        onTime("15:00").assertCountEquals(1)
        val hour = host.state.lastGeometry!!.let { it.stepTops[17 * 12 + 12] - it.stepTops[17 * 12] }
        assertTrue("an empty hour is $hour px", hour >= 812f * Px / 6f - 1f && hour <= 812f * Px / 4f)
        assertTrue(host.top(id(1)) > host.topOf(JournalTimelineTags.hour(15)))
        val geometry = host.state.lastGeometry!!
        assertTrue(geometry.stepTops[0] >= geometry.viewport)
        assertTrue(geometry.rulerHeight - geometry.stepTops[JournalRulerSteps] >= geometry.viewport)
        onTime("19:00").assertCountEquals(1)
    }

    @Test
    fun aRecordOnTheHalfHourIsBelowTheHourLabelAndAboveTheNext() {
        start(listOf(jline(0, minutes(14, 5)), jline(1, minutes(15, 30))), now = null)
        host.launch { jumpTo(1f) }
        host.frame(3)
        val label15 = host.topOf(JournalTimelineTags.hour(15))
        val label16 = host.topOf(JournalTimelineTags.hour(16))
        val card = host.top(id(1))
        assertTrue(card > label15 && card < label16)
    }

    @Test
    fun theRulerOpensInOneSpringWithTheLabelsFadingIn() {
        start(j04, now = minutes(14, 7))
        val stackGap = host.top(id(2)) - host.top(id(1))
        host.launch { expandAround(id(1)) }
        host.frame(3)
        val middle = host.top(id(2)) - host.top(id(1))
        host.settle()
        host.frame(2)
        val ruler = host.top(id(2)) - host.top(id(1))
        assertTrue("middle $middle between $stackGap and $ruler", middle > stackGap && middle < ruler)
        host.launch { collapseReleased() }
        host.settle()
        host.frame(2)
        onTime("15:00").assertCountEquals(0)
    }

    @Test
    fun theScrollOffsetSurvivesRecreationAndTheRulerDoesNot() {
        val many = (0 until 16).map { jline(it, it * 90, "Entry $it") }
        val restoration = StateRestorationTester(rule)
        var captured: JournalTimelineState? = null
        rule.mainClock.autoAdvance = false
        restoration.setContent {
            TesseraTheme(dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    val state = rememberJournalTimelineState(JournalToday)
                    captured = state
                    Box(Modifier.fillMaxWidth().height(600.dp).testTag(TimelineHostTag)) {
                        JournalTimeline(many, null, state, Modifier.fillMaxSize())
                    }
                }
            }
        }
        rule.mainClock.advanceTimeByFrame()
        rule.onRoot().fetchSemanticsNode()
        val first = captured!!
        rule.runOnUiThread { first.consumeScroll(900f) }
        rule.mainClock.advanceTimeByFrame()
        rule.onRoot().fetchSemanticsNode()
        rule.runOnUiThread { kotlinx.coroutines.runBlocking { first.jumpTo(1f) } }
        repeat(3) {
            rule.mainClock.advanceTimeByFrame()
            rule.onRoot().fetchSemanticsNode()
        }
        val saved = first.offsetPx
        assertTrue(saved > 0f)
        rule.onNodeWithTag(JournalTimelineTags.hour(1), useUnmergedTree = true).assertExists()
        rule.mainClock.autoAdvance = true
        restoration.emulateSavedInstanceStateRestore()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeByFrame()
        rule.onRoot().fetchSemanticsNode()
        val restored = captured!!
        assertTrue("the state identity changed", restored !== first)
        assertEquals(0f, restored.expanded, 0f)
        assertEquals(saved, restored.scrollOffset, 0.5f)
        rule.onNodeWithTag(JournalTimelineTags.hour(1), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theOffsetSavedBeforeTheLiftSurvivesRecreationWhileHeld() {
        val many = (0 until 16).map { jline(it, it * 90, "Entry $it") }
        val restoration = StateRestorationTester(rule)
        var captured: JournalTimelineState? = null
        var scope: kotlinx.coroutines.CoroutineScope? = null
        rule.mainClock.autoAdvance = false
        restoration.setContent {
            TesseraTheme(dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    val state = rememberJournalTimelineState(JournalToday)
                    captured = state
                    scope = androidx.compose.runtime.rememberCoroutineScope()
                    Box(Modifier.fillMaxWidth().height(600.dp).testTag(TimelineHostTag)) {
                        JournalTimeline(many, null, state, Modifier.fillMaxSize())
                    }
                }
            }
        }
        rule.mainClock.advanceTimeByFrame()
        rule.onRoot().fetchSemanticsNode()
        val first = captured!!
        rule.runOnUiThread { first.consumeScroll(400f) }
        repeat(2) {
            rule.mainClock.advanceTimeByFrame()
            rule.onRoot().fetchSemanticsNode()
        }
        assertEquals(400f, first.offsetPx, 0.5f)
        rule.runOnUiThread { scope!!.launch { first.expandAround(id(5)) } }
        repeat(6) {
            rule.mainClock.advanceTimeByFrame()
            rule.onRoot().fetchSemanticsNode()
        }
        assertTrue(first.held)
        assertTrue(first.expanded > 0f)
        rule.mainClock.autoAdvance = true
        restoration.emulateSavedInstanceStateRestore()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeByFrame()
        rule.onRoot().fetchSemanticsNode()
        val restored = captured!!
        assertTrue("the state identity changed", restored !== first)
        assertEquals(400f, restored.scrollOffset, 0.5f)
        assertEquals(0f, restored.expanded, 0f)
        assertFalse(restored.held)
    }

    private val timeLines = listOf(jline(0, minutes(9, 5)), jline(1, minutes(11, 11)), jline(2, minutes(23, 55)))

    private fun timeEdges() = timeLines.map { host.bounds(JournalTimelineTags.time(it.id)).right }

    @Test
    fun entryTimesShareOneRightEdgeAtFortyTwo() {
        start(timeLines)
        val edges = timeEdges()
        assertEquals("edges $edges", 42f * Px, edges.first(), 1f)
        edges.forEach { assertEquals(edges.first(), it, 1f) }
    }

    @Test
    fun entryTimesKeepOneRightEdgeThatFollowsTheAxisAtLargeFont() {
        start(timeLines, fontScale = 1.3f)
        val edges = timeEdges()
        edges.forEach { assertEquals(edges.first(), it, 1f) }
        assertEquals("axis edge 208px minus 42px", 166f, edges.first(), 1f)
    }

    @Test
    fun theAxisEdgeSitsAtFiftySixAndEverythingIsMeasuredFromIt() {
        val lines = listOf(jline(0, minutes(9, 5)), jline(1, minutes(9, 40)))
        start(lines, now = minutes(9, 20))
        val axisEdge = 56f * Px
        assertEquals(axisEdge + 12f * Px, host.bounds(JournalTimelineTags.card(id(0))).left, 1f)
        val dot = host.bounds(JournalTimelineTags.dot(id(0)))
        assertEquals(axisEdge + 0.5f * Px, dot.center.x, 1f)
        assertEquals(46f * Px, host.heightOf(JournalTimelineTags.card(id(0))), Px)
        val cardTop = host.top(id(0))
        assertEquals(23f * Px, dot.center.y - cardTop, Px)
        assertEquals(23f * Px, host.bounds(JournalTimelineTags.time(id(0))).center.y - cardTop, Px)
        assertEquals(24f * Px, host.heightOf(JournalTimelineTags.NowRow), Px)
        val plate = host.bounds(JournalTimelineTags.NowPlate)
        assertEquals(18f * Px, plate.height, Px)
        assertEquals(axisEdge + 2f * Px, plate.right, 1f)
        host.launch { jumpTo(1f) }
        host.frame(3)
        assertEquals(axisEdge - 16f * Px, host.rightOf(JournalTimelineTags.hour(9)), 1f)
    }

    @Test
    fun accessibilityScrollsTheTimelineToACard() {
        val many = (0 until 40).map { jline(it, it * 30, "Entry $it") }
        rule.mainClock.autoAdvance = true
        host.show(many, nowMinute = null)
        rule.waitForIdle()
        val node = rule.onNodeWithTag(JournalTimelineTags.Root, useUnmergedTree = true).fetchSemanticsNode()
        val range = node.config[SemanticsProperties.VerticalScrollAxisRange]
        assertEquals(0f, range.value(), 0f)
        assertTrue(range.maxValue() > 0f)
        rule.onNodeWithTag(JournalTimelineTags.card(id(39)), useUnmergedTree = true).performScrollTo()
        rule.waitForIdle()
        rule.onNodeWithTag(JournalTimelineTags.card(id(39)), useUnmergedTree = true).assertIsDisplayed()
        assertTrue(host.state.offsetPx > 0f)
        assertTrue(node.config.contains(SemanticsActions.ScrollBy))
    }

    @Test
    fun twentyThreeFiftyFiveStaysOnOneLineAtLargeFont() {
        start(listOf(jline(0, minutes(23, 55), "Late"), jline(1, minutes(9, 5), "Early")).sortedBy { it.minuteOfDay }, fontScale = 1.3f)
        val node = rule.onNodeWithTag(JournalTimelineTags.time(id(0)), useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        assertEquals(1, results.single().lineCount)
        val r = results.single()
        assertTrue("text ${r.multiParagraph.maxIntrinsicWidth} fits ${r.layoutInput.constraints.maxWidth}", r.multiParagraph.maxIntrinsicWidth <= r.layoutInput.constraints.maxWidth)
        assertTrue(r.size.height >= r.multiParagraph.height)
        val time = host.bounds(JournalTimelineTags.time(id(0)))
        val card = host.bounds(JournalTimelineTags.card(id(0)))
        assertTrue("time ${time.right} stays left of the card ${card.left}", time.right <= card.left)
    }

    @Test
    fun theTimelineStartsUnderTheStripAndTheAnchoredCardStands() {
        val lines = (0 until 20).map { jline(it, it * 60, "Entry $it") }
        var bodyState: JournalDayBodyState? = null
        var timelineState: JournalTimelineState? = null
        rule.mainClock.autoAdvance = false
        host.show(emptyList(), height = 700.dp, content = { _ ->
            val body = rememberJournalDayBodyState()
            val timeline = rememberJournalTimelineState(JournalToday)
            bodyState = body
            timelineState = timeline
            JournalDayBody(
                date = JournalToday,
                today = JournalToday,
                byDate = mapOf(JournalToday to lines),
                onDateChange = {},
                state = body,
                timeline = { day, s ->
                    JournalDayTimeline(day, JournalToday, 600, lines, s, timelineState = timeline)
                },
            )
        })
        host.frame(4)
        val card = id(3)
        rule.runOnUiThread { timelineState!!.anchorAt(card) }
        host.frame(2)
        val reference = host.top(card)
        listOf(0.75f, 0.5f, 0.25f, 0f, 0.5f, 1f).forEach { target ->
            host.launch { bodyState!!.animateStripReveal(target) }
            repeat(40) {
                host.frame()
                val blockBottom = if (bodyState!!.stripReveal > 0f) host.bounds(JournalDayTags.Block).bottom else 0f
                val timelineTop = host.topOf(JournalTimelineTags.Root)
                assertEquals("timeline starts right under the strip at reveal ${bodyState!!.stripReveal}", blockBottom, timelineTop, Px)
                assertEquals("card stands at reveal ${bodyState!!.stripReveal}", reference, host.top(card), Px)
            }
        }
    }
}
