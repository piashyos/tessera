package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.swipeUp
import app.tessera.core.ui.theme.TesseraElevation
import app.tessera.domain.model.JournalEntryId
import app.tessera.ui.journal.components.LiftElevation
import app.tessera.ui.journal.components.LiftScale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val LONG = List(35) { jline(it, it * 40, "Запись $it") }

private val FIVE = listOf(
    jline(0, minutes(13, 20), "Созвон с командой"),
    jline(1, minutes(14, 5), "Пишу спеку журнала"),
    jline(2, minutes(14, 40), "Кофе"),
    jline(3, minutes(15, 30), "Обед"),
    jline(4, minutes(16, 10), "Прогулка"),
)

private val J04 = listOf(
    jline(0, minutes(13, 20), "Созвон с командой: план на неделю и разбор задач и ещё немного текста, чтобы было две строки"),
    jline(1, minutes(14, 5), "Пишу спеку журнала"),
    jline(2, minutes(15, 30), "Кофе"),
)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h812dp-port-xxhdpi")
class JournalMoveTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { MoveHost(rule) }

    private fun id(n: Int) = JournalEntryId("e$n")

    private fun plate(text: String) = rule.onNode(
        hasText(text) and hasAnyAncestor(hasTestTag(JournalTimelineTags.MovePlate)),
        useUnmergedTree = true,
    )

    private fun lift(entry: Int = 0) {
        host.press(id(entry))
        host.holdUntilLifted()
    }

    @Test
    fun aLongPressLiftsTheCardAndTheRulerOpensAroundIt() {
        host.show(J04)
        val before = host.top(id(0))
        lift()
        host.frame(2)
        assertEquals(1, host.haptic.count(HapticFeedbackType.LongPress))
        val tops = mutableListOf<Float>()
        val lower = mutableListOf<Float>()
        var p = 0f
        repeat(80) {
            host.frame()
            tops += host.top(id(0))
            lower += host.top(id(2))
            p = host.timeline.expanded
        }
        tops.forEach { assertEquals(before, it, host.density) }
        assertTrue("p $p", p >= 1f)
        assertTrue(lower.zipWithNext().all { (a, b) -> b >= a - 0.5f })
        assertTrue(lower.last() > lower.first() + 100f)
        assertEquals(0, host.haptic.count(HapticFeedbackType.TextHandleMove))
        plate("13:20").assertExists()
        assertTrue(host.hourLabels() > 3)
    }

    private fun liftAndOpen(entry: Int = 0) {
        lift(entry)
        host.frame(80)
        assertTrue(host.timeline.expanded >= 1f)
    }

    @Test
    fun theTargetFollowsTheFingerInFiveMinuteSteps() {
        host.show(J04)
        liftAndOpen()
        host.fingerToStep(id(0), 163)
        host.frame(2)
        plate("13:35").assertExists()
        assertEquals(1, host.haptic.count(HapticFeedbackType.TextHandleMove))
        host.fingerToStep(id(0), 164)
        host.frame(2)
        plate("13:40").assertExists()
        assertEquals(2, host.haptic.count(HapticFeedbackType.TextHandleMove))
        host.fingerToStep(id(0), 164)
        host.frame(2)
        assertEquals(2, host.haptic.count(HapticFeedbackType.TextHandleMove))
    }

    @Test
    fun releaseWritesTheChosenTimeAndTheRulerCollapses() {
        host.show(J04)
        liftAndOpen()
        host.fingerToStep(id(0), 165)
        host.frame(2)
        host.release()
        host.settle()
        assertEquals(listOf(id(0) to minutes(13, 45)), host.moves)
        assertEquals(0f, host.timeline.expanded, 0f)
        assertEquals(0, host.hourLabels())
    }

    @Test
    fun releaseOnTheSameStepWritesNothing() {
        host.show(J04)
        liftAndOpen()
        host.moveFinger(2f)
        host.release()
        host.settle()
        assertTrue(host.moves.isEmpty())
        assertEquals(0f, host.timeline.expanded, 0f)
    }

    @Test
    fun releaseBeforeTheRulerOpensWritesNothing() {
        host.show(J04)
        lift()
        host.frame(2)
        host.moveFinger(400f)
        host.release()
        host.settle()
        assertTrue(host.moves.isEmpty())
        assertEquals(0f, host.timeline.expanded, 0f)
    }

    @Test
    fun aSystemCancelKeepsTheOldTimeAndRestoresThePosition() {
        host.show(J04)
        val before = host.top(id(0))
        val lower = host.top(id(2))
        liftAndOpen()
        host.fingerToStep(id(0), 190)
        host.frame(2)
        host.system()
        host.settle()
        assertTrue(host.moves.isEmpty())
        assertEquals(0f, host.timeline.expanded, 0f)
        assertEquals(before, host.top(id(0)), host.density)
        assertEquals(lower, host.top(id(2)), host.density)
        assertEquals(0, host.hourLabels())
    }

    @Test
    fun aScrollStartedOnACardNeitherMovesNorEdits() {
        host.show(J04)
        rule.onNodeWithTag(JournalTimelineTags.card(id(1)), useUnmergedTree = true).performTouchInput { swipeUp() }
        assertEquals(0, host.haptic.count(HapticFeedbackType.LongPress))
        assertTrue(!host.mover.active)
        host.settle()
        assertTrue(host.moves.isEmpty())
        assertTrue(host.started.isEmpty())
        assertEquals(0f, host.timeline.expanded, 0f)
    }

    @Test
    fun aReleaseInTheFrameOfTheLiftDoesNotTapTheFreeSpace() {
        host.show(J04)
        host.press(id(0))
        host.framesUntil(100) { host.mover.active }
        assertTrue(host.mover.active)
        host.release()
        host.settle()
        assertEquals(0, host.freeTaps)
        assertTrue(host.started.isEmpty())
        assertTrue(host.moves.isEmpty())
    }

    @Test
    fun releaseWithoutMovementDoesNotOpenEditing() {
        host.show(J04)
        liftAndOpen()
        host.release()
        host.settle()
        assertTrue(host.started.isEmpty())
        assertTrue(host.moves.isEmpty())
    }

    @Test
    fun holdingAtTheBottomEdgeScrollsTheRulerAndStopsAtTheLastStep() {
        host.show(J04)
        liftAndOpen()
        val viewport = rule.onRoot().fetchSemanticsNode().size.height.toFloat()
        val startRoot = host.cardCenter(id(0)).y
        host.moveFinger(viewport - startRoot - 8f)
        host.frame(60)
        val mid = host.timeline.targetStep()
        assertTrue("mid $mid", (mid ?: 0) > 165)
        host.frame(900)
        assertEquals(287, host.timeline.targetStep())
    }

    @Test
    fun holdingAtTheTopEdgeScrollsTheRulerBackAndStopsAtTheFirstStep() {
        host.show(J04)
        liftAndOpen()
        host.frame(900)
        val startRoot = host.cardCenter(id(0)).y
        host.moveFinger(-(startRoot - 8f))
        host.frame(60)
        val mid = host.timeline.targetStep()
        assertTrue("mid $mid", (mid ?: 288) < 165)
        host.frame(1200)
        assertEquals(0, host.timeline.targetStep())
    }

    @Test
    fun theLiftFadesWithTheLandingNotBefore() {
        host.show(J04)
        liftAndOpen()
        assertEquals(1f, host.mover.liftOf(id(0)), 0.01f)
        host.release()
        host.framesUntil { host.timeline.expanded <= 0.6f }
        assertTrue(host.timeline.expanded > 0.1f)
        val mid = host.mover.liftOf(id(0))
        assertTrue("mid $mid", mid > 0.1f)
        host.settle()
        assertEquals(0f, host.mover.lift.value, 0f)
        assertEquals(0f, host.mover.liftOf(id(0)), 0f)
    }

    private fun fontSizeUnder(tag: String): Float {
        val node = rule.onNode(
            hasAnyAncestor(hasTestTag(tag)) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true,
        ).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single().layoutInput.style.fontSize.value
    }

    @Test
    fun theMovePlateIsLabelLargeAndTwentyFourDpTall() {
        host.show(J04)
        liftAndOpen()
        val plate = host.tag(JournalTimelineTags.MovePlate)!!
        val d = host.density
        assertEquals(49.3f, plate.right / d, 2f)
        assertTrue("left ${plate.left / d}", plate.left / d >= 0f)
        assertEquals(24f, plate.height / d, 1f)
        val move = fontSizeUnder(JournalTimelineTags.MovePlate)
        val now = fontSizeUnder(JournalTimelineTags.NowPlate)
        assertTrue("move $move now $now", move > now)
        assertEquals(13f / 11f, move / now, 0.25f)
    }

    @Test
    fun theLiftedCardIsScaledByThreePercentAndCarriesTheLevelFourShadow() {
        assertEquals(0.03f, LiftScale, 0f)
        assertEquals(TesseraElevation.Level4, LiftElevation)
    }

    @Test
    fun aRotationDuringTheMoveRestoresTheStackAtTheOldOffset() {
        val tester = StateRestorationTester(rule)
        host.restoration = tester
        host.show(LONG)
        val offset = host.timeline.offsetPx
        assertTrue("offset $offset", offset > 0f)
        val top = host.top(id(21))
        liftAndOpen(21)
        host.moveFinger(30f)
        val before = host.timeline
        rule.mainClock.autoAdvance = true
        tester.emulateSavedInstanceStateRestore()
        rule.mainClock.autoAdvance = false
        host.frame(1)
        assertTrue("composition was not recreated", host.timeline !== before)
        assertEquals(0f, host.timeline.expanded, 0f)
        assertEquals(0, host.hourLabels())
        val first = host.top(id(21))
        host.settle()
        assertEquals(offset, host.timeline.offsetPx, 1f)
        assertEquals(top, host.top(id(21)), host.density)
        assertEquals(first, host.top(id(21)), host.density)
        assertTrue(host.moves.isEmpty())
        assertEquals(0, host.hourLabels())
    }

    @Test
    fun syncChangesToOtherEntriesDoNotMoveTheRulerUntilTheRelease() {
        host.show(FIVE)
        liftAndOpen()
        val before = listOf(1, 3, 4).associateWith { host.top(id(it)) }
        host.lines = listOf(
            FIVE[0],
            FIVE[3],
            FIVE[4],
            FIVE[1].copy(minuteOfDay = minutes(17, 0), text = "changed", body = "changed"),
        )
        repeat(12) { frame ->
            host.frame()
            listOf(1, 3, 4).forEach { assertEquals("frame $frame e$it", before.getValue(it), host.top(id(it)), host.density) }
            assertTrue(host.topOrNull(id(2)) != null)
        }
        host.moveFinger(2f)
        host.release()
        host.settle()
        assertTrue(host.topOrNull(id(2)) == null)
        rule.onNode(hasText("changed"), useUnmergedTree = true).assertExists()
        assertTrue(host.top(id(1)) > host.top(id(4)))
    }

    @Test
    fun aLongDayLandsTheMovedCardWhereItWasDropped() {
        host.show(LONG)
        liftAndOpen(21)
        host.fingerToStep(id(21), 178)
        host.frame(4)
        val dropped = host.top(id(21))
        host.release()
        val head = mutableListOf(host.top(id(0)))
        var guard = 0
        while ((host.timeline.expanded > 0f || host.mover.active) && guard++ < 400) {
            host.frame()
            head += host.top(id(0))
            assertEquals("frame $guard", dropped, host.top(id(21)), host.density)
        }
        repeat(20) { assertEquals(dropped, host.top(id(21)), host.density); host.frame() }
        host.settle()
        assertEquals(dropped, host.top(id(21)), host.density)
        assertEquals(listOf(id(21) to 890), host.moves)
        assertTrue("head $head", head.zipWithNext().all { (a, b) -> b >= a - 1f })
    }
}
