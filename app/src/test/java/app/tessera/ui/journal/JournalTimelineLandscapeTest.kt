package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.tessera.domain.model.JournalEntryId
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
@Config(sdk = [34], qualifiers = "w812dp-h375dp-land-xxhdpi")
class JournalTimelineLandscapeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { TimelineHost(rule) }

    private val lines = listOf(
        jline(0, minutes(13, 20), "Созвон с командой: план на неделю и разбор задач"),
        jline(1, minutes(14, 5), "Пишу спеку журнала"),
        jline(2, minutes(15, 30), "Кофе"),
    )

    private val viewport = 319.dp

    private fun start(fontScale: Float = 1f) {
        rule.mainClock.autoAdvance = false
        host.show(lines, height = viewport, nowMinute = minutes(14, 7), fontScale = fontScale)
        host.frame(3)
    }

    @Test
    fun theStackIsTheSameJustShorter() {
        start()
        assertEquals(0f, host.state.offsetPx, 0f)
        assertEquals(319f * 3f, host.state.lastGeometry!!.viewport, 0.5f)
        val first = host.top(JournalEntryId("e0"))
        val second = host.top(JournalEntryId("e1"))
        assertTrue(second > first)
        assertTrue(host.topOf(JournalTimelineTags.NowRow) < host.top(JournalEntryId("e2")))
    }

    @Test
    fun theRulerKeepsItsHourHeightAndItsReserveInALandscapeFrame() {
        start()
        host.launch { jumpTo(1f) }
        host.frame(3)
        val geometry = host.state.lastGeometry!!
        val hour = geometry.stepTops[15 * 12 + 12] - geometry.stepTops[15 * 12]
        assertTrue("hour $hour px", hour >= 812f * 3f / 6f - 1f && hour <= 812f * 3f / 4f)
        assertTrue(geometry.stepTops[0] >= geometry.viewport)
        assertTrue(geometry.rulerHeight - geometry.stepTops[JournalRulerSteps] >= geometry.viewport)
        rule.onNodeWithTag(JournalTimelineTags.hour(15), useUnmergedTree = true).assertExists()
    }

    @Test
    fun largeFontKeepsTheTimeOnOneLineInTheShortFrame() {
        start(fontScale = 1.3f)
        val node = rule.onNodeWithTag(JournalTimelineTags.time(JournalEntryId("e0")), useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        assertEquals(1, results.single().lineCount)
    }
}
