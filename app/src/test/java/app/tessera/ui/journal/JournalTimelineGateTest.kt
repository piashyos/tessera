package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tessera.domain.model.JournalEntryId
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private class GateRow(val frame: Int, val p: Float, val offset: Float, val top: Float, val deviation: Float)

private const val OneDp = 3f

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h812dp-port-xxhdpi")
class JournalTimelineGateTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { TimelineHost(rule) }

    private val longText = "A longer entry that wraps over a couple of lines so that the cards differ in height."

    private val day = listOf(
        jline(0, minutes(0, 0), "Midnight"),
        jline(1, minutes(0, 5), longText),
        jline(2, minutes(2, 5)),
        jline(3, minutes(5, 0), longText),
        jline(4, minutes(7, 0)),
        jline(5, minutes(9, 15), longText),
        jline(6, minutes(10, 0)),
        jline(7, minutes(12, 5), longText),
        jline(8, minutes(14, 5)),
        jline(9, minutes(16, 0), longText),
        jline(10, minutes(20, 0)),
        jline(11, minutes(23, 55), "Last minute"),
    )

    private val shortDay = listOf(
        jline(0, minutes(13, 20), longText),
        jline(1, minutes(14, 5)),
        jline(2, minutes(15, 30)),
    )

    private fun id(n: Int) = JournalEntryId("e$n")

    private fun start(entries: List<JournalLine>, scrollTo: Float = 0f, topPadding: Dp = 0.dp) {
        rule.mainClock.autoAdvance = false
        host.topPadding = topPadding
        host.show(entries)
        host.frame(3)
        if (scrollTo != 0f) {
            rule.runOnUiThread { host.state.consumeScroll(scrollTo) }
            host.frame(4)
        }
    }

    private fun scrollToEnd() {
        rule.runOnUiThread { host.state.consumeScroll(1e7f) }
        host.frame(2)
    }

    private fun drive(anchorId: JournalEntryId, reference: Float, run: suspend JournalTimelineState.() -> Unit): List<GateRow> {
        val rows = mutableListOf<GateRow>()
        var done = false
        rule.runOnUiThread {
            host.scope.launch {
                host.state.run()
                done = true
            }
        }
        var index = 0
        while (!done && index < 300) {
            host.frame()
            val top = host.top(anchorId)
            rows += GateRow(index, host.state.expanded, host.state.offsetPx, top, top - reference)
            index++
        }
        host.frame(2)
        val top = host.top(anchorId)
        rows += GateRow(index, host.state.expanded, host.state.offsetPx, top, top - reference)
        assertTrue("animation finished", done)
        return rows
    }

    private fun dump(name: String, rows: List<GateRow>) {
        val out = File("build/journal-gate")
        out.mkdirs()
        File(out, "$name.md").writeText(
            buildString {
                appendLine("| кадр | p | смещение, px | верх карточки, px | отклонение, dp |")
                appendLine("| --- | --- | --- | --- | --- |")
                rows.forEach {
                    appendLine("| ${it.frame} | ${"%.3f".format(it.p)} | ${"%.1f".format(it.offset)} | ${"%.1f".format(it.top)} | ${"%+.2f".format(it.deviation / OneDp)} |")
                }
            },
        )
    }

    private fun assertHolds(name: String, rows: List<GateRow>) {
        dump(name, rows)
        val middle = rows.count { it.p > 0.02f && it.p < 0.98f }
        assertTrue("$name: frames with 0<p<1 = $middle", middle >= 10)
        val distinctP = rows.map { (it.p * 1000).toInt() }.distinct().size
        assertTrue("$name: p changes from frame to frame ($distinctP)", distinctP >= 10)
        rows.forEach {
            assertTrue("$name frame ${it.frame} p=${it.p}: deviation ${it.deviation / OneDp}dp", abs(it.deviation) <= OneDp)
        }
    }

    private fun expandAndCollapse(name: String, entries: List<JournalLine>, anchor: Int, atEnd: Boolean = false) {
        start(entries)
        if (atEnd) scrollToEnd()
        val reference = host.top(id(anchor))
        val neighbour = id(if (anchor == entries.lastIndex) 0 else entries.lastIndex)
        val neighbourRest = host.top(neighbour)
        val expand = drive(id(anchor), reference) { expandAround(id(anchor)) }
        assertHolds("$name-expand", expand)
        assertEquals(1f, host.state.expanded, 0f)
        assertTrue("$name: the ruler moves the neighbour", abs(host.top(neighbour) - neighbourRest) > 20 * OneDp)
        val collapse = drive(id(anchor), reference) { collapseReleased() }
        assertHolds("$name-collapse", collapse)
        assertEquals(0f, host.state.expanded, 0f)
        assertFalse(host.state.held)
    }

    @Test
    fun middleCardStaysUnderTheFingerWhileExpandingAndCollapsing() = expandAndCollapse("middle", day, 5, atEnd = false)

    @Test
    fun firstCardOfTheDayStays() = expandAndCollapse("first", day, 0)

    @Test
    fun lastCardOfTheDayStays() = expandAndCollapse("last", day, 11, atEnd = true)

    @Test
    fun entryJustAfterMidnightStays() = expandAndCollapse("after-midnight", day, 1)

    @Test
    fun entryJustBeforeTheEndOfTheDayStays() = expandAndCollapse("before-end", day, 10, atEnd = true)

    @Test
    fun shortDayMiddleCardStays() = expandAndCollapse("short-middle", shortDay, 1)

    @Test
    fun shortDayFirstCardStays() = expandAndCollapse("short-first", shortDay, 0)

    @Test
    fun shortDayLastCardStays() = expandAndCollapse("short-last", shortDay, 2)

    @Test
    fun firstStackCardReleasedLowerGoesBackWithoutAJump() = releasedLowerGoesBack(0.dp)

    @Test
    fun firstStackCardReleasedLowerGoesBackWithoutAJumpWhenTheTimelineIsLowerInTheRoot() = releasedLowerGoesBack(100.dp)

    private fun releasedLowerGoesBack(topPadding: Dp) {
        start(shortDay, topPadding = topPadding)
        val first = id(0)
        val restTop = host.top(first)
        drive(first, restTop) { expandAround(first) }
        val dragged = restTop + 300 * OneDp
        rule.runOnUiThread { host.state.anchorAt(first, dragged) }
        host.frame(2)
        assertEquals(dragged, host.top(first), OneDp)
        val rows = drive(first, restTop) { collapseReleased() }
        dump("j14-collapse", rows)
        val tops = rows.map { it.top }
        tops.zipWithNext().forEachIndexed { index, (a, b) ->
            assertTrue("frame $index: $a -> $b is not monotone", b <= a + 0.5f)
        }
        assertTrue("moved down to up through intermediate frames", rows.count { it.p in 0.05f..0.95f } >= 10)
        assertEquals(restTop, tops.last(), OneDp)
        assertEquals(0f, host.state.offsetPx, 0.5f)
        assertEquals(0f, host.state.expanded, 0f)
        assertFalse(host.state.held)
        val stepSizes = tops.zipWithNext { a, b -> a - b }
        assertTrue("no jump: biggest step ${stepSizes.max()}", stepSizes.max() < (dragged - restTop) / 4)
    }

    private fun liftMoveAndRelease(cancelled: Boolean): Pair<Float, Float> {
        start(day, scrollTo = 400f)
        val saved = host.state.offsetPx
        val card = id(5)
        drive(card, host.top(card)) { expandAround(card) }
        rule.runOnUiThread { host.state.anchorAt(card, host.top(card) + 200 * OneDp) }
        host.frame(2)
        assertTrue("the lift moved the offset away from $saved: ${host.state.offsetPx}", abs(host.state.offsetPx - saved) > 50 * OneDp)
        drive(card, host.top(card)) { collapseReleased(cancelled = cancelled) }
        assertFalse(host.state.held)
        return saved to host.state.offsetPx
    }

    @Test
    fun cancelledLiftReturnsToTheOffsetSavedBeforeTheLift() {
        val (saved, restored) = liftMoveAndRelease(cancelled = true)
        assertEquals(saved, restored, 0.5f)
    }

    @Test
    fun releasedLiftDoesNotReturnToTheOffsetSavedBeforeTheLift() {
        val (saved, restored) = liftMoveAndRelease(cancelled = false)
        assertTrue("released offset $restored differs from saved $saved", abs(restored - saved) > 10 * OneDp)
    }

    @Test
    fun theStripRevealKeepsTheAnchoredCardStanding() = stripRevealKeepsTheCard(0.dp)

    @Test
    fun theStripRevealKeepsTheAnchoredCardStandingWhenTheTimelineIsLowerInTheRoot() = stripRevealKeepsTheCard(100.dp)

    private fun stripRevealKeepsTheCard(topPadding: Dp) {
        start(day, scrollTo = 400f, topPadding = topPadding)
        val card = id(5)
        rule.runOnUiThread { host.state.anchorAt(card) }
        host.frame(2)
        val reference = host.top(card)
        val topsAtReveal = mutableListOf<Float>()
        listOf(0f, 40f * OneDp, 80f * OneDp, 120f * OneDp, 60f * OneDp).forEach { slotTop ->
            host.set { this.slotTop = slotTop }
            host.frame(2)
            topsAtReveal += host.top(card)
        }
        topsAtReveal.forEach { assertEquals(reference, it, OneDp) }
    }

    @Test
    fun theTicksAndTheHourLabelsTravelBetweenTheStackAndTheRuler() {
        start(shortDay)
        val card = id(0)
        rule.runOnUiThread { host.state.anchorAt(card) }
        host.launch { jumpTo(0.5f) }
        host.frame(3)
        assertEquals(0.5f, host.state.expanded, 0f)
        val bottom = host.top(card) + host.heightOf(JournalTimelineTags.card(card))
        val next = host.top(id(1))
        val label = host.bounds(JournalTimelineTags.hour(14)).center.y
        assertTrue("label $label between $bottom and $next", label > bottom && label < next)
        val hour = host.topOf(JournalTimelineTags.hour(17)) - host.topOf(JournalTimelineTags.hour(16))
        assertEquals("an empty hour at p=0.5", 72f * OneDp, hour, OneDp)
    }
}
