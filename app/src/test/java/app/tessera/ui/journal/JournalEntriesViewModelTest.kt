package app.tessera.ui.journal

import app.cash.turbine.test
import app.tessera.core.util.Clock
import app.tessera.domain.model.JournalEntryId
import app.tessera.test.fakes.FakeUserPreferences
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class JournalEntriesViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val previousZone = TimeZone.getDefault()
    private val today = LocalDate.of(2026, 12, 14)
    private val past = LocalDate.of(2026, 12, 3)
    private val clock = object : Clock {
        var now = at(14, 7)
        override fun nowMs() = now
    }

    private fun at(hour: Int, minute: Int) = today.atTime(hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()

    @BeforeEach
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC))
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
        TimeZone.setDefault(previousZone)
    }

    private fun viewModel(repository: FakeJournalRepository) = JournalViewModel(repository, FakeUserPreferences(), clock)

    private fun minuteOf(repository: FakeJournalRepository, id: JournalEntryId) =
        repository.entries.value.first { it.id == id }.minuteOfDay

    @Test
    fun aNewEntryTakesTheCurrentTimeRoundedDownInAnyDay() = runTest(dispatcher) {
        val repository = FakeJournalRepository()
        val viewModel = viewModel(repository)
        viewModel.onCreate(today)
        assertEquals(14 * 60 + 5, repository.entries.value.single().minuteOfDay)
        viewModel.onFinish()
        viewModel.onCreate(past)
        val pastEntry = repository.entries.value.first { it.date == past }
        assertEquals(14 * 60 + 5, pastEntry.minuteOfDay)
    }

    @Test
    fun theEdgesOfTheDayRoundIntoTheLastStepsOfTheDay() = runTest(dispatcher) {
        val repository = FakeJournalRepository()
        val viewModel = viewModel(repository)
        clock.now = at(0, 2)
        viewModel.onCreate(past)
        assertEquals(0, repository.entries.value.single().minuteOfDay)
        viewModel.onFinish()
        clock.now = at(23, 59)
        viewModel.onCreate(past)
        assertEquals(23 * 60 + 55, repository.entries.value.single().minuteOfDay)
    }

    @Test
    fun aFutureTimeOfTodayIsWritableAndTheNewEntryIsOpenForEditing() = runTest(dispatcher) {
        val repository = FakeJournalRepository()
        val viewModel = viewModel(repository)
        viewModel.onCreate(today)
        val edit = viewModel.edit.value!!
        assertTrue(edit.isNew)
        viewModel.onTimeChosen(edit.id, 23 * 60 + 55)
        runCurrent()
        assertEquals(23 * 60 + 55, minuteOf(repository, edit.id))
        assertEquals(23 * 60 + 55, viewModel.edit.value?.minuteOfDay)
    }

    @Test
    fun aNewEntryStaysOffTheSyncUntilItLeavesEditingWithText() = runTest(dispatcher) {
        val repository = FakeJournalRepository()
        val viewModel = viewModel(repository)
        viewModel.onCreate(today)
        val id = viewModel.edit.value!!.id
        viewModel.onTextChange("abc")
        advanceTimeBy(300)
        runCurrent()
        assertEquals(listOf("create:new-1", "text:new-1:abc"), repository.writes)
        assertTrue(repository.pushed.isEmpty())
        viewModel.onFinish()
        runCurrent()
        assertEquals("abc", repository.pushed[id])
        assertFalse(repository.entries.value.single().isNew)
    }

    @Test
    fun anEmptyNewEntryVanishesWithoutSnackbarAndSync() = runTest(dispatcher) {
        val repository = FakeJournalRepository()
        val viewModel = viewModel(repository)
        viewModel.events.test {
            viewModel.onCreate(today)
            viewModel.onTextChange("   ")
            viewModel.onFinish()
            runCurrent()
            expectNoEvents()
        }
        assertTrue(repository.entries.value.isEmpty())
        assertTrue(repository.pushed.isEmpty())
    }

    @Test
    fun theTextIsSavedWhileTyping() = runTest(dispatcher) {
        val repository = FakeJournalRepository()
        val viewModel = viewModel(repository)
        viewModel.onCreate(today)
        viewModel.onTextChange("а")
        advanceTimeBy(100)
        assertEquals("", repository.entries.value.single().text)
        advanceTimeBy(200)
        runCurrent()
        assertEquals("а", repository.entries.value.single().text)
        viewModel.onTextChange("аб")
        advanceTimeBy(300)
        runCurrent()
        assertEquals("аб", repository.entries.value.single().text)
    }

    @Test
    fun aVersionComingFromTheSyncDoesNotTouchTheEditedText() = runTest(dispatcher) {
        val entry = journalEntry(today, 14 * 60, "mine", id = "a")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        viewModel.onStartEdit(today, JournalLine(entry.id, entry.minuteOfDay, "mine", "mine"))
        viewModel.onTextChange("mine and more")
        repository.entries.value = listOf(entry.copy(text = "from the other device", updatedAt = 9_999_999L))
        runCurrent()
        assertEquals("mine and more", viewModel.edit.value?.text)
        viewModel.onFinish()
        runCurrent()
        assertEquals("mine and more", repository.entries.value.single().text)
    }

    @Test
    fun deletingARegularEntryGivesAnUndoEventThatBringsItBack() = runTest(dispatcher) {
        val entry = journalEntry(today, 14 * 60, "keep me", id = "a")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        viewModel.events.test {
            viewModel.onStartEdit(today, JournalLine(entry.id, entry.minuteOfDay, "keep me", "keep me"))
            viewModel.onDelete()
            val event = awaitItem() as JournalEvent.EntryDeleted
            assertEquals("keep me", event.text)
            assertTrue(repository.entries.value.isEmpty())
            viewModel.onUndoDelete(event.id, event.text)
            runCurrent()
            assertEquals("keep me", repository.entries.value.single().text)
            assertEquals(14 * 60, repository.entries.value.single().minuteOfDay)
        }
    }

    @Test
    fun erasingTheTextOfARegularEntryIsADeleteWithTheOriginalTextToRestore() = runTest(dispatcher) {
        val entry = journalEntry(today, 14 * 60, "was here", id = "a")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        viewModel.events.test {
            viewModel.onStartEdit(today, JournalLine(entry.id, entry.minuteOfDay, "was here", "was here"))
            viewModel.onTextChange("")
            viewModel.onFinish()
            val event = awaitItem() as JournalEvent.EntryDeleted
            assertEquals("was here", event.text)
            assertTrue(repository.entries.value.isEmpty())
        }
    }

    @Test
    fun deletingANewEntryGivesNoSnackbar() = runTest(dispatcher) {
        val repository = FakeJournalRepository()
        val viewModel = viewModel(repository)
        viewModel.events.test {
            viewModel.onCreate(today)
            viewModel.onTextChange("draft")
            viewModel.onDelete()
            runCurrent()
            expectNoEvents()
        }
        assertTrue(repository.entries.value.isEmpty())
        assertNull(viewModel.edit.value)
    }

    @Test
    fun aSecondTapInsideTheDoubleTapWindowDoesNothing() = runTest(dispatcher) {
        val repository = FakeJournalRepository()
        val viewModel = viewModel(repository)
        viewModel.onFreeTap(today, 300)
        clock.now += 100
        viewModel.onFreeTap(today, 300)
        assertEquals(1, repository.entries.value.size)
        assertNotNull(viewModel.edit.value)
    }

    @Test
    fun aFreeTapAfterTheWindowEndsTheEditAndCreatesNothing() = runTest(dispatcher) {
        val repository = FakeJournalRepository()
        val viewModel = viewModel(repository)
        viewModel.onFreeTap(today, 300)
        viewModel.onTextChange("x")
        clock.now += 500
        viewModel.onFreeTap(today, 300)
        runCurrent()
        assertNull(viewModel.edit.value)
        assertEquals(1, repository.entries.value.size)
        assertFalse(repository.entries.value.single().isNew)
    }

    @Test
    fun theTimelineKeepsTheEditedEmptyEntryWhileTheFeedDoesNot() = runTest(dispatcher) {
        val repository = FakeJournalRepository()
        val viewModel = viewModel(repository)
        viewModel.state.test {
            expectMostRecentItem()
            viewModel.onCreate(today)
            val content = expectMostRecentItem() as JournalState.Content
            assertEquals(1, content.timeline[today].orEmpty().size)
            assertTrue(content.byDate[today].orEmpty().isEmpty())
            viewModel.onFinish()
            runCurrent()
            val after = expectMostRecentItem() as JournalState.Content
            assertTrue(after.timeline[today].orEmpty().isEmpty())
        }
    }

    @Test
    fun startingToEditAnotherEntrySavesTheFirstOne() = runTest(dispatcher) {
        val first = journalEntry(today, 600, "one", id = "a")
        val second = journalEntry(today, 660, "two", id = "b")
        val repository = FakeJournalRepository(listOf(first, second))
        val viewModel = viewModel(repository)
        viewModel.onStartEdit(today, JournalLine(first.id, 600, "one", "one"))
        viewModel.onTextChange("one!")
        viewModel.onStartEdit(today, JournalLine(second.id, 660, "two", "two"))
        runCurrent()
        assertEquals(second.id, viewModel.edit.value?.id)
        assertEquals("one!", repository.entries.value.first { it.id == first.id }.text)
    }

    @Test
    fun aTimeFromTheDialogIsRoundedDownAndPlacedLastInTheStep() = runTest(dispatcher) {
        val first = journalEntry(today, 600, "one", id = "a")
        val second = journalEntry(today, 700, "two", id = "b")
        val repository = FakeJournalRepository(listOf(first, second))
        val viewModel = viewModel(repository)
        viewModel.onTimeChosen(second.id, 10 * 60 + 3)
        runCurrent()
        val order = repository.observeDay(today).let { flow ->
            var result = emptyList<String>()
            flow.test { result = awaitItem().map { it.id.value }; cancelAndIgnoreRemainingEvents() }
            result
        }
        assertEquals(listOf("a", "b"), order)
        assertEquals(600, minuteOf(repository, second.id))
    }

    @Test
    fun tapsAndCreateCallsWhileTheEntryIsBeingCreatedMakeOneEntryAndNoForeignEdit() = runTest(dispatcher) {
        val other = journalEntry(today, 600, "other", id = "a")
        val repository = FakeJournalRepository(listOf(other))
        val gate = CompletableDeferred<Unit>()
        repository.createGate = gate
        val viewModel = viewModel(repository)
        viewModel.onFreeTap(today, 300)
        viewModel.onFreeTap(today, 300)
        viewModel.onCreate(today)
        viewModel.onStartEdit(today, JournalLine(other.id, 600, "other", "other"))
        assertNull(viewModel.edit.value)
        gate.complete(Unit)
        runCurrent()
        assertEquals(1, repository.entries.value.count { it.id.value.startsWith("new-") })
        assertTrue(viewModel.edit.value!!.isNew)
    }

    @Test
    fun aLetterTypedWhileTheSaveIsWritingIsSavedWithoutFurtherInput() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "", id = "a")
        val repository = FakeJournalRepository(listOf(entry))
        val gate = CompletableDeferred<Unit>()
        repository.updateGate = gate
        val viewModel = viewModel(repository)
        viewModel.onStartEdit(today, JournalLine(entry.id, 600, "", ""))
        viewModel.onTextChange("a")
        advanceTimeBy(300)
        viewModel.onTextChange("ab")
        gate.complete(Unit)
        advanceTimeBy(300)
        runCurrent()
        assertEquals("ab", repository.entries.value.single().text)
    }

    private fun editRegular(repository: FakeJournalRepository, viewModel: JournalViewModel, entry: app.tessera.domain.model.JournalEntry, typed: String) {
        viewModel.onStartEdit(entry.date, JournalLine(entry.id, entry.minuteOfDay, entry.text, entry.text))
        viewModel.onTextChange(typed)
    }

    @Test
    fun aDeletionArrivingDuringEditContinuesTheTextAsANewDeviceOnlyEntryAtTheSameMoment() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        viewModel.events.test {
            editRegular(repository, viewModel, entry, "абвг")
            advanceTimeBy(300)
            runCurrent()
            repository.remoteDelete(entry.id)
            runCurrent()
            val edit = viewModel.edit.value!!
            val created = repository.entries.value.single()
            assertTrue(edit.id != entry.id)
            assertEquals(entry.id, edit.keyId)
            assertEquals(created.id, edit.id)
            assertEquals("абвг", edit.text)
            assertEquals("абвг", created.text)
            assertTrue(created.isNew)
            assertEquals(today, created.date)
            assertEquals(600, created.minuteOfDay)
            assertEquals(entry.placedAt, created.placedAt)
            assertFalse(repository.pushed.containsKey(created.id))
            expectNoEvents()
        }
    }

    @Test
    fun finishingTheContinuedEntryWithTextKeepsItRegularAndSyncedAndTheOldOneStaysDeleted() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        viewModel.events.test {
            editRegular(repository, viewModel, entry, "абвг")
            advanceTimeBy(300)
            runCurrent()
            repository.remoteDelete(entry.id)
            runCurrent()
            val newId = viewModel.edit.value!!.id
            viewModel.onFinish()
            runCurrent()
            val kept = repository.entries.value.single()
            assertEquals(newId, kept.id)
            assertFalse(kept.isNew)
            assertEquals("абвг", repository.pushed[newId])
            assertTrue(repository.removed.containsKey(entry.id))
            assertNull(viewModel.edit.value)
            expectNoEvents()
        }
    }

    @Test
    fun finishingTheContinuedEntryEmptyRemovesItWithoutSnackbarAndSync() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        viewModel.events.test {
            editRegular(repository, viewModel, entry, "абвг")
            advanceTimeBy(300)
            runCurrent()
            repository.remoteDelete(entry.id)
            runCurrent()
            viewModel.onTextChange("")
            viewModel.onFinish()
            runCurrent()
            assertTrue(repository.writes.any { it.startsWith("continue:x:") })
            assertTrue(repository.entries.value.isEmpty())
            assertEquals(setOf(entry.id), repository.pushed.keys)
            expectNoEvents()
        }
    }

    @Test
    fun deletingTheContinuedEntryShowsNoSnackbar() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        viewModel.events.test {
            editRegular(repository, viewModel, entry, "абвг")
            repository.remoteDelete(entry.id)
            runCurrent()
            viewModel.onDelete()
            runCurrent()
            assertTrue(repository.writes.any { it.startsWith("continue:x:") })
            assertTrue(repository.entries.value.isEmpty())
            assertNull(viewModel.edit.value)
            expectNoEvents()
        }
    }

    @Test
    fun theTimeChosenAfterTheContinuationMovesTheNewEntry() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        editRegular(repository, viewModel, entry, "абвг")
        repository.remoteDelete(entry.id)
        runCurrent()
        val newId = viewModel.edit.value!!.id
        viewModel.onTimeChosen(entry.id, 720)
        runCurrent()
        assertEquals(720, minuteOf(repository, newId))
        assertEquals(720, viewModel.edit.value?.minuteOfDay)
    }

    @Test
    fun theNewEntryTakesTheDeletedOnesPlaceInTheDayOrder() = runTest(dispatcher) {
        val first = journalEntry(today, 540, "первая", id = "x", placedAt = 1)
        val second = journalEntry(today, 540, "вторая", id = "y", placedAt = 2)
        val repository = FakeJournalRepository(listOf(first, second))
        val viewModel = viewModel(repository)
        backgroundScope.launch(dispatcher) { viewModel.state.collect { } }
        editRegular(repository, viewModel, first, "первая!")
        repository.remoteDelete(first.id)
        runCurrent()
        val content = viewModel.state.value as JournalState.Content
        val bodies = content.timeline.getValue(today).map { it.body }
        assertEquals(listOf("первая!", "вторая"), bodies)
        viewModel.onFinish()
        runCurrent()
        val after = viewModel.state.value as JournalState.Content
        assertEquals(listOf("первая!", "вторая"), after.byDate.getValue(today).map { it.body })
    }

    @Test
    fun aVersionOfTheEntryOnAnotherDayDuringEditMakesNoCopyAndKeepsTheFieldText() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        backgroundScope.launch(dispatcher) { viewModel.state.collect { } }
        editRegular(repository, viewModel, entry, "абвг")
        repository.remoteMove(entry.id, past, 660)
        runCurrent()
        assertEquals(1, repository.entries.value.size)
        assertEquals(entry.id, viewModel.edit.value!!.id)
        assertEquals("абвг", viewModel.edit.value!!.text)
        assertEquals(600, viewModel.edit.value!!.minuteOfDay)
        val content = viewModel.state.value as JournalState.Content
        assertEquals(listOf(entry.id), content.timeline.getValue(today).map { it.id })
        assertNull(content.timeline[past])
        viewModel.onFinish()
        runCurrent()
        val moved = repository.entries.value.single()
        assertEquals(past, moved.date)
        assertEquals("абвг", moved.text)
    }

    @Test
    fun aWipedJournalEndsTheEditWithoutACopy() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        viewModel.events.test {
            editRegular(repository, viewModel, entry, "абвг")
            repository.wipe()
            runCurrent()
            assertTrue(repository.entries.value.isEmpty())
            assertNull(viewModel.edit.value)
            expectNoEvents()
        }
    }

    @Test
    fun aNewEntryAbsentFromTheFirstEmissionIsNotADeletion() = runTest(dispatcher) {
        val other = journalEntry(today, 540, "a", id = "a")
        val repository = FakeJournalRepository(listOf(other))
        repository.withholdCreate = true
        val viewModel = viewModel(repository)
        viewModel.onCreate(today)
        repository.entries.value = repository.entries.value.map { it.copy(text = "b") }
        runCurrent()
        assertEquals(1, repository.entries.value.size)
        assertTrue(repository.writes.none { it.startsWith("continue") })
        val editing = viewModel.edit.value!!
        repository.releaseWithheld()
        runCurrent()
        assertEquals(2, repository.entries.value.size)
        assertEquals(editing.id, viewModel.edit.value!!.id)
        assertTrue(repository.writes.none { it.startsWith("continue") })
    }

    private fun kotlinx.coroutines.test.TestScope.continuedEdit(repository: FakeJournalRepository, viewModel: JournalViewModel, entry: app.tessera.domain.model.JournalEntry, typed: String = "абвг") {
        editRegular(repository, viewModel, entry, typed)
        advanceTimeBy(300)
        runCurrent()
    }

    @Test
    fun aLetterTypedAfterTheContinuationIsSavedIntoTheNewEntry() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        continuedEdit(repository, viewModel, entry)
        repository.remoteDelete(entry.id)
        runCurrent()
        val newId = viewModel.edit.value!!.id
        viewModel.onTextChange("абвгд")
        advanceTimeBy(300)
        runCurrent()
        assertEquals("абвгд", repository.entries.value.single { it.id == newId }.text)
        assertTrue("text:${newId.value}:абвгд" in repository.writes, repository.writes.toString())
    }

    @Test
    fun aTombstoneBeforeTheFeedCatchesUpDoesNotLoseTheTypedTextOnFinish() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        viewModel.events.test {
            editRegular(repository, viewModel, entry, "абвг")
            repository.tombstoneOnly(entry.id)
            viewModel.onFinish()
            runCurrent()
            val kept = repository.entries.value.single()
            assertEquals("абвг", kept.text)
            assertFalse(kept.isNew)
            assertEquals(600, kept.minuteOfDay)
            assertEquals(kept.text, repository.pushed[kept.id])
            expectNoEvents()
        }
    }

    @Test
    fun aTombstoneBeforeTheFeedCatchesUpAndDeleteLeavesNothingAndNoSnackbar() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        viewModel.events.test {
            editRegular(repository, viewModel, entry, "абвг")
            repository.tombstoneOnly(entry.id)
            viewModel.onDelete()
            runCurrent()
            assertTrue(repository.entries.value.single().id == entry.id)
            assertTrue(repository.pushed.isEmpty())
            expectNoEvents()
        }
    }

    @Test
    fun deleteDuringTheContinuationRemovesTheNewEntryWithoutSnackbar() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        viewModel.events.test {
            editRegular(repository, viewModel, entry, "абвг")
            val gate = CompletableDeferred<Unit>()
            repository.continueGate = gate
            repository.remoteDelete(entry.id)
            runCurrent()
            viewModel.onDelete()
            gate.complete(Unit)
            runCurrent()
            assertTrue(repository.entries.value.isEmpty())
            assertNull(viewModel.edit.value)
            expectNoEvents()
        }
    }

    @Test
    fun finishDuringTheContinuationKeepsTheNewEntryRegularAndSynced() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        editRegular(repository, viewModel, entry, "абвг")
        val gate = CompletableDeferred<Unit>()
        repository.continueGate = gate
        repository.remoteDelete(entry.id)
        runCurrent()
        viewModel.onFinish()
        gate.complete(Unit)
        runCurrent()
        val kept = repository.entries.value.single()
        assertFalse(kept.isNew)
        assertEquals("абвг", repository.pushed[kept.id])
    }

    @Test
    fun aTimeChosenDuringTheContinuationMovesTheNewEntry() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        editRegular(repository, viewModel, entry, "абвг")
        val gate = CompletableDeferred<Unit>()
        repository.continueGate = gate
        repository.remoteDelete(entry.id)
        runCurrent()
        viewModel.onTimeChosen(entry.id, 720)
        gate.complete(Unit)
        runCurrent()
        assertEquals(720, repository.entries.value.single().minuteOfDay)
    }

    @Test
    fun aStaleFeedRightAfterTheContinuationDoesNotCloseTheEdit() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val other = journalEntry(today, 540, "другая", id = "y")
        val repository = FakeJournalRepository(listOf(entry, other))
        val viewModel = viewModel(repository)
        editRegular(repository, viewModel, entry, "абвг")
        val gate = CompletableDeferred<Unit>()
        repository.continueGate = gate
        repository.remoteDelete(entry.id)
        runCurrent()
        repository.staleFeed.tryEmit(listOf(other.copy(text = "правка")))
        gate.complete(Unit)
        runCurrent()
        val newId = viewModel.edit.value?.id
        assertNotNull(newId)
        assertTrue(newId != entry.id)
        assertEquals(1, repository.writes.count { it.startsWith("continue:") })
    }

    @Test
    fun aLetterTypedWhileTheContinuationWritesIsNotLost() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        editRegular(repository, viewModel, entry, "абвг")
        val gate = CompletableDeferred<Unit>()
        repository.continueGate = gate
        repository.remoteDelete(entry.id)
        runCurrent()
        viewModel.onTextChange("абвгд")
        advanceTimeBy(300)
        gate.complete(Unit)
        advanceTimeBy(300)
        runCurrent()
        val newId = viewModel.edit.value!!.id
        assertEquals("абвгд", viewModel.edit.value!!.text)
        assertEquals("абвгд", repository.entries.value.single { it.id == newId }.text)
    }

    @Test
    fun theDeletedEntryComingBackDuringEditLeavesOneLineWithItsId() = runTest(dispatcher) {
        val entry = journalEntry(today, 600, "абв", id = "x")
        val repository = FakeJournalRepository(listOf(entry))
        val viewModel = viewModel(repository)
        backgroundScope.launch(dispatcher) { viewModel.state.collect { } }
        editRegular(repository, viewModel, entry, "абвг")
        repository.remoteDelete(entry.id)
        runCurrent()
        repository.entries.value = repository.entries.value + entry
        runCurrent()
        val lines = (viewModel.state.value as JournalState.Content).timeline.getValue(today)
        assertEquals(1, lines.count { it.id == entry.id })
        assertEquals(1, lines.size)
    }
}
