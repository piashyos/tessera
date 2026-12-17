package app.tessera.core.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraTheme
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class CalendarComponentsTest {
    @get:Rule val rule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 14)
    private val describe: (LocalDate) -> String = { "day $it" }

    private fun dayNodes() = SemanticsMatcher("day cell") {
        it.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()?.startsWith("day ") == true
    }

    @Test fun futureStripDayHasNoClickAndIsDisabled() {
        val clicks = mutableListOf<LocalDate>()
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                val state = rememberWeekStripState(today)
                WeekStrip(state, today, { false }, describe, { clicks += it })
            }
        }
        rule.onNodeWithContentDescription("day 2026-12-15").assertIsNotEnabled().performClick()
        rule.onNodeWithContentDescription("day 2026-12-14").assertIsEnabled().performClick()
        assertEquals(listOf(today), clicks)
    }

    @Test fun stripMarksOnlySelectedDay() {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                val state = rememberWeekStripState(today, LocalDate.of(2026, 12, 14))
                WeekStrip(state, LocalDate.of(2026, 12, 14), { false }, describe, {})
            }
        }
        rule.onNodeWithContentDescription("day 2026-12-14").assertIsSelected()
        rule.onNodeWithContentDescription("day 2026-12-15").assertIsNotSelected()
    }

    @Test fun stripHasSevenDayButtonsOfTheCurrentWeek() {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                val state = rememberWeekStripState(today)
                WeekStrip(state, today, { false }, describe, {})
            }
        }
        rule.onAllNodes(dayNodes()).assertCountEquals(7)
        rule.onNodeWithContentDescription("day 2026-12-14").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button),
        )
    }

    @Test fun stripStartsOnCurrentWeekAndReachesHundredYearsBack() {
        lateinit var state: WeekStripState
        var changedTo: LocalDate? = null
        lateinit var scope: kotlinx.coroutines.CoroutineScope
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                scope = rememberCoroutineScope()
                state = rememberWeekStripState(today)
                WeekStrip(state, today, { false }, describe, {}, onWeekChanged = { changedTo = it })
            }
        }
        assertEquals(LocalDate.of(2026, 12, 14), state.visibleWeekStart)
        assertEquals(state.pageCount - 1, state.pagerState.currentPage)
        scope.launch { state.scrollToWeekOf(LocalDate.of(1926, 12, 14)) }
        rule.waitForIdle()
        assertEquals(0, state.pagerState.currentPage)
        assertEquals(weekStartOf(LocalDate.of(1926, 12, 14)), state.visibleWeekStart)
        assertNull(changedTo)
        scope.launch { state.scrollToWeekOf(LocalDate.of(2027, 6, 1)) }
        rule.waitForIdle()
        assertEquals(state.pageCount - 1, state.pagerState.currentPage)
    }

    @Test fun monthCellsFollowTheMonthAndSkipNeighbourDays() {
        val clicks = mutableListOf<LocalDate>()
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                val state = rememberMonthGridState(today)
                Box(Modifier.height(600.dp)) {
                    MonthGrid(state, describe, { clicks += it }, "prev", "next", selectedDate = today) { Text("${it.dayOfMonth}") }
                }
            }
        }
        rule.onAllNodes(dayNodes()).assertCountEquals(31)
        rule.onNodeWithContentDescription("day 2026-12-14").assertIsSelected()
        rule.onNodeWithContentDescription("day 2026-12-20").assertIsNotEnabled().performClick()
        rule.onNodeWithContentDescription("day 2026-12-03").assertIsEnabled().performClick()
        assertEquals(listOf(LocalDate.of(2026, 12, 3)), clicks)
    }

    @Test fun monthArrowsPageOnlyIntoThePast() {
        lateinit var state: MonthGridState
        val changed = mutableListOf<YearMonth>()
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                state = rememberMonthGridState(today)
                Box(Modifier.height(600.dp)) {
                    MonthGrid(state, describe, {}, "prev", "next", onMonthChanged = { changed += it }) { Text("${it.dayOfMonth}") }
                }
            }
        }
        assertEquals(YearMonth.of(2026, 12), state.visibleMonth)
        rule.onNodeWithContentDescription("next").assertIsNotEnabled()
        rule.onNodeWithContentDescription("prev").assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(YearMonth.of(2026, 11), state.visibleMonth)
        assertEquals(listOf(YearMonth.of(2026, 11)), changed)
        rule.onNodeWithContentDescription("next").assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(YearMonth.of(2026, 12), state.visibleMonth)
        rule.onNodeWithContentDescription("next").assertIsNotEnabled()
    }

    @Test fun monthReachesDecember1926AndClampsTheFuture() {
        lateinit var state: MonthGridState
        lateinit var scope: kotlinx.coroutines.CoroutineScope
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                scope = rememberCoroutineScope()
                state = rememberMonthGridState(today)
                Box(Modifier.height(600.dp)) {
                    MonthGrid(state, describe, {}, "prev", "next") { Text("${it.dayOfMonth}") }
                }
            }
        }
        scope.launch { state.scrollToMonth(YearMonth.of(1926, 12)) }
        rule.waitForIdle()
        assertEquals(YearMonth.of(1926, 12), state.visibleMonth)
        rule.onNodeWithContentDescription("prev").assertIsNotEnabled()
        scope.launch { state.scrollToMonth(YearMonth.of(2030, 1)) }
        rule.waitForIdle()
        assertEquals(YearMonth.of(2026, 12), state.visibleMonth)
        assertTrue(!state.canGoForward)
    }

    @Test fun handleIsAButtonWithTheGivenDescription() {
        var taps = 0
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    StripHandle(description = "Show month", onClick = { taps++ })
                }
            }
        }
        rule.onNodeWithContentDescription("Show month")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        assertEquals(1, taps)
    }

    @Test fun programmaticMonthScrollIsSilentAndTheNextArrowReportsOnce() {
        lateinit var state: MonthGridState
        lateinit var scope: kotlinx.coroutines.CoroutineScope
        val changed = mutableListOf<YearMonth>()
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                scope = rememberCoroutineScope()
                state = rememberMonthGridState(today)
                Box(Modifier.height(600.dp)) {
                    MonthGrid(state, describe, {}, "prev", "next", onMonthChanged = { changed += it }) { Text("${it.dayOfMonth}") }
                }
            }
        }
        scope.launch { state.scrollToMonth(YearMonth.of(2026, 8)) }
        rule.waitForIdle()
        assertEquals(YearMonth.of(2026, 8), state.visibleMonth)
        assertEquals(emptyList<YearMonth>(), changed)
        rule.onNodeWithContentDescription("prev").performClick()
        rule.waitForIdle()
        assertEquals(listOf(YearMonth.of(2026, 7)), changed)
    }

    @Test fun swipeAfterProgrammaticWeekScrollReportsExactlyOnce() {
        lateinit var state: WeekStripState
        lateinit var scope: kotlinx.coroutines.CoroutineScope
        val changed = mutableListOf<LocalDate>()
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                scope = rememberCoroutineScope()
                state = rememberWeekStripState(today)
                WeekStrip(state, today, { false }, describe, {}, onWeekChanged = { changed += it })
            }
        }
        scope.launch { state.scrollToWeekOf(LocalDate.of(2026, 11, 2)) }
        rule.waitForIdle()
        assertEquals(emptyList<LocalDate>(), changed)
        rule.onRoot().performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertEquals(listOf(LocalDate.of(2026, 10, 26)), changed)
    }

    @Test fun programmaticScrollToTheCurrentPageDoesNotSwallowTheNextUserChange() {
        lateinit var state: MonthGridState
        lateinit var scope: kotlinx.coroutines.CoroutineScope
        val changed = mutableListOf<YearMonth>()
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                scope = rememberCoroutineScope()
                state = rememberMonthGridState(today)
                Box(Modifier.height(600.dp)) {
                    MonthGrid(state, describe, {}, "prev", "next", onMonthChanged = { changed += it }) { Text("${it.dayOfMonth}") }
                }
            }
        }
        scope.launch { state.scrollToMonth(YearMonth.of(2026, 12)) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("prev").performClick()
        rule.waitForIdle()
        assertEquals(listOf(YearMonth.of(2026, 11)), changed)
    }

    @Test fun stripKeepsItsWeekWhenRestoredOnALaterDay() {
        val tester = StateRestorationTester(rule)
        var now = LocalDate.of(2026, 12, 19)
        lateinit var state: WeekStripState
        tester.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                state = rememberWeekStripState(now, LocalDate.of(2026, 12, 14))
                WeekStrip(state, LocalDate.of(2026, 12, 14), { false }, describe, {})
            }
        }
        assertEquals(LocalDate.of(2026, 12, 14), state.visibleWeekStart)
        now = LocalDate.of(2026, 12, 20)
        tester.emulateSavedInstanceStateRestore()
        assertEquals(LocalDate.of(2026, 12, 14), state.visibleWeekStart)
    }

    @Test fun stripKeepsItsWeekWhenRestoredOnTheNextWeek() {
        val tester = StateRestorationTester(rule)
        var now = LocalDate.of(2026, 12, 19)
        lateinit var state: WeekStripState
        tester.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                state = rememberWeekStripState(now, LocalDate.of(2026, 12, 14))
                WeekStrip(state, LocalDate.of(2026, 12, 14), { false }, describe, {})
            }
        }
        assertEquals(LocalDate.of(2026, 12, 14), state.visibleWeekStart)
        now = LocalDate.of(2026, 12, 21)
        tester.emulateSavedInstanceStateRestore()
        assertEquals(LocalDate.of(2026, 12, 14), state.visibleWeekStart)
    }

    @Test fun monthKeepsItsMonthWhenRestoredOnALaterDay() {
        val tester = StateRestorationTester(rule)
        var now = LocalDate.of(2026, 12, 31)
        lateinit var state: MonthGridState
        tester.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                state = rememberMonthGridState(now)
                Box(Modifier.height(600.dp)) {
                    MonthGrid(state, describe, {}, "prev", "next") { Text("${it.dayOfMonth}") }
                }
            }
        }
        assertEquals(YearMonth.of(2026, 12), state.visibleMonth)
        now = LocalDate.of(2027, 1, 1)
        tester.emulateSavedInstanceStateRestore()
        assertEquals(YearMonth.of(2026, 12), state.visibleMonth)
    }
}
