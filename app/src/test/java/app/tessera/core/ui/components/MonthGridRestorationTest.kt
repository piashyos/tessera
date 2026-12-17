package app.tessera.core.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Constraints
import app.tessera.core.ui.theme.TesseraTheme
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class MonthGridRestorationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 12, 14)
    private val november = YearMonth.of(2026, 11)

    @Test fun theGridKeepsItsMonthWhenTheFirstMeasureHasNoWidth() {
        rule.mainClock.autoAdvance = false
        lateinit var grid: MonthGridState
        val reported = mutableListOf<YearMonth>()
        var width by mutableStateOf(0)
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    grid = rememberMonthGridState(today, november)
                    Box(
                        Modifier.layout { measurable, constraints ->
                            val placeable = measurable.measure(Constraints.fixed(width, constraints.maxHeight))
                            layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
                        },
                    ) {
                        MonthGrid(grid, { "day $it" }, {}, "previous", "next", onMonthChanged = { reported += it }) { Text("${it.dayOfMonth}") }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.runOnUiThread { width = 1000 }
        rule.mainClock.advanceTimeBy(1_000)

        assertEquals(november, grid.visibleMonth)
        assertTrue("no user paging must be reported: $reported", reported.isEmpty())
    }

    @Test fun theGridStaysOnItsMonthAfterRecreation() {
        rule.mainClock.autoAdvance = false
        val tester = StateRestorationTester(rule)
        lateinit var grid: MonthGridState
        val reported = mutableListOf<YearMonth>()
        tester.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    grid = rememberMonthGridState(today, november)
                    MonthGrid(grid, { "day $it" }, {}, "previous", "next", onMonthChanged = { reported += it }) { Text("${it.dayOfMonth}") }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
        val before = System.identityHashCode(grid)

        rule.mainClock.autoAdvance = true
        tester.emulateSavedInstanceStateRestore()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(1_000)

        assertTrue("the grid must have been recreated", before != System.identityHashCode(grid))
        assertEquals(november, grid.visibleMonth)
        assertEquals(november, grid.settledMonth)
        assertTrue("no user paging must be reported: $reported", reported.isEmpty())
    }
}
