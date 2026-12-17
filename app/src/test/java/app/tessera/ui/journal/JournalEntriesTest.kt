package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.center
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.util.Clock
import app.tessera.domain.model.JournalEntryId
import app.tessera.ui.journal.components.JournalCreateButtonTags
import app.tessera.ui.journal.components.JournalEntryCardTags
import app.tessera.test.fakes.FakeUserPreferences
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
class JournalEntriesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val previousZone = TimeZone.getDefault()
    private val clock = object : Clock {
        var now = atTime(JournalToday, 14, 7)
        override fun nowMs() = now
    }
    private val repository = FakeJournalRepository()
    private lateinit var viewModel: JournalViewModel
    private lateinit var layer: JournalDayLayerState

    private fun atTime(date: LocalDate, hour: Int, minute: Int) =
        date.atTime(hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()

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

    private var restoration: StateRestorationTester? = null

    private fun show(day: LocalDate, entries: List<Triple<LocalDate, Int, String>>, classic: Boolean = false) {
        entries.forEachIndexed { index, (date, minute, text) ->
            repository.entries.value = repository.entries.value + journalEntry(date, minute, text, id = "seed-$index")
        }
        viewModel = JournalViewModel(repository, FakeUserPreferences(), clock)
        rule.mainClock.autoAdvance = false
        val content: @androidx.compose.runtime.Composable () -> Unit = {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    layer = rememberJournalDayLayerState()
                    JournalRoute(onBack = {}, viewModel = viewModel, layer = layer)
                }
            }
        }
        val tester = restoration
        if (tester != null) tester.setContent(content) else rule.setContent(content)
        frame(3)
        rule.onNodeWithTag(JournalScreenTags.card(day)).performClick()
        frame(2)
        settle()
    }

    private fun tapTimeline(yFromTopDp: Float) {
        rule.onNodeWithTag(JournalTimelineTags.Root).performTouchInput {
            click(Offset(width / 2f, yFromTopDp * density))
        }
    }

    private fun createdFor(date: LocalDate) = repository.entries.value.filter { it.date == date && it.id.value.startsWith("new-") }

    @Test
    fun aTapOnTheEmptyDayCreatesOneEntryAtTheCurrentTimeRoundedDown() {
        show(JournalToday, emptyList())
        tapTimeline(300f)
        frame(2)
        val created = createdFor(JournalToday).single()
        assertEquals(14 * 60 + 5, created.minuteOfDay)
        assertNotNull(viewModel.edit.value)
    }

    private fun tapAt(tag: String, offsetDp: Float) {
        val b = bounds(tag)
        val root = bounds(JournalTimelineTags.Root)
        tapTimeline((b.bottom - root.top) / rule.density.density + offsetDp)
    }

    private val j04 = listOf(
        Triple(JournalToday, 9 * 60, "Morning"),
        Triple(JournalToday, 10 * 60 + 30, "Second"),
        Triple(JournalToday, 15 * 60 + 30, "Evening plan"),
    )

    private val density get() = rule.density

    @Test
    fun aTapBelowTheLastCardCreatesAtTheCurrentTimeNotTheNowMinute() {
        show(JournalToday, j04)
        tapAt(JournalTimelineTags.entry(JournalEntryId("seed-2")), 24f)
        frame(2)
        assertEquals(14 * 60 + 5, createdFor(JournalToday).single().minuteOfDay)
    }

    private val besideNow = listOf(Triple(JournalToday, 14 * 60 + 5, "Just now"))

    private fun assertNewCardBetweenTheNeighbourAndTheNowRow() {
        settle()
        val created = createdFor(JournalToday).single()
        val neighbour = bounds(JournalTimelineTags.entry(JournalEntryId("seed-0")))
        val mine = bounds(JournalTimelineTags.entry(created.id))
        val now = bounds(JournalTimelineTags.NowRow)
        assertTrue("new card $mine starts above the end of the 14:05 card $neighbour", mine.top >= neighbour.bottom - 1f)
        assertTrue("new card $mine ends below the start of the now row $now", mine.bottom <= now.top + 1f)
    }

    @Test
    fun aTapOnFreeSpaceBesideTheCurrentMinuteCardFitsBetweenItAndTheNowRow() {
        show(JournalToday, besideNow)
        tapAt(JournalTimelineTags.NowRow, 40f)
        frame(2)
        assertNewCardBetweenTheNeighbourAndTheNowRow()
    }

    @Test
    fun thePlusBesideTheCurrentMinuteCardFitsBetweenItAndTheNowRow() {
        show(JournalToday, besideNow)
        rule.onNodeWithTag(JournalCreateButtonTags.Button).performClick()
        frame(2)
        assertNewCardBetweenTheNeighbourAndTheNowRow()
    }

    @Test
    fun aTapOnTheNowRowCreates() {
        show(JournalToday, j04)
        val now = bounds(JournalTimelineTags.NowRow)
        val root = bounds(JournalTimelineTags.Root)
        tapTimeline((now.center.y - root.top) / density.density)
        frame(2)
        assertEquals(14 * 60 + 5, createdFor(JournalToday).single().minuteOfDay)
    }

    @Test
    fun aTapInTheGapBetweenCardsCreates() {
        show(JournalToday, j04)
        tapAt(JournalTimelineTags.entry(JournalEntryId("seed-0")), 6f)
        frame(2)
        assertEquals(1, createdFor(JournalToday).size)
    }

    @Test
    fun aTapOnACardEditsInsteadOfCreating() {
        show(JournalToday, j04)
        rule.onNodeWithTag(JournalTimelineTags.entry(JournalEntryId("seed-0"))).performClick()
        frame(2)
        assertEquals(0, createdFor(JournalToday).size)
        assertEquals(JournalEntryId("seed-0"), viewModel.edit.value?.id)
    }

    @Test
    fun aPastDayEntryTakesTheCurrentTimeAndStandsByItsOwnTime() {
        val past = dec(8)
        show(past, listOf(Triple(past, 9 * 60, "Early"), Triple(past, 18 * 60 + 40, "Late")))
        tapTimeline(400f)
        frame(2)
        settle()
        val created = createdFor(past).single()
        assertEquals(14 * 60 + 5, created.minuteOfDay)
        val early = bounds(JournalTimelineTags.entry(JournalEntryId("seed-0")))
        val late = bounds(JournalTimelineTags.entry(JournalEntryId("seed-1")))
        val mine = bounds(JournalTimelineTags.entry(created.id))
        assertTrue(early.bottom <= mine.top + 1f && mine.bottom <= late.top + 1f)
    }

    @Test
    fun theEdgesOfTheDayRoundIntoTheLastStepsOfTheDay() {
        clock.now = atTime(JournalToday, 0, 2)
        show(JournalToday, emptyList())
        tapTimeline(300f)
        frame(2)
        assertEquals(0, createdFor(JournalToday).single().minuteOfDay)
    }

    @Test
    fun theLastMinuteOfTheDayRoundsTo2355() {
        clock.now = atTime(JournalToday, 23, 59)
        show(JournalToday, emptyList())
        tapTimeline(300f)
        frame(2)
        assertEquals(23 * 60 + 55, createdFor(JournalToday).single().minuteOfDay)
    }

    private fun longPressTimeline(yFromTopDp: Float) {
        val point = Offset(0f, yFromTopDp)
        rule.onNodeWithTag(JournalTimelineTags.Root).performTouchInput { down(Offset(width / 2f, point.y * density)) }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag(JournalTimelineTags.Root).performTouchInput { up() }
        frame(3)
    }

    @Test
    fun aLongPressOnTheFreeSpaceCreatesNothing() {
        show(JournalToday, emptyList())
        longPressTimeline(300f)
        assertEquals(0, createdFor(JournalToday).size)
        assertNull(viewModel.edit.value)
    }

    @Test
    fun aLongPressOnTheFreeSpaceDuringTheEditKeepsTheEditAndTheFocus() {
        show(JournalToday, j04)
        editFirst()
        val edited = viewModel.edit.value
        assertNotNull(edited)
        val count = repository.entries.value.size
        clock.now += 5_000
        longPressTimeline(700f)
        settle()
        assertEquals(edited, viewModel.edit.value)
        assertEquals(count, repository.entries.value.size)
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).assertIsFocused()
    }

    @Test
    fun aDoubleTapCreatesOneEntry() {
        show(JournalToday, emptyList())
        rule.onNodeWithTag(JournalTimelineTags.Root).performTouchInput {
            click(Offset(width / 2f, 300f * density))
            click(Offset(width / 2f, 300f * density))
        }
        frame(2)
        assertEquals(1, createdFor(JournalToday).size)
    }

    @Test
    fun aTapInTheTailOfAHundredEntriesCreates() {
        val many = List(100) { Triple(JournalToday, it * 14, "Entry $it") }
        show(JournalToday, many)
        rule.onNodeWithTag(JournalTimelineTags.Root).performTouchInput { swipeUp(startY = height * 0.9f, endY = 0f, durationMillis = 100) }
        repeat(30) {
            rule.onNodeWithTag(JournalTimelineTags.Root).performTouchInput { swipeUp(startY = height * 0.9f, endY = 0f, durationMillis = 100) }
            settle()
        }
        val last = bounds(JournalTimelineTags.entry(JournalEntryId("seed-99")))
        val root = bounds(JournalTimelineTags.Root)
        val tail = (root.bottom - last.bottom) / density.density
        assertTrue("tail $tail dp", tail >= 120f)
        tapTimeline((last.bottom - root.top) / density.density + 100f)
        frame(2)
        assertEquals(1, createdFor(JournalToday).size)
    }

    private fun entryTag(id: String) = JournalTimelineTags.entry(JournalEntryId(id))

    private fun editFirst() {
        rule.onNodeWithTag(entryTag("seed-0")).performClick()
        frame(2)
        settle()
    }

    @Test
    fun aNewCardAppearsByExpansionAndTheFieldTakesFocus() {
        show(JournalToday, emptyList())
        tapTimeline(300f)
        frame(3)
        val id = createdFor(JournalToday).single().id
        val partial = bounds(entryTag(id.value)).height
        settle()
        val full = bounds(entryTag(id.value)).height
        assertTrue("partial $partial full $full", partial > 0f && partial < full - 1f)
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun theCreateButtonGoesOutOfTheEditAndBackAfterIt() {
        show(JournalToday, j04)
        rule.onNodeWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).assertIsDisplayed()
        editFirst()
        rule.onNodeWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).assertDoesNotExist()
        viewModel.onFinish()
        frame(2)
        settle()
        rule.onNodeWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun theEditPanelExpandsAndCollapsesWithItsActions() {
        show(JournalToday, j04)
        val before = bounds(entryTag("seed-0")).height
        rule.onNodeWithTag(entryTag("seed-0")).performClick()
        frame(6)
        val mid = bounds(entryTag("seed-0")).height
        val actionsMid = bounds(JournalEntryCardTags.Actions).height
        val actionsFull = 44f * density.density
        assertTrue("actions $actionsMid of $actionsFull", actionsMid > 0f && actionsMid < actionsFull - 1f)
        settle()
        val open = bounds(entryTag("seed-0")).height
        assertTrue("mid $mid open $open before $before", mid > before && mid < open - 1f)
        rule.onNodeWithTag(JournalEntryCardTags.Done, useUnmergedTree = true).performClick()
        frame(2)
        rule.onNodeWithTag(JournalEntryCardTags.Actions, useUnmergedTree = true).assertExists()
        val trace = (1..12).map { frame(); bounds(entryTag("seed-0")).height }
        val closing = trace.min()
        assertNull("edit ${viewModel.edit.value} trace $trace", viewModel.edit.value)
        settle()
        assertEquals(before, bounds(entryTag("seed-0")).height, 1f)
        assertTrue("closing $closing", closing < open - 1f && closing > before)
    }

    private fun optionalBounds(tag: String): Rect? =
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

    @Test
    fun theStripLeavesAndReturnsByAnimationAroundTheEdit() {
        show(JournalToday, j04)
        val full = bounds(JournalDayTags.Block).height
        rule.onNodeWithTag(entryTag("seed-0")).performClick()
        frame(3)
        val leaving = optionalBounds(JournalDayTags.Block)
        assertTrue("leaving $leaving full $full", leaving != null && leaving.height < full - 1f)
        settle()
        viewModel.onFinish()
        frame(3)
        val returning = optionalBounds(JournalDayTags.Block)
        assertTrue("returning $returning full $full", returning != null && returning.height < full - 1f)
        settle()
        assertEquals(full, bounds(JournalDayTags.Block).height, 1f)
    }

    @Test
    fun theStripIsGoneInTheEditAndReturnsAfterIt() {
        show(JournalToday, j04)
        rule.onNodeWithTag(JournalDayTags.Strip, useUnmergedTree = true).assertIsDisplayed()
        editFirst()
        rule.onNodeWithTag(JournalDayTags.Strip, useUnmergedTree = true).assertDoesNotExist()
        viewModel.onFinish()
        frame(2)
        settle()
        rule.onNodeWithTag(JournalDayTags.Strip, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun aTapOnFreeSpaceInTheEditEndsItWithoutCreating() {
        show(JournalToday, j04)
        editFirst()
        clock.now += 5_000
        tapTimeline(700f)
        frame(2)
        assertNull(viewModel.edit.value)
        assertEquals(0, createdFor(JournalToday).size)
    }

    private fun absorbedTap(onCard: Boolean, newEntry: Boolean) {
        if (newEntry) {
            show(JournalToday, j04)
            tapAt(entryTag("seed-2"), 24f)
            frame(3)
            settle()
        } else {
            show(JournalToday, j04)
            editFirst()
        }
        val count = repository.entries.value.size
        val edited = viewModel.edit.value
        assertNotNull(edited)
        clock.now += 5_000
        if (onCard) {
            val cardTag = JournalTimelineTags.card(if (newEntry) edited!!.id else JournalEntryId("seed-0"))
            val card = bounds(cardTag)
            val field = bounds(JournalEntryCardTags.Field)
            val root = bounds(JournalTimelineTags.Root)
            rule.onNodeWithTag(JournalTimelineTags.Root).performTouchInput {
                click(Offset(card.left - root.left + 4f * density, field.center.y - root.top))
            }
        } else {
            rule.onNodeWithTag(JournalEntryCardTags.Actions, useUnmergedTree = true)
                .performTouchInput { click(centerLeft + Offset(8f, 0f)) }
        }
        frame(3)
        settle()
        assertEquals(edited, viewModel.edit.value)
        assertEquals(count, repository.entries.value.size)
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).assertExists()
    }

    private fun assertOnlyLabelledButtonsUnderTheCard(id: JournalEntryId) {
        val allowed = setOf(JournalEntryCardTags.Field, JournalEntryCardTags.Delete, JournalEntryCardTags.Done)
        val nodes = rule.onAllNodes(
            hasClickAction() and hasAnyAncestor(hasTestTag(JournalTimelineTags.card(id))),
        ).fetchSemanticsNodes()
        val tags = nodes.map { it.config.getOrNull(SemanticsProperties.TestTag) }
        assertTrue("clickable nodes under the card: $tags", nodes.isNotEmpty() && tags.all { it in allowed })
        nodes.filter { it.config.getOrNull(SemanticsProperties.TestTag) != JournalEntryCardTags.Field }.forEach { node ->
            val label = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty() +
                node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
            assertTrue("no label on ${node.config}", label.isNotBlank())
            assertEquals(Role.Button, node.config.getOrNull(SemanticsProperties.Role))
        }
    }

    @Test
    fun theEditOfAnEntryExposesOnlyTheFieldAndTheLabelledButtonsToAccessibility() {
        show(JournalToday, j04)
        editFirst()
        assertOnlyLabelledButtonsUnderTheCard(JournalEntryId("seed-0"))
    }

    @Test
    fun theEditOfANewEntryExposesOnlyTheFieldAndTheLabelledButtonsToAccessibility() {
        show(JournalToday, j04)
        tapAt(entryTag("seed-2"), 24f)
        frame(3)
        settle()
        assertOnlyLabelledButtonsUnderTheCard(viewModel.edit.value!!.id)
    }

    @Test fun aTapOnTheActionRowOfANewEntryDoesNotEndTheEdit() = absorbedTap(onCard = false, newEntry = true)

    @Test fun aTapOnTheActionRowOfAnEntryDoesNotEndTheEdit() = absorbedTap(onCard = false, newEntry = false)

    @Test fun aTapOnTheSidePaddingOfANewEntryDoesNotEndTheEdit() = absorbedTap(onCard = true, newEntry = true)

    @Test fun aTapOnTheSidePaddingOfAnEntryDoesNotEndTheEdit() = absorbedTap(onCard = true, newEntry = false)

    @Test
    fun theSystemBackEndsTheEditAndKeepsTheScreen() {
        show(JournalToday, j04)
        editFirst()
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        frame(2)
        settle()
        assertNull(viewModel.edit.value)
        assertEquals(JournalToday, layer.openDay)
    }

    @Test
    fun deleteShrinksTheCardAndShowsTheUndoSnackbar() {
        show(JournalToday, j04)
        editFirst()
        val full = bounds(entryTag("seed-0")).height
        rule.onNodeWithTag(JournalEntryCardTags.Delete, useUnmergedTree = true).performClick()
        frame(3)
        val mid = bounds(entryTag("seed-0")).height
        assertTrue("mid $mid full $full", mid < full - 1f)
        settle()
        rule.onNodeWithTag(entryTag("seed-0")).assertDoesNotExist()
        rule.onNodeWithText("Entry deleted").assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick()
        frame(2)
        settle()
        rule.onNodeWithTag(entryTag("seed-0")).assertIsDisplayed()
    }

    private fun pullHeader(fraction: Float) {
        val height = 812f * density.density
        rule.onNodeWithTag(JournalDayTags.Header).performTouchInput {
            swipe(center, center + Offset(0f, height * fraction), durationMillis = 600)
        }
    }

    @Test
    fun theStripGrowsBackFrameByFrameAfterAShortPullEndedTheEdit() {
        show(JournalToday, j04)
        val full = bounds(JournalDayTags.Block).height
        editFirst()
        rule.onAllNodesWithTag(JournalDayTags.Block, useUnmergedTree = true).assertCountEquals(0)
        pullHeader(0.10f)
        val heights = mutableListOf<Float>()
        repeat(120) {
            frame()
            val nodes = rule.onAllNodesWithTag(JournalDayTags.Block, useUnmergedTree = true).fetchSemanticsNodes()
            if (nodes.isNotEmpty()) heights += nodes.first().boundsInRoot.height
        }
        assertNotNull(layer.openDay)
        assertTrue("strip never came back", heights.isNotEmpty())
        assertEquals(full, heights.last(), 2f)
        assertTrue("strip jumped to full height at once: ${heights.take(12)}", heights.first() < full - 2f)
    }

    @Test
    fun aTwentyPercentPullOverAnEmptiedEntryClosesTheScreenAndTheUndoBringsTheEntryBack() {
        show(JournalToday, j04)
        editFirst()
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).performTextReplacement("")
        frame(2)
        pullHeader(0.20f)
        settle()
        assertNull(layer.openDay)
        rule.onNodeWithText("Entry deleted").assertIsDisplayed()
        assertEquals(0, repository.entries.value.count { it.id.value == "seed-0" })
        rule.onNodeWithText("Undo").performClick()
        frame(2)
        settle()
        assertEquals(1, repository.entries.value.count { it.id.value == "seed-0" })
        assertEquals("Morning", repository.entries.value.first { it.id.value == "seed-0" }.text)
    }

    @Test
    fun anEntryArrivingFromTheSourceIntoTheOpenDayGrowsFrameByFrame() {
        show(JournalToday, j04)
        repository.entries.value = repository.entries.value + journalEntry(JournalToday, 12 * 60, "From sync", id = "remote-1")
        val heights = mutableListOf<Float>()
        repeat(120) {
            frame()
            val nodes = rule.onAllNodesWithTag(entryTag("remote-1"), useUnmergedTree = true).fetchSemanticsNodes()
            if (nodes.isNotEmpty()) heights += nodes.first().boundsInRoot.height
        }
        assertTrue("card never appeared", heights.isNotEmpty())
        val full = heights.last()
        assertTrue("card appeared at full height at once: ${heights.take(12)}", heights.first() < full - 2f)
        assertTrue("height must not shrink while growing: ${heights.take(30)}", heights.zipWithNext().all { (a, b) -> b >= a - 1f })
    }

    @Test
    fun theNowRowKeepsItsWeightWhenAnEntryIsDeleted() {
        show(JournalToday, listOf(Triple(JournalToday, 14 * 60, "Now-ish"), Triple(JournalToday, 9 * 60, "Morning")))
        val before = bounds(JournalTimelineTags.NowRow).height
        rule.onNodeWithTag(entryTag("seed-0")).performClick()
        frame(2)
        settle()
        rule.onNodeWithTag(JournalEntryCardTags.Delete, useUnmergedTree = true).performClick()
        repeat(40) {
            frame()
            val nowHeight = bounds(JournalTimelineTags.NowRow).height
            assertTrue("frame $it now $nowHeight before $before", nowHeight >= before * 0.99f)
        }
    }

    @Test
    fun anEmptyNewEntryDisappearsWithoutASnackbar() {
        show(JournalToday, emptyList())
        tapTimeline(300f)
        frame(2)
        settle()
        viewModel.onFinish()
        frame(2)
        settle()
        assertEquals(0, createdFor(JournalToday).size)
        rule.onNodeWithText("Entry deleted").assertDoesNotExist()
    }

    @Test
    fun aRemoteVersionDoesNotOverwriteTheFieldBeingEdited() {
        show(JournalToday, j04)
        editFirst()
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).performTextReplacement("typed locally")
        frame(2)
        repository.entries.value = repository.entries.value.map {
            if (it.id.value == "seed-0") it.copy(text = "remote", updatedAt = 9_999_999L) else it
        }
        frame(2)
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).assertTextEquals("typed locally")
        settle()
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).assertTextEquals("typed locally")
        rule.onNodeWithTag(JournalEntryCardTags.Done, useUnmergedTree = true).performClick()
        frame(2)
        settle()
        assertEquals("typed locally", repository.entries.value.first { it.id.value == "seed-0" }.text)
    }

    private val j04Seven = listOf(Triple(JournalToday, 9 * 60 + 7, "Morning"))

    private fun openTimeDialog() {
        rule.onNodeWithContentDescription("Change time, 09:07").performClick()
        frame(2)
        settle()
        rule.onNodeWithTag(JournalTimeDialogTags.Dialog).assertIsDisplayed()
        rule.onNodeWithText("Entry time").assertIsDisplayed()
    }

    @Test
    fun cancelInTheTimeDialogChangesNothing() {
        show(JournalToday, j04Seven)
        openTimeDialog()
        rule.onNodeWithTag(JournalTimeDialogTags.Dismiss).performClick()
        frame(2)
        settle()
        rule.onNodeWithTag(JournalTimeDialogTags.Dialog).assertDoesNotExist()
        assertTrue(repository.writes.toString(), repository.writes.none { it.startsWith("move:") })
        assertEquals(9 * 60 + 7, repository.entries.value.first { it.id.value == "seed-0" }.minuteOfDay)
    }

    @Test
    fun okInTheTimeDialogMovesTheEntryToTheRoundedTime() {
        show(JournalToday, j04Seven)
        openTimeDialog()
        rule.onNodeWithTag(JournalTimeDialogTags.Confirm).performClick()
        frame(2)
        settle()
        rule.onNodeWithTag(JournalTimeDialogTags.Dialog).assertDoesNotExist()
        assertTrue(repository.writes.toString(), "move:seed-0:545" in repository.writes)
        assertEquals(545, repository.entries.value.first { it.id.value == "seed-0" }.minuteOfDay)
    }

    @Test
    fun aNewTimeReordersTheStackWithAnAnimation() {
        show(JournalToday, j04)
        val before = bounds(entryTag("seed-0")).top
        editFirst()
        viewModel.onTimeChosen(JournalEntryId("seed-0"), 16 * 60)
        frame(3)
        val mid = bounds(entryTag("seed-0")).top
        settle()
        val after = bounds(entryTag("seed-0")).top
        assertTrue("before $before mid $mid after $after", after > before && mid < after - 1f)
    }

    private fun arrow() = rule.onAllNodesWithContentDescription("Back").onLast()

    private fun actionsDp(): Float? {
        val actions = optionalBounds(JournalEntryCardTags.Actions) ?: return null
        return actions.height / bounds(JournalTimelineTags.Root).width * 375f
    }

    private fun rootGap(id: String): Float {
        val root = bounds(JournalTimelineTags.Root)
        return (bounds(entryTag(id)).top - root.top) / root.width * 375f
    }

    @Test
    fun theArrowEndsTheEditSavesTheTextAndClosesTheDayWithTheLayoutFrozen() {
        show(JournalToday, j04)
        editFirst()
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).performTextReplacement("kept")
        frame(2)
        val gap = rootGap("seed-1")
        val actionsFull = actionsDp()!!
        arrow().performClick()
        repeat(8) {
            frame()
            assertEquals("frame $it", gap, rootGap("seed-1"), 1f)
            assertEquals("actions frame $it", actionsFull, actionsDp() ?: -1f, 1f)
            rule.onNodeWithTag(JournalDayTags.Strip, useUnmergedTree = true).assertDoesNotExist()
        }
        settle()
        assertNull(layer.openDay)
        assertNull(viewModel.edit.value)
        assertEquals("kept", repository.entries.value.first { it.id.value == "seed-0" }.text)
    }

    @Test
    fun theArrowWithErasedTextShowsTheUndoSnackbarOnTheJournal() {
        show(JournalToday, j04)
        editFirst()
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).performTextReplacement("")
        frame(2)
        arrow().performClick()
        frame(3)
        settle()
        assertNull(layer.openDay)
        rule.onNodeWithText("Entry deleted").assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick()
        frame(2)
        settle()
        assertEquals("Morning", repository.entries.value.first { it.id.value == "seed-0" }.text)
    }

    @Test
    fun theArrowKeepsANewEntryWithText() {
        show(JournalToday, emptyList())
        tapTimeline(300f)
        frame(2)
        settle()
        val id = createdFor(JournalToday).single().id
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).performTextReplacement("fresh")
        frame(2)
        arrow().performClick()
        frame(3)
        settle()
        assertNull(layer.openDay)
        assertEquals("fresh", repository.pushed[id])
        assertTrue(repository.entries.value.single().text == "fresh" && !repository.entries.value.single().isNew)
    }

    @Test
    fun theArrowDropsAnEmptyNewEntryWithoutSyncOrSnackbar() {
        show(JournalToday, emptyList())
        tapTimeline(300f)
        frame(2)
        settle()
        assertEquals(1, createdFor(JournalToday).size)
        arrow().performClick()
        frame(3)
        settle()
        assertNull(layer.openDay)
        assertTrue(repository.entries.value.isEmpty())
        assertTrue(repository.pushed.isEmpty())
        rule.onNodeWithText("Entry deleted").assertDoesNotExist()
    }

    @Test
    fun aHeaderPullInTheEditFreezesTheLayoutAndLetsGoBackToTheDay() {
        show(JournalToday, j04)
        editFirst()
        val gap = rootGap("seed-1")
        val actionsFull = actionsDp()!!
        val screen = 812f * density.density
        rule.onNodeWithTag(JournalDayTags.Header, useUnmergedTree = true).performTouchInput {
            down(center)
            moveBy(Offset(0f, 40f))
            moveBy(Offset(0f, screen * 0.1f - 40f))
        }
        repeat(8) {
            frame()
            assertEquals("frame $it", gap, rootGap("seed-1"), 1f)
            assertEquals("actions frame $it", actionsFull, actionsDp() ?: -1f, 1f)
            rule.onNodeWithTag(JournalDayTags.Strip, useUnmergedTree = true).assertDoesNotExist()
        }
        rule.onNodeWithTag(JournalDayTags.Header, useUnmergedTree = true).performTouchInput { up() }
        settle()
        assertEquals(JournalToday, layer.openDay)
        assertNull(viewModel.edit.value)
        rule.onNodeWithTag(JournalDayTags.Strip, useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(JournalEntryCardTags.Actions, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theTodayButtonInTheEditEndsItWithTheTextSavedAndBackStaysInTheJournal() {
        val past = dec(8)
        show(past, listOf(Triple(past, 9 * 60, "Early")))
        editFirst()
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).performTextReplacement("typed")
        frame(2)
        rule.onNodeWithTag(JournalDayTags.TodayButton, useUnmergedTree = true).performClick()
        frame(2)
        settle()
        assertNull(viewModel.edit.value)
        assertEquals("typed", repository.entries.value.first { it.id.value == "seed-0" }.text)
        rule.onNodeWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).assertIsDisplayed()
        var finishing = true
        rule.activityRule.scenario.onActivity {
            it.onBackPressedDispatcher.onBackPressed()
            finishing = it.isFinishing
        }
        frame(3)
        settle()
        assertTrue("the back press left the journal", !finishing)
        assertNull(layer.openDay)
    }

    private fun createButtonWidth(): Float? = optionalBounds(JournalCreateButtonTags.Button)?.width

    private fun assertScaled(widths: List<Float?>) {
        val full = 52f * density.density
        val low = full * 0.6f
        assertTrue("widths $widths", widths.any { it != null && it > low && it < full - 1f })
    }

    @Test
    fun theCreateButtonScalesOutOfTheEditAndBackAfterIt() {
        show(JournalToday, j04)
        rule.onNodeWithTag(entryTag("seed-0")).performClick()
        assertScaled((1..10).map { frame(); createButtonWidth() })
        settle()
        rule.onNodeWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).assertDoesNotExist()
        viewModel.onFinish()
        assertScaled((1..10).map { frame(); createButtonWidth() })
    }

    @Test
    fun theCreateButtonScalesOutWhenTheMonthOpensAndBackWhenItFolds() {
        show(JournalToday, j04)
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        assertScaled((1..10).map { frame(); createButtonWidth() })
        settle()
        rule.onNodeWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        assertScaled((1..150).map { frame(); createButtonWidth() })
    }

    @Test
    fun aDoubleClickOnThePlusCreatesOneEntry() {
        show(JournalToday, j04)
        val plus = rule.onNodeWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true)
        plus.performClick()
        plus.performClick()
        frame(2)
        assertEquals(1, createdFor(JournalToday).size)
        assertNotNull(viewModel.edit.value)
    }

    @Test
    fun theCardHoldsItsPlaceWhenTheStripLeavesAndComesBack() {
        val many = List(30) { Triple(JournalToday, it * 40, "Entry $it") }
        show(JournalToday, many)
        val id = "seed-20"
        val before = bounds(entryTag(id)).top
        assertTrue("card off screen $before", before > 0f)
        rule.onNodeWithTag(entryTag(id)).performClick()
        frame(2)
        settle()
        val during = bounds(entryTag(id)).top
        assertEquals("before $before during $during", before, during, 2f * density.density)
        viewModel.onFinish()
        frame(2)
        settle()
        assertEquals(before, bounds(entryTag(id)).top, 2f * density.density)
    }

    @Test
    fun theEditSurvivesARotationWithItsTextAndStripState() {
        val tester = StateRestorationTester(rule)
        restoration = tester
        show(JournalToday, j04)
        editFirst()
        viewModel.onTextChange("typed")
        frame(2)
        val layerBefore = layer
        rule.mainClock.autoAdvance = true
        tester.emulateSavedInstanceStateRestore()
        rule.mainClock.autoAdvance = false
        frame(3)
        settle()
        assertTrue("composition was not recreated", layer !== layerBefore)
        assertEquals("typed", viewModel.edit.value?.text)
        assertEquals(JournalToday, layer.openDay)
        rule.onNodeWithTag(JournalDayTags.Strip, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun theTimeChosenInTheDialogOfANewEntryAndTheEditSurviveARotation() {
        val tester = StateRestorationTester(rule)
        restoration = tester
        show(JournalToday, j04)
        tapAt(entryTag("seed-2"), 24f)
        frame(3)
        settle()
        val edited = viewModel.edit.value
        assertNotNull(edited)
        assertEquals(14 * 60 + 5, edited!!.minuteOfDay)
        rule.onNodeWithContentDescription("Change time, 14:05").performClick()
        frame(2)
        settle()
        rule.onNode(hasContentDescription("7 hours")).performClick()
        frame(2)
        settle()
        rule.onNode(hasContentDescription("30 minutes")).performClick()
        frame(2)
        settle()
        rule.mainClock.autoAdvance = true
        tester.emulateSavedInstanceStateRestore()
        rule.mainClock.autoAdvance = false
        frame(3)
        settle()
        rule.onNodeWithTag(JournalTimeDialogTags.Dialog).assertIsDisplayed()
        assertEquals(edited, viewModel.edit.value)
        rule.onNodeWithTag(JournalTimeDialogTags.Confirm).performClick()
        frame(2)
        settle()
        rule.onNodeWithTag(JournalTimeDialogTags.Dialog).assertDoesNotExist()
        assertEquals(7 * 60 + 30, repository.entries.value.first { it.id == edited.id }.minuteOfDay)
        assertEquals(edited.id, viewModel.edit.value?.id)
        rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).assertIsFocused()
    }

    @Test
    fun theDialogSurvivesARotation() {
        val tester = StateRestorationTester(rule)
        restoration = tester
        show(JournalToday, j04)
        rule.onNodeWithContentDescription("Change time, 09:00").performClick()
        frame(2)
        settle()
        rule.mainClock.autoAdvance = true
        tester.emulateSavedInstanceStateRestore()
        rule.mainClock.autoAdvance = false
        frame(3)
        settle()
        rule.onNodeWithTag(JournalTimeDialogTags.Dialog).assertIsDisplayed()
    }

    @Test
    fun theClassicSkinCreatesAndEditsToo() {
        show(JournalToday, j04, classic = true)
        rule.onNodeWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).performClick()
        frame(2)
        assertEquals(1, createdFor(JournalToday).size)
        assertNotNull(viewModel.edit.value)
    }

    private val twoAtNine = listOf(
        Triple(JournalToday, 9 * 60, "первая"),
        Triple(JournalToday, 9 * 60, "вторая"),
    )

    private fun field() = rule.onNodeWithTag(JournalEntryCardTags.Field, useUnmergedTree = true)

    private fun fieldId() = field().fetchSemanticsNode().id

    private fun fieldText() = field().fetchSemanticsNode().config
        .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.EditableText)?.text

    private fun fieldSelection() = field().fetchSemanticsNode().config
        .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TextSelectionRange)

    private fun editTypedWithCursorAfterFirstLetter() {
        editFirst()
        field().performTextReplacement("абвг")
        frame(2)
        field().performTextInputSelection(TextRange(1))
        frame(2)
        settle()
    }

    private fun assertNoStripPlusOrSnackbar() {
        rule.onNodeWithTag(JournalDayTags.Strip, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(JournalCreateButtonTags.Button, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("Entry deleted").assertDoesNotExist()
    }

    @Test
    fun aDeletionArrivingDuringEditKeepsTheCardFieldFocusAndCursorInPlace() {
        show(JournalToday, twoAtNine)
        editTypedWithCursorAfterFirstLetter()
        val top = rootGap("seed-0")
        val height = bounds(entryTag("seed-0")).height
        val secondTop = rootGap("seed-1")
        val id = fieldId()
        repository.remoteDelete(JournalEntryId("seed-0"))
        frame(2)
        listOf(0, 1).forEach { phase ->
            if (phase == 1) settle()
            assertEquals(1, rule.onAllNodesWithTag(JournalEntryCardTags.Field, useUnmergedTree = true).fetchSemanticsNodes().size)
            assertEquals("абвг", fieldText())
            assertEquals(top, rootGap("seed-0"), 1f)
            assertEquals(height, bounds(entryTag("seed-0")).height, 1f * density.density)
            assertEquals(secondTop, rootGap("seed-1"), 1f)
            assertEquals(id, fieldId())
            assertEquals(TextRange(1), fieldSelection())
            field().assertIsFocused()
            assertNoStripPlusOrSnackbar()
        }
        field().performTextInput("д")
        frame(2)
        assertEquals("адбвг", fieldText())
        assertTrue(repository.writes.toString(), repository.writes.any { it.startsWith("continue:seed-0:") })
    }

    @Test
    fun theContinuedEntryFinishesRegularAndTheDeletedOneStaysGone() {
        show(JournalToday, twoAtNine)
        editTypedWithCursorAfterFirstLetter()
        repository.remoteDelete(JournalEntryId("seed-0"))
        frame(2)
        settle()
        rule.onNodeWithTag(JournalEntryCardTags.Done, useUnmergedTree = true).performClick()
        frame(2)
        settle()
        val texts = repository.entries.value.map { it.text }
        assertEquals(listOf("вторая", "абвг").sorted(), texts.sorted())
        assertTrue(repository.entries.value.none { it.isNew })
        assertTrue(repository.removed.containsKey(JournalEntryId("seed-0")))
        rule.onNodeWithText("Entry deleted").assertDoesNotExist()
    }

    @Test
    fun aVersionOnAnotherDayKeepsTheFieldInPlaceAndFinishMovesTheEntryWithTheFieldText() {
        show(JournalToday, j04)
        editFirst()
        field().performTextReplacement("абвг")
        frame(2)
        val top = rootGap("seed-0")
        val id = fieldId()
        repository.remoteMove(JournalEntryId("seed-0"), dec(8), 11 * 60)
        frame(3)
        assertEquals(top, rootGap("seed-0"), 1f)
        settle()
        assertEquals(top, rootGap("seed-0"), 1f)
        assertEquals(id, fieldId())
        assertEquals("абвг", fieldText())
        assertEquals(j04.size, repository.entries.value.size)
        rule.onNodeWithTag(JournalEntryCardTags.Done, useUnmergedTree = true).performClick()
        frame(2)
        settle()
        rule.onNodeWithTag(entryTag("seed-0")).assertDoesNotExist()
        val moved = repository.entries.value.first { it.id.value == "seed-0" }
        assertEquals(dec(8), moved.date)
        assertEquals("абвг", moved.text)
    }

    @Test
    fun aVersionAtAnotherTimeOfTheSameDayKeepsTheCardInPlaceWithItsOriginalTimeUntilFinish() {
        show(JournalToday, j04)
        editFirst()
        field().performTextReplacement("абвг")
        frame(2)
        val top = rootGap("seed-0")
        val id = fieldId()
        repository.remoteMove(JournalEntryId("seed-0"), JournalToday, 11 * 60)
        frame(3)
        assertEquals(top, rootGap("seed-0"), 1f)
        settle()
        assertEquals(top, rootGap("seed-0"), 1f)
        assertEquals(id, fieldId())
        rule.onNodeWithContentDescription("Change time, 09:00").assertIsDisplayed()
        rule.onNodeWithTag(JournalEntryCardTags.Done, useUnmergedTree = true).performClick()
        frame(2)
        settle()
        val moved = repository.entries.value.first { it.id.value == "seed-0" }
        assertEquals(11 * 60, moved.minuteOfDay)
        assertEquals("абвг", moved.text)
        assertTrue(rootGap("seed-0") > rootGap("seed-1"))
    }

    @Test
    fun aTimeChosenIntoABusyStepPutsTheEditedCardLastAtOnceAndKeepsItThereAfterFinish() {
        show(JournalToday, j04)
        editFirst()
        viewModel.onTimeChosen(JournalEntryId("seed-0"), 10 * 60 + 30)
        frame(2)
        settle()
        val top = rootGap("seed-0")
        assertTrue("edited ${rootGap("seed-0")} second ${rootGap("seed-1")}", top > rootGap("seed-1"))
        rule.onNodeWithTag(JournalEntryCardTags.Done, useUnmergedTree = true).performClick()
        frame(2)
        settle()
        assertEquals(top, rootGap("seed-0"), 1f)
    }
}
