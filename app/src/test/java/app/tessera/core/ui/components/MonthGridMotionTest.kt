package app.tessera.core.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraTheme
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class MonthGridMotionTest {
    @get:Rule val rule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 14)
    private lateinit var state: MonthGridState
    private lateinit var scope: CoroutineScope

    private fun host(weekRowHeight: Dp) {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                scope = rememberCoroutineScope()
                state = rememberMonthGridState(today)
                MonthGrid(
                    state = state,
                    dayDescription = { "day $it" },
                    onDayClick = {},
                    previousMonthDescription = "prev",
                    nextMonthDescription = "next",
                    modifier = Modifier.testTag("grid"),
                    weekRowHeight = weekRowHeight,
                ) { Box { Text("${it.dayOfMonth}") } }
            }
        }
    }

    private fun gridHeight() = rule.onNodeWithTag("grid").fetchSemanticsNode().size.height

    @Test fun monthHeightGrowsBetweenFiveAndSixWeeks() {
        host(44.dp)
        rule.waitForIdle()
        val five = gridHeight()
        rule.mainClock.autoAdvance = false
        scope.launch { state.scrollToMonth(YearMonth.of(2026, 8)) }
        val frames = (1..30).map {
            rule.mainClock.advanceTimeByFrame()
            gridHeight()
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val six = gridHeight()
        assertTrue("six weeks must be taller: $five -> $six", six > five)
        assertTrue("an in-between height must appear: $five < $frames < $six", frames.any { it > five && it < six })
    }

    @Test fun titleCrossfadesWhenPagingBack() {
        host(Dp.Unspecified)
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("prev").performClick()
        val counts = (1..20).map {
            rule.mainClock.advanceTimeByFrame()
            rule.onAllNodesWithText("December 2026").fetchSemanticsNodes().size +
                rule.onAllNodesWithText("November 2026").fetchSemanticsNodes().size
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue("both titles must be present on an in-between frame: $counts", counts.any { it == 2 })
        assertEquals(0, rule.onAllNodesWithText("December 2026").fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodesWithText("November 2026").fetchSemanticsNodes().size)
    }
}
