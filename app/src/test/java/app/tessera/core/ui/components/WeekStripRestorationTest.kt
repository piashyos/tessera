package app.tessera.core.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import app.tessera.core.ui.theme.TesseraTheme
import java.time.LocalDate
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
class WeekStripRestorationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 12, 14)
    private val selected = LocalDate.of(2026, 12, 11)
    private val weekOfSelected = LocalDate.of(2026, 12, 7)

    @Test fun theStripKeepsItsWeekWhenTheFirstMeasureHasNoWidth() {
        rule.mainClock.autoAdvance = false
        lateinit var strip: WeekStripState
        val reported = mutableListOf<LocalDate>()
        var width by mutableStateOf(0)
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    strip = rememberWeekStripState(today, selected)
                    Box(
                        Modifier.layout { measurable, constraints ->
                            val placeable = measurable.measure(Constraints.fixed(width, constraints.maxHeight))
                            layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
                        },
                    ) {
                        WeekStrip(strip, selected, { false }, { "day $it" }, {}, onWeekChanged = { reported += it })
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.runOnUiThread { width = 1000 }
        rule.mainClock.advanceTimeBy(1_000)

        assertEquals(weekOfSelected, strip.visibleWeekStart)
        rule.onNodeWithContentDescription("day $selected").assertIsSelected()
        assertTrue("no user paging must be reported: $reported", reported.isEmpty())
    }

    @Test fun theStripStaysOnTheWeekOfTheSelectedDayAfterRecreation() {
        rule.mainClock.autoAdvance = false
        val tester = StateRestorationTester(rule)
        lateinit var strip: WeekStripState
        val reported = mutableListOf<LocalDate>()
        tester.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    strip = rememberWeekStripState(today, selected)
                    WeekStrip(strip, selected, { false }, { "day $it" }, {}, onWeekChanged = { reported += it })
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(weekOfSelected, strip.visibleWeekStart)
        val before = System.identityHashCode(strip)

        rule.mainClock.autoAdvance = true
        tester.emulateSavedInstanceStateRestore()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(1_000)

        assertTrue("the strip must have been recreated", before != System.identityHashCode(strip))
        assertEquals(weekOfSelected, strip.visibleWeekStart)
        assertEquals(weekOfSelected, strip.settledWeekStart)
        rule.onNodeWithContentDescription("day $selected").assertIsSelected()
        assertTrue("no user paging must be reported: $reported", reported.isEmpty())
    }
}
