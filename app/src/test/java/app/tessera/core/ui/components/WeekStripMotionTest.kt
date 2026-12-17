package app.tessera.core.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.view.drawToBitmap
import app.tessera.core.ui.theme.TesseraTheme
import java.time.LocalDate
import kotlin.math.abs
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
class WeekStripMotionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 12, 17)
    private var selected by mutableStateOf(LocalDate.of(2026, 12, 14))
    private var entries by mutableStateOf(emptySet<LocalDate>())

    private fun host() {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    val state = rememberWeekStripState(today, selected)
                    WeekStrip(state, selected, { it in entries }, { "day $it" }, { selected = it })
                }
            }
        }
    }

    private fun pillLeft() =
        rule.onNodeWithTag(WeekStripTags.Pill).fetchSemanticsNode().boundsInRoot.left

    @Test fun selectionPillTravelsBetweenColumns() {
        host()
        rule.mainClock.autoAdvance = false
        val from = pillLeft()
        selected = LocalDate.of(2026, 12, 16)
        val frames = (1..12).map {
            rule.mainClock.advanceTimeByFrame()
            pillLeft()
        }
        val mid = frames.first { it > from + 1f }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val to = pillLeft()
        assertTrue("pill must move to the right: $from -> $to ($frames)", to > from + 100f)
        assertTrue("pill must be between positions: $from < $mid < $to ($frames)", mid > from + 1f && mid < to - 1f)
    }

    private fun dotPixel(date: LocalDate): Int {
        val bounds = rule.onNodeWithTag(WeekStripTags.dot(date), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val bitmap = rule.activity.window.decorView.drawToBitmap()
        return bitmap.getPixel(bounds.center.x.toInt(), bounds.center.y.toInt())
    }

    private fun channelDistance(a: Int, b: Int): Int =
        listOf(16, 8, 0).maxOf { shift -> abs(((a shr shift) and 0xFF) - ((b shr shift) and 0xFF)) }

    @Test fun dotFadesInInsteadOfJumping() {
        host()
        rule.waitForIdle()
        val day = LocalDate.of(2026, 12, 15)
        val hidden = dotPixel(day)
        rule.mainClock.autoAdvance = false
        entries = setOf(day)
        val pixels = (1..20).map {
            rule.mainClock.advanceTimeByFrame()
            dotPixel(day)
        }
        val mid = pixels[pixels.size / 2]
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val shown = dotPixel(day)
        assertTrue("dot must become visible: ${hidden.toString(16)} -> ${shown.toString(16)}", channelDistance(hidden, shown) > 40)
        assertTrue("mid frame must differ from hidden: ${pixels.map { it.toString(16) }}", channelDistance(hidden, mid) > 4)
        assertTrue("mid frame must differ from shown: ${mid.toString(16)}", channelDistance(shown, mid) > 4)
    }

    private fun pillPixel(): Int {
        val bounds = rule.onNodeWithTag(WeekStripTags.Pill).fetchSemanticsNode().boundsInRoot
        val bitmap = rule.activity.window.decorView.drawToBitmap()
        return bitmap.getPixel(bounds.center.x.toInt(), bounds.top.toInt() + 3)
    }

    private fun assertFades(from: Int, pixels: List<Int>, to: Int) {
        val mid = pixels[pixels.size / 2]
        assertTrue("pill must change: ${from.toString(16)} -> ${to.toString(16)}", channelDistance(from, to) > 40)
        assertTrue("mid frame must differ from start: ${pixels.map { it.toString(16) }}", channelDistance(from, mid) > 4)
        assertTrue("mid frame must differ from end: ${pixels.map { it.toString(16) }}", channelDistance(to, mid) > 4)
    }

    @Test fun pillFadesOutWhenSelectionLeavesTheWeekAndBackIn() {
        selected = LocalDate.of(2026, 12, 15)
        host()
        rule.waitForIdle()
        val shown = pillPixel()
        rule.mainClock.autoAdvance = false
        selected = LocalDate.of(2026, 12, 8)
        val fading = (1..20).map {
            rule.mainClock.advanceTimeByFrame()
            pillPixel()
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val hidden = pillPixel()
        assertFades(shown, fading, hidden)
        rule.mainClock.autoAdvance = false
        selected = LocalDate.of(2026, 12, 15)
        val appearing = (1..20).map {
            rule.mainClock.advanceTimeByFrame()
            pillPixel()
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertFades(hidden, appearing, pillPixel())
    }
}
