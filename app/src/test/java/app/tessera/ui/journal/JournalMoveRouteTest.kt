package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.util.Clock
import app.tessera.domain.model.JournalEntryId
import app.tessera.test.fakes.FakeUserPreferences
import app.tessera.ui.journal.components.JournalCreateButtonTags
import app.tessera.ui.journal.components.JournalEntryCardTags
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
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
class JournalMoveRouteTest {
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

    private fun show(entries: List<Triple<LocalDate, Int, String>>, day: LocalDate = JournalToday) {
        entries.forEachIndexed { index, (date, minute, text) ->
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

    private val j04 = listOf(
        Triple(JournalToday, 9 * 60, "Morning"),
        Triple(JournalToday, 10 * 60 + 30, "Second"),
        Triple(JournalToday, 15 * 60 + 30, "Evening plan"),
    )

    private val long = List(30) { Triple(JournalToday, it * 40, "Entry $it") }

    private fun entryTag(id: String) = JournalTimelineTags.entry(JournalEntryId(id))

    private fun cardTag(id: String) = JournalTimelineTags.card(JournalEntryId(id))

    private fun cardTop(id: String) = bounds(cardTag(id)).top

    private fun press(id: String) {
        rule.onNodeWithTag(cardTag(id), useUnmergedTree = true).performTouchInput { down(center) }
    }

    private fun hold() {
        rule.mainClock.advanceTimeBy(700)
        rule.onAllNodes(isRoot()).fetchSemanticsNodes()
    }

    private fun lift(id: String) {
        press(id)
        hold()
        frame(80)
    }

    private fun drag(dyPx: Float) {
        rule.onNodeWithTag(JournalTimelineTags.Root, useUnmergedTree = true).performTouchInput { moveBy(Offset(0f, dyPx)) }
        frame()
    }

    private fun release() {
        rule.onNodeWithTag(JournalTimelineTags.Root, useUnmergedTree = true).performTouchInput { up() }
    }

    private fun cancelGesture() {
        rule.onNodeWithTag(JournalTimelineTags.Root, useUnmergedTree = true).performTouchInput { cancel() }
    }

    private fun hourLabels() =
        (0 until 24).count { optionalBounds(JournalTimelineTags.hour(it)) != null }

    private fun stripShown() = optionalBounds(JournalDayTags.Strip) != null

    private fun moveWrites() = repository.writes.filter { it.startsWith("move:") }

    private fun arrow() = rule.onAllNodesWithContentDescription("Back").onLast()

    private fun createButtonWidth(): Float? = optionalBounds(JournalCreateButtonTags.Button)?.width

    private fun field() = rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true)

    private fun edit(id: String) {
        rule.onNodeWithTag(entryTag(id)).performClick()
        frame(2)
        settle()
    }

    @Test
    fun backDuringTheMoveCancelsOnlyTheMove() {
        show(j04)
        val tops = listOf("seed-0", "seed-1", "seed-2").associateWith { cardTop(it) }
        lift("seed-1")
        drag(200f)
        frame(3)
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        frame(2)
        settle()
        assertEquals(JournalToday, layer.openDay)
        assertTrue(moveWrites().isEmpty())
        tops.forEach { (id, top) -> assertEquals(id, top, cardTop(id), density.density) }
        assertEquals(0, hourLabels())
    }

    @Test
    fun aRemoteDeleteOfTheHeldEntryWaitsForTheReleaseAndTheMoveDoesNotBringItBack() {
        show(j04)
        lift("seed-1")
        drag(120f)
        frame(3)
        val height = bounds(cardTag("seed-1")).height
        repository.remoteDelete(JournalEntryId("seed-1"))
        repeat(10) {
            frame()
            assertEquals(height, bounds(cardTag("seed-1")).height, 1f)
        }
        release()
        settle()
        assertNull(optionalBounds(cardTag("seed-1")))
        assertTrue(moveWrites().isEmpty())
        assertTrue(repository.entries.value.none { it.id.value == "seed-1" })
        assertEquals(JournalToday, layer.openDay)
    }

    @Test
    fun thePlusLeavesAndTheArrowAndTheHeaderAreBlockedDuringTheMove() {
        show(j04)
        val full = 52f * density.density
        press("seed-1")
        hold()
        val widths = (1..12).map { frame(); createButtonWidth() }
        assertTrue("widths $widths", widths.any { it != null && it > 0f && it < full - 1f })
        frame(80)
        assertNull(optionalBounds(JournalCreateButtonTags.Button))
        arrow().performTouchInput { down(1, center); up(1) }
        frame(3)
        assertEquals(JournalToday, layer.openDay)
        val screen = 812f * density.density
        rule.onNodeWithTag(JournalDayTags.Header, useUnmergedTree = true).performTouchInput {
            down(2, center)
            moveBy(2, Offset(0f, 40f))
            moveBy(2, Offset(0f, screen * 0.2f))
        }
        repeat(6) {
            frame()
            assertEquals(0f, layer.dragY, 0.5f)
        }
        rule.onNodeWithTag(JournalDayTags.Header, useUnmergedTree = true).performTouchInput { up(2) }
        frame(3)
        assertEquals(JournalToday, layer.openDay)
        assertTrue(moveWrites().isEmpty())
        release()
        val back = (1..200).map { frame(); createButtonWidth() }
        assertTrue("back $back", back.any { it != null && it > 0f && it < full - 1f })
        settle()
        assertEquals(full, createButtonWidth()!!, 1f)
    }

    @Test
    fun aLongPressInTheEditedFieldKeepsTheEditAndDoesNotLift() {
        show(j04)
        edit("seed-0")
        rule.onNodeWithTag(cardTag("seed-0"), useUnmergedTree = true).performTouchInput {
            down(Offset(width - 4f * this.density, 4f * this.density))
        }
        hold()
        frame(10)
        assertEquals(JournalEntryId("seed-0"), viewModel.edit.value?.id)
        assertTrue(moveWrites().isEmpty())
        assertEquals(0, hourLabels())
        assertTrue(!stripShown())
        release()
        frame(3)
        assertEquals(JournalEntryId("seed-0"), viewModel.edit.value?.id)
        assertEquals(0, hourLabels())
    }

    @Test
    fun aLongPressOnAnotherCardEndsTheEditAndTheCardKeepsItsHeightWhenTheStripReturns() {
        show(long)
        edit("seed-20")
        field().performTextReplacement("typed")
        frame(2)
        val under = cardTop("seed-21")
        press("seed-21")
        hold()
        assertNull(viewModel.edit.value)
        assertEquals("typed", repository.entries.value.first { it.id.value == "seed-20" }.text)
        frame(80)
        assertEquals(under, cardTop("seed-21"), density.density)
        assertTrue(!stripShown())
        drag(400f)
        frame(3)
        val dropped = cardTop("seed-21")
        release()
        var guard = 0
        while (!stripShown() && guard++ < 400) {
            frame()
            if (hourLabels() > 0) assertTrue("strip returned with the ruler open", !stripShown())
        }
        settle()
        assertTrue(stripShown())
        assertEquals(dropped, cardTop("seed-21"), density.density)
        assertEquals(1, moveWrites().size)
    }

    @Test
    fun aCancelAfterTheEditKeepsTheLiftedCardAtItsHeightWhenTheStripReturns() {
        show(long)
        edit("seed-20")
        val under = cardTop("seed-21")
        press("seed-21")
        hold()
        frame(80)
        drag(400f)
        cancelGesture()
        settle()
        assertTrue(stripShown())
        assertTrue(moveWrites().isEmpty())
        assertEquals(under, cardTop("seed-21"), density.density)
    }

    @Test
    fun aLongPressOnAnotherCardDropsAnEmptyNewEntryFromTheRuler() {
        show(j04)
        val tail = bounds(entryTag("seed-2"))
        val root = bounds(JournalTimelineTags.Root)
        rule.onNodeWithTag(JournalTimelineTags.Root).performTouchInput {
            click(Offset(width / 2f, tail.bottom - root.top + 24f * this.density))
        }
        frame(2)
        settle()
        val created = repository.entries.value.single { it.id.value.startsWith("new-") }.id
        assertNotNull(viewModel.edit.value)
        press("seed-2")
        var sawLabels = false
        var count = 0
        while (count++ < 120) {
            frame()
            if (hourLabels() > 0) {
                sawLabels = true
                assertNull("the empty card is still there with the ruler open, frame $count", optionalBounds(JournalTimelineTags.card(created)))
            }
        }
        assertTrue(sawLabels)
        assertNull(viewModel.edit.value)
        assertTrue(repository.entries.value.none { it.id == created })
        assertNull(optionalBounds(JournalTimelineTags.card(created)))
        assertTrue(hourLabels() > 3)
        assertTrue(!stripShown())
        release()
        var guard = 0
        while (!stripShown() && guard++ < 400) {
            frame()
            if (hourLabels() > 0) assertTrue("strip returned with the ruler open", !stripShown())
        }
        settle()
        assertTrue(stripShown())
        assertEquals(0, hourLabels())
    }

    @Test
    fun aCardFromTheTopOfAPastDayKeepsItsHeightWhenTheStripReturnsAfterAnEdit() {
        val past = dec(8)
        show(List(30) { Triple(past, it * 40, "Entry $it") }, past)
        edit("seed-4")
        press("seed-3")
        hold()
        frame(80)
        val lifted = cardTop("seed-3")
        release()
        settle()
        assertTrue(stripShown())
        assertEquals(lifted, cardTop("seed-3"), density.density)
    }
}
