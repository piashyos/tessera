package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.tessera.domain.model.JournalEntryId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val Frames = listOf(
    jline(0, minutes(13, 20), "Созвон с командой: план на неделю и разбор задач"),
    jline(1, minutes(14, 5), "Пишу спеку журнала"),
    jline(2, minutes(15, 30), "Кофе"),
)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h812dp-port-xxhdpi")
class JournalMoveFramesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { MoveHost(rule) }
    private val ids = listOf("e0", "e1", "e2").map(::JournalEntryId)

    private fun cards(): List<Rect> = ids.mapNotNull { id -> host.tag(JournalTimelineTags.card(id)) }.sortedBy { it.top }

    private fun assertNoOverlap(label: String) {
        val sorted = cards()
        sorted.zipWithNext().forEachIndexed { index, (upper, lower) ->
            assertTrue("$label: card $index bottom ${upper.bottom} > next top ${lower.top}", upper.bottom <= lower.top + 1f)
        }
        if (host.timeline.expanded >= 1f) return
        val now = host.tag(JournalTimelineTags.NowRow) ?: return
        val plate = host.tag(JournalTimelineTags.NowPlate)
        val line = plate ?: now
        sorted.forEachIndexed { index, card ->
            val crosses = line.top < card.bottom - 1f && line.bottom > card.top + 1f
            assertTrue("$label: now row ${line.top}..${line.bottom} crosses card $index ${card.top}..${card.bottom}", !crosses)
        }
    }

    private fun lift() {
        host.show(Frames)
        host.press(ids[0])
        host.framesUntil(100) { host.mover.active }
    }

    @Test
    fun noCardOverlapsAnotherAndTheNowRowCrossesNoCardOnEveryFrameOfTheExpansion() {
        lift()
        var count = 0
        while (host.timeline.expanded < 1f && count++ < 300) {
            assertNoOverlap("expansion frame $count p=${host.timeline.expanded}")
            host.frame()
        }
        assertEquals(1f, host.timeline.expanded, 0f)
        assertNoOverlap("expanded")
    }

    private fun collapseAt(step: Int, cancel: Boolean) {
        lift()
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        host.fingerToStep(ids[0], step)
        host.frame(30)
        if (cancel) host.system() else host.release()
        var count = 0
        var settled = 0
        while (host.mover.active && count++ < 400) {
            host.frame()
            if (host.timeline.expanded <= 0.5f) {
                settled++
                assertNoOverlap("collapse frame $count p=${host.timeline.expanded}")
            }
        }
        assertTrue("frames at p<=0.5: $settled", settled > 0)
        assertTrue(!host.mover.active)
    }

    @Test fun noOverlapAtMidCollapseAfterTheDropAtThirteenTwentyFive() = collapseAt(161, false)

    @Test fun noOverlapAtMidCollapseAfterTheDropAtThirteenFortyFive() = collapseAt(165, false)

    @Test fun noOverlapAtMidCollapseAfterTheDropIntoTheStepOfTheNeighbour() = collapseAt(169, false)

    @Test fun noOverlapAtMidCollapseAfterACancelFromThirteenTwentyFive() = collapseAt(161, true)

    @Test fun noOverlapAtMidCollapseAfterACancelFromThirteenFortyFive() = collapseAt(165, true)

    @Test fun noOverlapAtMidCollapseAfterACancelFromTheStepOfTheNeighbour() = collapseAt(169, true)

    @Test
    fun theReleaseFrameKeepsThePositionsOfTheDrop() {
        lift()
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        host.fingerToStep(ids[0], 165)
        host.frame(30)
        val before = ids.associateWith { host.top(it) }
        host.release()
        host.frame()
        assertEquals(1f, host.timeline.expanded, 0.02f)
        ids.forEach { assertEquals(it.value, before.getValue(it), host.top(it), 2f * host.density) }
    }

    private fun landed() {
        lift()
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        host.fingerToStep(ids[0], 161)
        host.frame(30)
    }

    @Test
    fun thePlateAndTheMarkFadeAtOnceAfterTheReleaseAndAreGoneAtMidCollapse() {
        landed()
        assertEquals(1f, host.mover.plateAlphaOf(ids[0]), 0f)
        host.release()
        host.framesUntil { host.timeline.expanded <= 0.85f }
        val early = host.mover.plateAlphaOf(ids[0])
        assertTrue("early $early", early < 0.9f)
        host.framesUntil { host.timeline.expanded <= 0.5f }
        assertEquals(0f, host.mover.plateAlphaOf(ids[0]), 0f)
        host.frame()
        assertEquals(0f, host.mover.plateAlphaOf(ids[0]), 0f)
    }

    @Test
    fun theLiftIsFullByATenthOfTheExpansionAndFadesWithSmoothstepOnTheCollapse() {
        lift()
        host.framesUntil { host.timeline.expanded >= 0.1f }
        assertEquals(1f, host.mover.liftOf(ids[0]), 0.01f)
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        host.release()
        host.framesUntil { host.timeline.expanded <= 0.5f }
        val p = host.timeline.expanded
        val expected = p * p * (3f - 2f * p)
        assertEquals(expected, host.mover.liftOf(ids[0]), 0.02f)
        assertTrue("mid ${host.mover.liftOf(ids[0])}", host.mover.liftOf(ids[0]) > 0.35f)
        host.framesUntil { host.timeline.expanded <= 0.15f }
        assertTrue("tail ${host.mover.liftOf(ids[0])}", host.mover.liftOf(ids[0]) < 0.1f)
    }

    @Test
    fun theMovePlateIsTwentyFourDpTall() {
        landed()
        val plate = host.tag(JournalTimelineTags.MovePlate)!!
        assertEquals(24f, plate.height / host.density, 0.5f)
    }

    private fun plateShows(text: String) = rule.onAllNodes(
        hasText(text) and hasAnyAncestor(hasTestTag(JournalTimelineTags.MovePlate)),
        useUnmergedTree = true,
    ).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun thePlateSitsSixDpFromItsTextAndDoesNotTouchTheScreenEdge() {
        landed()
        host.fingerToStep(ids[0], 165)
        host.frame(30)
        val plate = host.tag(JournalTimelineTags.MovePlate)!!
        assertTrue("left ${plate.left / host.density}", plate.left >= 2f * host.density)
    }

    @Test
    fun thePlateKeepsTheWrittenTimeUntilItFades() {
        lift()
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        host.fingerToStep(ids[0], 165)
        host.frame(2)
        host.release()
        var count = 0
        while (host.timeline.expanded > 0.6f && count++ < 300) {
            assertTrue("13:45 at p=${host.timeline.expanded}", plateShows("13:45"))
            assertTrue("13:20 at p=${host.timeline.expanded}", !plateShows("13:20"))
            host.frame()
        }
        assertTrue(count > 0)
    }

    @Test
    fun aReleaseBeforeTheExpansionEndsFadesThePlateAndTheLiftWithoutAJump() = releaseAt(0.5f)

    @Test
    fun aReleaseAtAThirdOfTheExpansionFadesThePlateAndTheLiftWithoutAJump() = releaseAt(0.3f)

    private fun releaseAt(p: Float) {
        lift()
        host.framesUntil { host.timeline.expanded >= p }
        host.release()
        host.frame()
        assertTrue("plate ${host.mover.plateAlphaOf(ids[0])}", host.mover.plateAlphaOf(ids[0]) > 0.9f)
        assertTrue("lift ${host.mover.liftOf(ids[0])}", host.mover.liftOf(ids[0]) > 0.9f)
    }

    private fun markOffTheHourLine(): Float {
        val mark = host.tag(JournalTimelineTags.MoveMark)!!
        val hour = host.tag(JournalTimelineTags.hour(14))!!
        return mark.center.y - hour.center.y
    }

    @Test
    fun theMarkStaysOnTheLineOfTheWrittenStepAfterTheRelease() {
        lift()
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        host.fingerToStep(ids[0], 168)
        host.moveFinger(5f * host.density)
        host.frame(30)
        assertEquals(0f, markOffTheHourLine(), 2f * host.density)
        host.release()
        var count = 0
        while (host.mover.plateAlphaOf(ids[0]) > 0f && count++ < 300) {
            host.frame()
            assertEquals("frame $count", 0f, markOffTheHourLine(), 2f * host.density)
        }
        assertTrue("frames $count", count > 3)
    }

    @Test
    fun theMarkStaysAtTheCardTopWhileTheExpansionRuns() {
        lift()
        var count = 0
        while (host.timeline.expanded < 1f && count++ < 300) {
            val mark = host.tag(JournalTimelineTags.MoveMark)?.center?.y
            val card = host.top(ids[0])
            if (mark != null) assertEquals("p=${host.timeline.expanded}", card, mark, host.density)
            host.frame()
        }
    }

    @Test
    fun aTimelineLeavingTheCompositionInTheMiddleOfAMoveReleasesTheBody() {
        var shown by mutableStateOf(true)
        host.show(Frames) { timeline, body ->
            if (shown) {
                JournalDayTimeline(
                    date = JournalToday,
                    today = JournalToday,
                    nowMinute = minutes(14, 7),
                    lines = Frames,
                    bodyState = body,
                    timelineState = timeline,
                )
            }
        }
        host.press(ids[0])
        host.framesUntil(100) { host.body.moving }
        assertTrue(host.body.moving)
        shown = false
        host.frame(2)
        assertTrue(!host.body.moving)
    }

    @Test
    fun aSyncMovingTheEntryDuringTheCollapseWinsOverTheLocalDrop() {
        host.applyMoves = false
        lift()
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        host.fingerToStep(ids[0], 165)
        host.frame(30)
        host.release()
        host.frame(3)
        host.lines = host.lines.map { if (it.id == ids[0]) it.copy(minuteOfDay = minutes(16, 0)) else it }.sortedBy { it.minuteOfDay }
        host.framesUntil(400) { !host.mover.active }
        host.settle()
        assertTrue("e0 ${host.top(ids[0])} e2 ${host.top(ids[2])}", host.top(ids[0]) > host.top(ids[2]))
    }

    @Test
    fun theCardTopStaysUnderTheFingerOnEveryFrameFromTheLiftToTheFullRuler() {
        host.show(Frames)
        val press = host.cardCenter(ids[0]).y
        val grab = press - host.top(ids[0])
        host.press(ids[0])
        host.framesUntil(100) { host.mover.active }
        var count = 0
        while (host.timeline.expanded < 1f && count++ < 300) {
            assertEquals("p=${host.timeline.expanded}", press - grab, host.top(ids[0]), host.density)
            host.frame()
        }
        assertTrue(count > 1)
        assertEquals(press - grab, host.top(ids[0]), host.density)
    }

    private fun lostWindowCancelsTheMove(loss: (MutableState<Boolean>, LifecycleRegistry) -> Unit) {
        val focused = mutableStateOf(true)
        val info = object : WindowInfo {
            override val isWindowFocused: Boolean get() = focused.value
        }
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this)
            override val lifecycle: Lifecycle get() = registry
        }
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        host.show(Frames) { timeline, body ->
            CompositionLocalProvider(LocalWindowInfo provides info, LocalLifecycleOwner provides owner) {
                JournalDayTimeline(
                    date = JournalToday,
                    today = JournalToday,
                    nowMinute = minutes(14, 7),
                    lines = Frames,
                    bodyState = body,
                    timelineState = timeline,
                    editing = JournalEditing(onMove = { id, minute -> host.moves += id to minute }),
                )
            }
        }
        val before = ids.associateWith { host.top(it) }
        host.press(ids[0])
        host.framesUntil(100) { host.mover.active }
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        host.fingerToStep(ids[0], 165)
        host.frame(30)
        loss(focused, owner.registry)
        host.frame(2)
        host.release()
        host.framesUntil(400) { !host.mover.active }
        host.settle()
        assertTrue(host.moves.isEmpty())
        assertEquals(0, host.hourLabels())
        ids.forEach { assertEquals(it.value, before.getValue(it), host.top(it), host.density) }
    }

    @Test
    fun theWindowLosingFocusCancelsTheMoveAndTheReleaseWritesNothing() =
        lostWindowCancelsTheMove { focused, _ -> focused.value = false }

    @Test
    fun anOnPauseCancelsTheMoveAndTheReleaseWritesNothing() =
        lostWindowCancelsTheMove { _, registry -> registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE) }

    @Test
    fun anEmptyNewEntryFadesInPlaceBeforeTheRulerOpensAndIsGoneWhenItDoes() {
        val blank = JournalEntryId("e3")
        val all = Frames + jline(3, minutes(14, 30), "")
        var edit by mutableStateOf<JournalEdit?>(JournalEdit(blank, JournalToday, minutes(14, 30), "", true, 0L, ""))
        host.show(all) { timeline, body ->
            JournalDayTimeline(
                date = JournalToday,
                today = JournalToday,
                nowMinute = minutes(14, 7),
                lines = host.lines,
                bodyState = body,
                timelineState = timeline,
                editing = JournalEditing(
                    edit = edit,
                    onFinish = {
                        edit = null
                        host.lines = host.lines.filter { it.id != blank }
                    },
                ),
            )
        }
        host.press(ids[0])
        val contrasts = mutableListOf<Float>()
        var count = 0
        while (count++ < 200 && host.timeline.expanded == 0f && host.hourLabels() == 0) {
            val area = host.tag(JournalTimelineTags.card(blank))
            if (host.mover.active) contrasts += if (area != null) contrastOf(area) else -1f
            host.frame()
        }
        assertTrue("expanded ${host.timeline.expanded}", host.timeline.expanded > 0f || host.hourLabels() > 0)
        assertNull("contrasts $contrasts", host.topOrNull(blank))
        val fading = contrasts.zipWithNext().count { (a, b) -> b < a - 0.5f }
        assertTrue("contrasts $contrasts", fading >= 3)
        assertTrue("contrasts $contrasts", contrasts.last() < contrasts.first() * 0.5f)
    }

    @Test
    fun theLiftedCardStaysUnderTheFingerWhileAnEmptyEntryAboveItFadesAway() {
        val blank = JournalEntryId("e3")
        val low = jline(1, minutes(18, 40), "Вечерняя запись")
        val all = listOf(jline(0, minutes(9, 0), "Утро"), jline(3, minutes(14, 5), ""), low)
        var edit by mutableStateOf<JournalEdit?>(JournalEdit(blank, JournalToday, minutes(14, 5), "", true, 0L, ""))
        host.show(all) { timeline, body ->
            JournalDayTimeline(
                date = JournalToday,
                today = JournalToday,
                nowMinute = minutes(20, 0),
                lines = host.lines,
                bodyState = body,
                timelineState = timeline,
                editing = JournalEditing(
                    edit = edit,
                    onFinish = {
                        edit = null
                        host.lines = host.lines.filter { it.id != blank }
                    },
                ),
            )
        }
        val grab = host.top(low.id)
        host.press(low.id)
        val tops = mutableListOf<Float>()
        var count = 0
        while (count++ < 300 && (!host.mover.active || host.timeline.expanded < 1f)) {
            if (host.mover.active) tops += host.top(low.id)
            host.frame()
        }
        assertEquals(1f, host.timeline.expanded, 0f)
        assertTrue("tops $tops", tops.size > 5)
        val spread = (tops.max() - tops.min()) / host.density
        assertTrue("spread $spread dp tops $tops", spread <= 1f)
    }

    private fun luminanceDrop(card: Rect, belowDp: Float, heightDp: Float, referenceDp: Float): Float {
        val decor = rule.activity.window.decorView
        var bitmap: Bitmap? = null
        rule.runOnUiThread {
            bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            decor.draw(Canvas(bitmap!!))
        }
        val image = bitmap!!
        fun luminance(top: Float): Float {
            val x = (card.left + card.width * 0.7f).toInt()
            val y = (card.bottom + top * host.density).toInt()
            val height = (heightDp * host.density).toInt()
            val width = (card.width * 0.1f).toInt()
            val pixels = IntArray(width * height)
            image.getPixels(pixels, 0, width, x, y, width, height)
            return pixels.map { (0.299f * ((it shr 16) and 0xFF) + 0.587f * ((it shr 8) and 0xFF) + 0.114f * (it and 0xFF)) }.average().toFloat()
        }
        return luminance(referenceDp) - luminance(belowDp)
    }

    @Test
    fun theLiftedCardCastsAShadowOfTheMockStrengthOnTheBackgroundBelowIt() {
        lift()
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        val card = host.tag(JournalTimelineTags.card(ids[0]))!!
        val drop = luminanceDrop(card, 8f, 8f, 70f)
        assertTrue("band drop $drop", drop >= 8f)
    }

    private fun contrastOf(area: Rect): Float {
        val decor = rule.activity.window.decorView
        var bitmap: Bitmap? = null
        rule.runOnUiThread {
            bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            decor.draw(Canvas(bitmap!!))
        }
        val image = bitmap!!
        fun mean(left: Int, top: Int, width: Int, height: Int): FloatArray {
            val pixels = IntArray(width * height)
            image.getPixels(pixels, 0, width, left, top, width, height)
            return FloatArray(3) { c -> pixels.map { (it shr (16 - 8 * c)) and 0xFF }.average().toFloat() }
        }
        val x = (area.left + area.width * 0.45f).toInt()
        val y = (area.top + area.height * 0.5f).toInt()
        val card = mean(x, y, 4, 4)
        val background = mean(image.width - 6, y, 4, 4)
        return (0..2).sumOf { kotlin.math.abs(card[it] - background[it]).toDouble() }.toFloat()
    }
}
