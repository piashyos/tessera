package app.tessera.ui.journal

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.center
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.swipe
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.util.Clock
import app.tessera.domain.model.JournalEntryId
import app.tessera.test.fakes.FakeUserPreferences
import app.tessera.ui.journal.components.JournalEntryCardTags
import app.tessera.ui.journal.components.JournalCreateButtonTags
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h812dp-port-xxhdpi")
class JournalMoveWindowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val previousZone = TimeZone.getDefault()
    private val clock = object : Clock {
        var now = JournalToday.atTime(14, 7).toInstant(ZoneOffset.UTC).toEpochMilli()
        override fun nowMs() = now
    }
    private val repository = FakeJournalRepository()
    private lateinit var viewModel: JournalViewModel
    private lateinit var layer: JournalDayLayerState

    private val density get() = rule.density
    private val screenHeight get() = 812f * density.density
    private val past = dec(8)

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(previousZone)
    }

    private fun sync() = rule.runOnUiThread { Snapshot.sendApplyNotifications() }

    private fun frame(count: Int = 1) = repeat(count) {
        sync()
        rule.mainClock.advanceTimeByFrame()
        rule.onAllNodes(isRoot()).fetchSemanticsNodes()
    }

    private fun settle() {
        sync()
        rule.mainClock.advanceTimeBy(3_000)
        rule.onAllNodes(isRoot()).fetchSemanticsNodes()
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun optionalBounds(tag: String): Rect? =
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

    private fun show(day: LocalDate = JournalToday) {
        List(6) { Triple(day, 8 * 60 + it * 70, "Entry $it") }.forEachIndexed { index, (date, minute, text) ->
            repository.entries.value = repository.entries.value + journalEntry(date, minute, text, id = "seed-$index")
        }
        viewModel = JournalViewModel(repository, FakeUserPreferences(), clock)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    layer = rememberJournalDayLayerState()
                    JournalRoute(onBack = {}, viewModel = viewModel, layer = layer)
                }
            }
        }
        frame(3)
        rule.onNodeWithTag(JournalScreenTags.card(day)).performClick()
        frame(2)
        settle()
    }

    private fun cardTag(id: String) = JournalTimelineTags.card(JournalEntryId(id))

    private fun cardTop(id: String) = bounds(cardTag(id)).top

    private fun node(tag: String): SemanticsNodeInteraction = rule.onNodeWithTag(tag, useUnmergedTree = true)

    private fun hold(millis: Long = 700) {
        rule.mainClock.advanceTimeBy(millis)
        rule.onAllNodes(isRoot()).fetchSemanticsNodes()
    }

    private fun lift(id: String) {
        node(cardTag(id)).performTouchInput { down(0, center) }
        hold()
        frame(80)
    }

    private fun dragFirst(dyPx: Float) {
        node(JournalTimelineTags.Root).performTouchInput { moveBy(0, Offset(0f, dyPx)) }
        frame()
    }

    private fun releaseFirst() {
        node(JournalTimelineTags.Root).performTouchInput { up(0) }
    }

    private fun cancelFirst() {
        node(JournalTimelineTags.Root).performTouchInput { cancel() }
    }

    private fun hourLabels() = (0 until 24).count { optionalBounds(JournalTimelineTags.hour(it)) != null }

    private fun stripShown() = optionalBounds(JournalDayTags.Strip) != null

    private fun moving() = hourLabels() > 0

    private fun moveWrites() = repository.writes.filter { it.startsWith("move:") }

    private fun entries() = repository.entries.value.size

    private fun dialogOpen() = rule.onAllNodesWithTag(JournalTimeDialogTags.Dialog).fetchSemanticsNodes().isNotEmpty()

    private fun arrow() = rule.onAllNodesWithContentDescription("Back").onLast()

    private fun back() {
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    }

    private fun backEvent(progress: Float) = BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT)

    private fun backStarted() {
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.dispatchOnBackStarted(backEvent(0f)) }
    }

    private fun backProgressed(progress: Float) {
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.dispatchOnBackProgressed(backEvent(progress)) }
    }

    private fun backCancelled() {
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.dispatchOnBackCancelled() }
    }

    private fun tap(tag: String, finger: Int, at: Offset? = null, advance: Boolean = true) {
        node(tag).performTouchInput {
            down(finger, at?.let { Offset(width * it.x, height * it.y) } ?: center)
            up(finger)
        }
    }

    private fun tapArrow(finger: Int) {
        arrow().performTouchInput {
            down(finger, center)
            up(finger)
        }
    }

    private fun slide(tag: String, finger: Int, from: Offset, delta: Offset, steps: Int = 10, perFrame: () -> Unit = {}) {
        node(tag).performTouchInput { down(finger, Offset(width * from.x, height * from.y)) }
        repeat(steps) {
            node(tag).performTouchInput { moveBy(finger, delta / steps.toFloat()) }
            perFrame()
        }
    }

    private var dragPeak = 0f

    private fun watchDrag() {
        frame()
        dragPeak = maxOf(dragPeak, layer.dragY)
    }

    private fun headerGesture(finger: Int, fraction: Float = 0.2f) {
        dragPeak = 0f
        slide(JournalDayTags.Header, finger, Offset(0.5f, 0.5f), Offset(0f, screenHeight * fraction), perFrame = ::watchDrag)
        node(JournalDayTags.Header).performTouchInput { up(finger) }
        repeat(4) { watchDrag() }
        settle()
    }

    private fun stripSwipe(finger: Int) {
        slide(JournalDayTags.Strip, finger, Offset(0.15f, 0.5f), Offset(0.7f * 375f * density.density, 0f), steps = 8, perFrame = { frame() })
        node(JournalDayTags.Strip).performTouchInput { up(finger) }
        frame(3)
        settle()
    }

    private fun dayTap(finger: Int) {
        val column = (layer.openDay!!.dayOfWeek.value - 1)
        val other = if (column < 3) 5 else 1
        tap(JournalDayTags.Strip, finger, Offset((other + 0.5f) / 7f, 0.6f))
        frame(3)
        settle()
    }

    private fun stripDown(finger: Int) {
        slide(JournalDayTags.Strip, finger, Offset(0.5f, 0.5f), Offset(0f, screenHeight * 0.5f), perFrame = { frame() })
        node(JournalDayTags.Strip).performTouchInput { up(finger) }
        frame(3)
        settle()
    }

    private fun monthShown() = optionalBounds(JournalDayTags.Month) != null

    private fun containerFull(): Boolean {
        val container = bounds(JournalTags.Container)
        return container.top == 0f && container.width == 375f * density.density
    }

    @Test
    fun withoutAMoveTheArrowClosesTheScreen() {
        show()
        tapArrow(0)
        settle()
        assertNull(layer.openDay)
    }

    @Test
    fun withoutAMoveTheHeaderGestureClosesTheScreen() {
        show()
        headerGesture(0)
        assertTrue("peak $dragPeak", dragPeak > 0f)
        assertNull(layer.openDay)
    }

    @Test
    fun withoutAMoveTheStripSwipeChangesTheWeek() {
        show()
        val day = layer.openDay
        stripSwipe(0)
        assertNotEquals(day, layer.openDay)
    }

    @Test
    fun withoutAMoveTheTapOnADayChangesTheDay() {
        show(past)
        val day = layer.openDay
        dayTap(0)
        assertNotEquals(day, layer.openDay)
    }

    @Test
    fun withoutAMoveTheTodayButtonReturnsToToday() {
        show(past)
        tap(JournalDayTags.TodayButton, 0)
        frame(3)
        settle()
        assertEquals(JournalToday, layer.openDay)
    }

    @Test
    fun withoutAMoveTheGestureDownOnTheStripOpensTheMonth() {
        show()
        stripDown(0)
        assertTrue(monthShown())
    }

    @Test
    fun withoutAMoveTheHandleOpensTheMonth() {
        show()
        tap(JournalDayTags.Handle, 0)
        frame(3)
        settle()
        assertTrue(monthShown())
    }

    @Test
    fun withoutAMoveATapOnACardStartsTheEditAndAddsNoEntry() {
        show()
        val count = entries()
        node(cardTag("seed-1")).performTouchInput { down(0, center); up(0) }
        frame(3)
        settle()
        assertEquals(JournalEntryId("seed-1"), viewModel.edit.value?.id)
        assertEquals(count, entries())
    }

    @Test
    fun aSecondFingerOnTheHeaderDoesNotMoveTheScreenAndTheMoveContinues() {
        show()
        lift("seed-1")
        dragFirst(240f)
        val before = cardTop("seed-1")
        dragPeak = 0f
        slide(JournalDayTags.Header, 1, Offset(0.5f, 0.5f), Offset(0f, screenHeight * 0.2f), perFrame = {
            watchDrag()
            assertTrue(containerFull())
        })
        assertEquals(0f, dragPeak, 0f)
        node(JournalDayTags.Header).performTouchInput { up(1) }
        repeat(4) { watchDrag() }
        assertEquals(0f, dragPeak, 0f)
        assertEquals(JournalToday, layer.openDay)
        assertTrue(moving())
        dragFirst(40f)
        assertTrue(cardTop("seed-1") > before)
        releaseFirst()
        settle()
        assertEquals(1, moveWrites().size)
        assertEquals(JournalToday, layer.openDay)
        assertTrue(stripShown())
    }

    private fun plateTexts(): String {
        fun texts(node: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (if (node.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Text)) node.config[androidx.compose.ui.semantics.SemanticsProperties.Text].map { it.text } else emptyList()) +
                node.children.flatMap { texts(it) }
        return texts(node(JournalTimelineTags.MovePlate).fetchSemanticsNode()).joinToString("|")
    }

    @Test
    fun theFirstFingerKeepsMovingThePlankAfterTheSecondOneLeftTheHeader() {
        show()
        lift("seed-1")
        dragFirst(20f)
        slide(JournalDayTags.Header, 1, Offset(0.5f, 0.5f), Offset(0f, screenHeight * 0.1f), perFrame = ::watchDrag)
        node(JournalDayTags.Header).performTouchInput { up(1) }
        repeat(4) { frame() }
        val seen = mutableListOf(plateTexts())
        repeat(4) {
            dragFirst(rule.density.density * 40f)
            frame(2)
            seen += plateTexts()
        }
        assertTrue("plate texts $seen", seen.distinct().size >= 4)
        releaseFirst()
        settle()
    }

    private fun plateMinute(): Int {
        val (h, m) = plateTexts().substringBefore('|').split(':').map { it.trim().toInt() }
        return h * 60 + m
    }

    private fun savedMinuteMatchesTheLastPlate(order: String) {
        show()
        lift("seed-1")
        dragFirst(20f)
        slide(JournalDayTags.Header, 1, Offset(0.5f, 0.5f), Offset(0f, 0f), steps = 1)
        repeat(2) { dragFirst(rule.density.density * 40f); frame(2) }
        if (order != "second-held-to-the-end") {
            node(JournalDayTags.Header).performTouchInput { up(1) }
            frame(2)
        }
        dragFirst(rule.density.density * 40f)
        frame(2)
        val plate = plateMinute()
        releaseFirst()
        if (order == "second-held-to-the-end") node(JournalDayTags.Header).performTouchInput { up(1) }
        settle()
        val write = moveWrites().last().substringAfterLast(':').toInt()
        assertEquals("$order: plate ${plate / 60}:${plate % 60} saved ${write / 60}:${write % 60}", plate, write)
    }

    @Test
    fun theSavedTimeIsTheLastPlateWhenTheSecondFingerLeftBeforeTheLastStep() = savedMinuteMatchesTheLastPlate("second-up-first")

    @Test
    fun theSavedTimeIsTheLastPlateWhenTheSecondFingerStaysUntilTheEnd() = savedMinuteMatchesTheLastPlate("second-held-to-the-end")

    private fun blockHeight() = bounds(JournalDayTags.Block).height

    private fun theOpenMonthIsCollapsedByEvery(gesture: () -> Unit) {
        List(8) { journalEntry(JournalToday, 15 * 60 + it * 40, "Late $it", id = "late-$it") }
            .forEach { repository.entries.value = repository.entries.value + it }
        show()
        val collapsed = blockHeight()
        val count = entries()
        val unscrolled = cardTop("seed-1")
        node(JournalTimelineTags.Root).performTouchInput { swipe(center, center - Offset(0f, 300f), durationMillis = 300) }
        settle()
        val scrolled = cardTop("seed-1")
        assertTrue("timeline must scroll before the gesture: $unscrolled -> $scrolled", scrolled < unscrolled - 20f)
        node(JournalDayTags.Handle).performClick()
        settle()
        assertTrue("month must open", blockHeight() > collapsed + 1f)
        gesture()
        settle()
        assertEquals("month collapsed", collapsed, blockHeight(), 1f)
        assertEquals("scroll position", scrolled, cardTop("seed-1"), 1f)
        assertEquals("no lift", 0, hourLabels())
        assertEquals(count, entries())
        assertEquals(0, moveWrites().size)
    }

    @Test
    fun aSwipeUpOnTheVisibleTimelineUnderTheOpenMonthOnlyCollapsesIt() = theOpenMonthIsCollapsedByEvery {
        node(JournalDayTags.Slot).performTouchInput { swipe(center, center - Offset(0f, 200f), durationMillis = 200) }
    }

    @Test
    fun aSwipeDownOnTheVisibleTimelineUnderTheOpenMonthOnlyCollapsesIt() = theOpenMonthIsCollapsedByEvery {
        node(JournalDayTags.Slot).performTouchInput { swipe(center, center + Offset(0f, 200f), durationMillis = 200) }
    }

    @Test
    fun aLongPressOnTheVisibleTimelineUnderTheOpenMonthOnlyCollapsesIt() = theOpenMonthIsCollapsedByEvery {
        node(JournalDayTags.Slot).performTouchInput { longClick() }
    }

    private fun createButtonWidth(): Float? =
        rule.onAllNodesWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.width

    @Test
    fun theCreateButtonScalesBackAfterTheMoveEnds() {
        show()
        lift("seed-1")
        dragFirst(120f)
        assertEquals(null, createButtonWidth())
        releaseFirst()
        val widths = (1..40).map { frame(); createButtonWidth() }
        val full = 52f * rule.density.density
        assertTrue("widths $widths", widths.any { it != null && it > full * 0.6f && it < full - 1f })
    }

    @Test
    fun theArrowIsDeadDuringTheMove() {
        show()
        lift("seed-1")
        tapArrow(1)
        frame(3)
        assertEquals(JournalToday, layer.openDay)
        assertTrue(moving())
        releaseFirst()
        settle()
        assertEquals(JournalToday, layer.openDay)
        assertTrue(moveWrites().isEmpty())
    }

    @Test
    fun theTodayButtonTheStripTheDaysAndTheHandleAreDeadDuringTheMoveOnAPastDay() {
        show(past)
        lift("seed-1")
        dragFirst(240f)
        val stripTop = optionalBounds(JournalDayTags.Strip)
        val slot = bounds(JournalDayTags.Slot)
        val shapes = mutableListOf<Rect>()
        fun check() {
            frame()
            assertEquals(past, layer.openDay)
            assertTrue(!monthShown())
            shapes += bounds(JournalDayTags.Slot)
        }
        tap(JournalDayTags.TodayButton, 1)
        check()
        stripSwipe(1)
        check()
        dayTap(1)
        check()
        slide(JournalDayTags.Strip, 1, Offset(0.5f, 0.5f), Offset(0f, screenHeight * 0.5f), perFrame = { check() })
        node(JournalDayTags.Strip).performTouchInput { up(1) }
        check()
        tap(JournalDayTags.Handle, 1)
        check()
        assertEquals(stripTop, optionalBounds(JournalDayTags.Strip))
        assertEquals(slot, bounds(JournalDayTags.Slot))
        assertTrue(shapes.all { it == slot })
        assertEquals(past, layer.openDay)
        assertTrue(moving())
        releaseFirst()
        settle()
        assertEquals(1, moveWrites().size)
        assertEquals(past, layer.openDay)
    }

    @Test
    fun aSecondFingerOnTheTimelineChangesNothing() {
        show()
        lift("seed-1")
        dragFirst(240f)
        val count = entries()
        val tops = listOf("seed-0", "seed-2", "seed-3").associateWith { cardTop(it) }
        tap(cardTag("seed-2"), 1)
        frame(3)
        node(JournalTimelineTags.time(JournalEntryId("seed-3"))).performTouchInput { down(1, center); up(1) }
        frame(3)
        node(JournalTimelineTags.Root).performTouchInput {
            down(1, Offset(width / 2f, height * 0.9f))
            up(1)
        }
        frame(3)
        slide(JournalTimelineTags.Root, 1, Offset(0.9f, 0.6f), Offset(0f, -300f), steps = 6, perFrame = { frame() })
        node(JournalTimelineTags.Root).performTouchInput { up(1) }
        frame(3)
        assertEquals(count, entries())
        assertNull(viewModel.edit.value)
        assertTrue(!dialogOpen())
        tops.forEach { (id, top) -> assertEquals(id, top, cardTop(id), 0.5f) }
        assertTrue(moving())
        releaseFirst()
        settle()
        assertEquals(1, moveWrites().size)
    }

    @Test
    fun aSecondFingerOnTheLiftedCardDoesNotTakeOverTheMoveAfterTheFirstReleases() {
        show()
        lift("seed-1")
        dragFirst(240f)
        node(cardTag("seed-1")).performTouchInput { down(1, center) }
        frame(2)
        releaseFirst()
        frame(2)
        node(JournalTimelineTags.Root).performTouchInput { moveBy(1, Offset(0f, 300f)) }
        frame(10)
        node(JournalTimelineTags.Root).performTouchInput { moveBy(1, Offset(0f, -600f)) }
        frame(3)
        node(JournalTimelineTags.Root).performTouchInput { up(1) }
        settle()
        val writes = moveWrites()
        assertEquals("writes $writes", 1, writes.size)
        assertNull(viewModel.edit.value)
        assertTrue(stripShown())
    }

    @Test
    fun theHeaderAndTheTodayButtonAreDeadInTheWholeWindow() {
        show(past)
        lift("seed-1")
        val phases = mutableListOf<String>()
        fun poke(label: String) {
            phases += label
            val dragged = slideHeader(1)
            assertEquals("$label header", 0f, dragged, 0f)
            tap(JournalDayTags.TodayButton, 1)
            frame(3)
            assertEquals("$label day", past, layer.openDay)
            assertTrue("$label open", layer.openDay != null)
        }
        poke("expansion")
        frame(40)
        dragFirst(60f)
        releaseFirst()
        frame(6)
        assertTrue(moving())
        poke("collapse after release")
        settle()
        assertTrue(stripShown())
        lift("seed-1")
        cancelFirst()
        frame(6)
        assertTrue(moving())
        poke("collapse after cancel")
        settle()
        assertTrue(stripShown())
    }

    private fun slideHeader(finger: Int): Float {
        dragPeak = 0f
        slide(JournalDayTags.Header, finger, Offset(0.5f, 0.5f), Offset(0f, screenHeight * 0.2f), perFrame = ::watchDrag)
        node(JournalDayTags.Header).performTouchInput { up(finger) }
        repeat(3) { watchDrag() }
        return dragPeak
    }

    @Test
    fun aFingerPlacedOnTheHeaderInTheWindowStaysDeadAfterTheWindowAndANewGestureCloses() {
        show()
        lift("seed-1")
        dragFirst(60f)
        node(JournalDayTags.Header).performTouchInput { down(1, center) }
        frame(2)
        releaseFirst()
        settle()
        assertTrue(stripShown())
        dragPeak = 0f
        repeat(10) {
            node(JournalDayTags.Header).performTouchInput { moveBy(1, Offset(0f, screenHeight * 0.02f)) }
            watchDrag()
        }
        node(JournalDayTags.Header).performTouchInput { up(1) }
        settle()
        assertEquals(0f, dragPeak, 0f)
        assertEquals(JournalToday, layer.openDay)
        headerGesture(0)
        assertNull(layer.openDay)
    }

    @Test
    fun theSystemBackAtMidCollapseDoesNothingAndTheMoveLands() {
        show()
        lift("seed-1")
        dragFirst(240f)
        releaseFirst()
        frame(6)
        assertTrue(moving())
        back()
        frame(2)
        assertEquals(JournalToday, layer.openDay)
        settle()
        assertEquals(JournalToday, layer.openDay)
        assertEquals(1, moveWrites().size)
        assertTrue(stripShown())
        assertEquals(0, hourLabels())
    }

    @Test
    fun theSystemBackAtMidCollapseAfterACancelDoesNothing() {
        show()
        lift("seed-1")
        dragFirst(240f)
        cancelFirst()
        frame(6)
        assertTrue(moving())
        back()
        frame(2)
        settle()
        assertEquals(JournalToday, layer.openDay)
        assertTrue(moveWrites().isEmpty())
        assertTrue(stripShown())
    }

    @Test
    fun aPredictiveBackStartedAtMidCollapseStaysDeadAfterTheCollapseEnds() {
        show()
        lift("seed-1")
        dragFirst(240f)
        releaseFirst()
        frame(6)
        assertTrue(moving())
        backStarted()
        backProgressed(0.5f)
        repeat(3) {
            frame()
            assertTrue(containerFull())
            assertEquals(0f, layer.dragY, 0f)
        }
        settle()
        assertTrue(stripShown())
        repeat(3) {
            frame()
            assertTrue(containerFull())
        }
        back()
        repeat(6) {
            frame()
            assertTrue(containerFull())
        }
        settle()
        assertEquals(JournalToday, layer.openDay)
        assertTrue(containerFull())
        assertEquals(1, moveWrites().size)
    }

    @Test
    fun aPredictiveBackBeforeTheReleaseStillCancelsTheMove() {
        show()
        lift("seed-1")
        dragFirst(240f)
        backStarted()
        backProgressed(0.5f)
        back()
        frame(2)
        settle()
        assertEquals(JournalToday, layer.openDay)
        assertTrue(moveWrites().isEmpty())
        assertTrue(stripShown())
    }

    @Test
    fun aSecondFingerOnAnotherCardFromMidCollapseDoesNotLiftNorEditNorAddAnEntry() {
        show()
        lift("seed-1")
        dragFirst(240f)
        releaseFirst()
        frame(6)
        assertTrue(moving())
        val count = entries()
        tap(JournalTimelineTags.Root, 1, Offset(0.5f, 0.97f))
        assertEquals(count, entries())
        assertTrue(moving())
        node(cardTag("seed-3")).performTouchInput { down(1, center) }
        hold(600)
        assertEquals(0, hourLabels())
        node(JournalTimelineTags.Root).performTouchInput { up(1) }
        frame(2)
        assertNull(viewModel.edit.value)
        assertEquals(1, moveWrites().size)
        assertEquals(0, hourLabels())
        assertNull(viewModel.edit.value)
        assertEquals(count, entries())
        settle()
        assertNull(viewModel.edit.value)
        assertTrue(stripShown())
        assertEquals(count, entries())
    }

    @Test
    fun aTimelineTouchDuringAHeaderGestureNeverLiftsNorEditsEvenAfterTheScreenReturns() {
        show()
        val count = entries()
        node(JournalDayTags.Header).performTouchInput { down(0, center) }
        node(JournalDayTags.Header).performTouchInput { moveBy(0, Offset(0f, screenHeight * 0.1f)) }
        frame(2)
        assertTrue(layer.dragY > 0f)
        node(cardTag("seed-3")).performTouchInput { down(1, center) }
        hold(600)
        assertEquals(0, hourLabels())
        node(JournalDayTags.Header).performTouchInput { up(0) }
        settle()
        assertEquals(0f, layer.dragY, 0f)
        assertEquals(0, hourLabels())
        node(JournalTimelineTags.Root).performTouchInput { up(1) }
        frame(3)
        settle()
        assertNull(viewModel.edit.value)
        assertEquals(0, hourLabels())
        assertEquals(count, entries())
        assertEquals(JournalToday, layer.openDay)
    }

    @Test
    fun aFreeTapAtMidCloseByTheHeaderAddsNothing() {
        show()
        val count = entries()
        slide(JournalDayTags.Header, 0, Offset(0.5f, 0.5f), Offset(0f, screenHeight * 0.3f), perFrame = ::watchDrag)
        node(JournalDayTags.Header).performTouchInput { up(0) }
        frame(2)
        assertTrue(layer.closing || layer.dragY > 0f)
        node(JournalTimelineTags.Root).performTouchInput {
            down(1, Offset(width / 2f, height * 0.97f))
            up(1)
        }
        frame(3)
        settle()
        assertEquals(count, entries())
        assertNull(viewModel.edit.value)
    }

    @Test
    fun aTimelineTouchDuringAPredictiveBackNeverLifts() {
        show()
        backStarted()
        backProgressed(0.5f)
        frame(2)
        assertTrue(layer.dragY > 0f)
        node(cardTag("seed-3")).performTouchInput { down(1, center) }
        hold(600)
        assertEquals(0, hourLabels())
        backCancelled()
        settle()
        assertEquals(0f, layer.dragY, 0f)
        hold(700)
        assertEquals(0, hourLabels())
        node(JournalTimelineTags.Root).performTouchInput { up(1) }
        frame(3)
        settle()
        assertNull(viewModel.edit.value)
        assertEquals(0, hourLabels())
    }

    @Test
    fun theFieldStaysUnreachableForAnEditedCardTouchedInTheWindow() {
        show()
        lift("seed-1")
        releaseFirst()
        frame(6)
        assertNotNull(optionalBounds(cardTag("seed-1")))
        node(cardTag("seed-1")).performTouchInput { down(1, center); up(1) }
        frame(3)
        settle()
        assertNull(viewModel.edit.value)
        assertTrue(optionalBounds(JournalEntryCardTags.Field) == null)
    }

    @Test
    fun aDayChangeInTheMiddleOfTheWindowDoesNotLeaveTheScreenBlocked() {
        show(past)
        tap(JournalDayTags.TodayButton, 0, advance = false)
        frame(1)
        node(cardTag("seed-1")).performTouchInput { down(1, center) }
        repeat(30) {
            frame()
            assertEquals("frame $it", 0, hourLabels())
        }
        settle()
        node(JournalTimelineTags.Root).performTouchInput { up(1) }
        settle()
        assertEquals(0, rule.onAllNodesWithTag(JournalDayTags.InputBlocker).fetchSemanticsNodes().size)
        assertEquals(0, hourLabels())
        headerGesture(0)
        assertNull(layer.openDay)
    }

    @Test
    fun accessibilityActionsOnTheDayControlsDoNothingInTheWindow() {
        show(past)
        lift("seed-1")
        node(JournalDayTags.TodayButton).performSemanticsAction(SemanticsActions.OnClick)
        rule.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag(JournalDayTags.Strip))).onFirst()
            .performSemanticsAction(SemanticsActions.OnClick)
        node(JournalDayTags.Handle).performSemanticsAction(SemanticsActions.OnClick)
        frame(3)
        assertEquals(past, layer.openDay)
        assertTrue(moving())
        assertTrue(!monthShown())
        dragFirst(120f * density.density)
        frame(10)
        releaseFirst()
        settle()
        assertEquals(1, moveWrites().size)
    }

    @Test
    fun aFingerPlacedBeforeTheLiftDoesNotLiftACardAfterTheWindow() {
        show()
        node(cardTag("seed-1")).performTouchInput { down(0, center) }
        rule.mainClock.advanceTimeBy(300)
        node(cardTag("seed-3")).performTouchInput { down(1, center) }
        var count = 0
        while (!moving() && count++ < 300) frame()
        assertTrue(moving())
        releaseFirst()
        count = 0
        while (moving() && count++ < 300) frame()
        assertTrue("window still open", !moving())
        hold(900)
        frame(10)
        assertEquals(0, hourLabels())
        node(JournalTimelineTags.Root).performTouchInput { up(1) }
        settle()
        assertEquals(0, hourLabels())
    }

    @Test
    fun theHeaderAndTheTodayButtonAreDeadAtTheMiddleOfTheExpansion() {
        show(past)
        node(cardTag("seed-1")).performTouchInput { down(0, center) }
        hold(520)
        frame(2)
        assertTrue(moving())
        tap(JournalDayTags.TodayButton, 1)
        frame(3)
        assertEquals(past, layer.openDay)
        assertEquals(0f, slideHeader(1), 0f)
        assertEquals(past, layer.openDay)
        assertTrue(moving())
        releaseFirst()
        settle()
        assertTrue(!moving())
    }

    @Test
    fun withoutAMoveAFreeTapAddsOneEntry() {
        show()
        val count = entries()
        tap(JournalTimelineTags.Root, 0, Offset(0.5f, 0.92f))
        frame(3)
        settle()
        assertEquals(count + 1, entries())
    }

    private fun touchBeforeTheHeaderGesture(target: String?) {
        show()
        val count = entries()
        val editBefore = viewModel.edit.value
        if (target != null) {
            node(target).performTouchInput { down(1, center) }
        } else {
            node(JournalTimelineTags.Root).performTouchInput { down(1, Offset(width * 0.5f, height * 0.92f)) }
        }
        slide(JournalDayTags.Header, 0, Offset(0.5f, 0.5f), Offset(0f, screenHeight * 0.2f), perFrame = { frame() })
        assertTrue("drag ${layer.dragY}", layer.dragY > 0f)
        hold(600)
        assertEquals(0, hourLabels())
        node(JournalDayTags.Header).performTouchInput { moveBy(0, Offset(0f, -screenHeight * 0.2f)) }
        frame(3)
        node(JournalDayTags.Header).performTouchInput { up(0) }
        settle()
        assertNotNull(layer.openDay)
        node(JournalTimelineTags.Root).performTouchInput { up(1) }
        frame(3)
        settle()
        assertEquals(0, hourLabels())
        assertEquals(editBefore, viewModel.edit.value)
        assertEquals(count, entries())
    }

    @Test
    fun aFingerOnACardBeforeTheHeaderGestureDoesNotLiftItDuringTheGesture() = touchBeforeTheHeaderGesture(cardTag("seed-3"))

    @Test
    fun aFingerOnTheFreeSpaceBeforeTheHeaderGestureAddsNoEntryAfterIt() = touchBeforeTheHeaderGesture(null)

    @Test
    fun aStripPageChangedInTheWindowIsBroughtBackToTheSelectedWeekAfterIt() {
        show(past)
        lift("seed-1")
        node(JournalDayTags.Strip).performSemanticsAction(SemanticsActions.ScrollBy) { it(375f * density.density, 0f) }
        frame(30)
        releaseFirst()
        settle()
        val strip = bounds(JournalDayTags.Strip)
        val selected = rule.onAllNodes(isSelected() and hasAnyAncestor(hasTestTag(JournalDayTags.Strip)), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue("selected cells ${selected.size}", selected.isNotEmpty())
        val box = selected.first().boundsInRoot
        assertTrue("cell $box strip $strip", box.left >= strip.left - 1f && box.right <= strip.right + 1f)
    }
}
