package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.MotionDurationScale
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
abstract class JournalMoveScaleBase(private val scale: Float) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>(
        effectContext = object : MotionDurationScale {
            override val scaleFactor: Float get() = scale
        },
    )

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

    private fun hourLabels() =
        (0 until 24).count { optionalBounds(JournalTimelineTags.hour(it)) != null }

    @Test
    fun theEmptyNewEntryIsGoneBeforeTheRulerOpensAtAnyAnimationScale() {
        show(j04)
        val tail = bounds(JournalTimelineTags.entry(JournalEntryId("seed-2")))
        val root = bounds(JournalTimelineTags.Root)
        rule.onNodeWithTag(JournalTimelineTags.Root).performTouchInput {
            click(Offset(width / 2f, tail.bottom - root.top + 24f * this.density))
        }
        frame(2)
        settle()
        val created = repository.entries.value.single { it.id.value.startsWith("new-") }.id
        assertNotNull(viewModel.edit.value)
        rule.onNodeWithTag(JournalTimelineTags.card(JournalEntryId("seed-2")), useUnmergedTree = true).performTouchInput { down(center) }
        var sawLabels = false
        var count = 0
        while (count++ < 400) {
            frame()
            if (hourLabels() > 0) {
                sawLabels = true
                assertNull("scale $scale: the empty card is still there with the ruler open, frame $count", optionalBounds(JournalTimelineTags.card(created)))
            }
        }
        assertTrue(sawLabels)
        assertNull(viewModel.edit.value)
    }
}

class JournalMoveScaleOneTest : JournalMoveScaleBase(1f)

class JournalMoveScaleTwoTest : JournalMoveScaleBase(2f)

class JournalMoveScaleFiveTest : JournalMoveScaleBase(5f)

class JournalMoveScaleZeroTest : JournalMoveScaleBase(0f)
