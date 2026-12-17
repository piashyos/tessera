package app.tessera.ui.journal

import app.cash.turbine.test
import app.tessera.core.preferences.JournalViewMode
import app.tessera.core.util.Clock
import app.tessera.test.fakes.FakeUserPreferences
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class JournalViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val previousZone = TimeZone.getDefault()
    private val clock = object : Clock {
        var now = LocalDate.of(2026, 12, 14).atTime(23, 59).toInstant(ZoneOffset.UTC).toEpochMilli()
        override fun nowMs() = now
    }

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

    private fun viewModel(
        repository: FakeJournalRepository = FakeJournalRepository(),
        preferences: FakeUserPreferences = FakeUserPreferences(),
    ) = JournalViewModel(repository, preferences, clock)

    @Test
    fun loadsRecordsAndSavedViewTogether() = runTest(dispatcher) {
        val preferences = FakeUserPreferences().apply { setJournalViewMode(JournalViewMode.Calendar) }
        val repository = FakeJournalRepository(listOf(journalEntry(LocalDate.of(2026, 12, 12), 600)))
        viewModel(repository, preferences).state.test {
            val state = expectMostRecentItem()
            assertTrue(state is JournalState.Content)
            assertEquals(JournalViewMode.Calendar, state.viewMode)
            assertEquals(listOf(14, 12), (state as JournalState.Content).feed.map { it.date.dayOfMonth })
        }
    }

    @Test
    fun theMinuteOfTheDayFollowsTheClockEveryMinute() = runTest(dispatcher) {
        clock.now = LocalDate.of(2026, 12, 14).atTime(14, 7).toInstant(ZoneOffset.UTC).toEpochMilli()
        viewModel().state.test {
            assertEquals(14 * 60 + 7, (expectMostRecentItem() as JournalState.Content).nowMinute)
            clock.now += 60_000
            advanceTimeBy(60_001)
            runCurrent()
            assertEquals(14 * 60 + 8, (expectMostRecentItem() as JournalState.Content).nowMinute)
        }
    }

    @Test
    fun theMinuteOfTheDayChangesOnTheMinuteBoundary() = runTest(dispatcher) {
        clock.now = LocalDate.of(2026, 12, 14).atTime(14, 7, 59).toInstant(ZoneOffset.UTC).toEpochMilli()
        viewModel().state.test {
            assertEquals(14 * 60 + 7, (expectMostRecentItem() as JournalState.Content).nowMinute)
            clock.now += 1_000
            advanceTimeBy(1_001)
            runCurrent()
            assertEquals(14 * 60 + 8, (expectMostRecentItem() as JournalState.Content).nowMinute)
        }
    }

    @Test
    fun backdropFollowsTheSkinBackgroundPreferences()= runTest(dispatcher) {
        val preferences = FakeUserPreferences()
        val model = viewModel(preferences = preferences)
        assertEquals(preferences.cachedGrainEnabled, model.backdrop.value.grainEnabled)
        assertEquals(preferences.cachedGradientEnabled, model.backdrop.value.gradientEnabled)
        model.backdrop.test {
            val backdrop = expectMostRecentItem()
            assertEquals(0.5f, backdrop.grainIntensity)
            assertEquals(1, backdrop.grainSize)
            assertEquals(preferences.cachedThemeMode, backdrop.themeMode)
            assertEquals(preferences.cachedAmoled, backdrop.amoled)
            assertEquals(preferences.cachedBackgroundMotionEnabled, backdrop.motionEnabled)
        }
    }

    @Test
    fun dayMonthExpansionIsKeptByTheViewModelAndStartsCollapsed() {
        val model = viewModel()
        assertEquals(false, model.dayMonthExpanded)
        model.onDayMonthExpandedChange(true)
        assertEquals(true, model.dayMonthExpanded)
        model.onDayMonthExpandedChange(false)
        assertEquals(false, model.dayMonthExpanded)
    }

    @Test
    fun loadingStateCarriesSavedViewMode() = runTest(dispatcher) {
        val state = viewModel().state.value
        assertTrue(state is JournalState.Loading)
        assertEquals(JournalViewMode.Feed, state.viewMode)
    }

    @Test
    fun aWarmedFeedCacheMakesTheViewKnownOnLoading() = runTest(dispatcher) {
        val state = viewModel(preferences = FakeUserPreferences().apply { journalViewModeWarmed = true }).state.value
        assertTrue(state is JournalState.Loading)
        assertEquals(JournalViewMode.Feed, state.viewMode)
        assertTrue(state.viewModeKnown)
    }

    @Test
    fun aColdCacheLeavesTheViewUnknownOnLoading() = runTest(dispatcher) {
        val state = viewModel(preferences = FakeUserPreferences().apply { journalViewModeWarmed = false }).state.value
        assertTrue(state is JournalState.Loading)
        assertEquals(JournalViewMode.Feed, state.viewMode)
        assertFalse(state.viewModeKnown)
    }

    @Test
    fun aWarmedCalendarCacheMakesTheViewKnownOnLoading() = runTest(dispatcher) {
        val state = viewModel(preferences = FakeUserPreferences().apply { setJournalViewMode(JournalViewMode.Calendar) }).state.value
        assertTrue(state is JournalState.Loading)
        assertEquals(JournalViewMode.Calendar, state.viewMode)
        assertTrue(state.viewModeKnown)
    }

    @Test
    fun toggleSavesTheOtherView() = runTest(dispatcher) {
        val preferences = FakeUserPreferences()
        val model = viewModel(preferences = preferences)
        model.state.test {
            expectMostRecentItem()
            model.onToggleViewMode()
            assertEquals(JournalViewMode.Calendar, expectMostRecentItem().viewMode)
            model.onToggleViewMode()
            assertEquals(JournalViewMode.Feed, expectMostRecentItem().viewMode)
        }
    }

    @Test
    fun midnightMakesNewTodayFirst() = runTest(dispatcher) {
        val repository = FakeJournalRepository(listOf(journalEntry(LocalDate.of(2026, 12, 14), 600)))
        viewModel(repository).state.test {
            val before = expectMostRecentItem() as JournalState.Content
            assertEquals(listOf(14), before.feed.map { it.date.dayOfMonth })
            clock.now += 2 * 60_000
            dispatcher.scheduler.advanceTimeBy(60_001)
            dispatcher.scheduler.runCurrent()
            val after = expectMostRecentItem() as JournalState.Content
            assertEquals(listOf(15, 14), after.feed.map { it.date.dayOfMonth })
        }
    }
}
