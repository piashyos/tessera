package app.tessera.ui.journal

import android.view.HapticFeedbackConstants
import android.view.View
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.Haptics
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.util.Clock
import app.tessera.domain.model.JournalEntryId
import app.tessera.test.fakes.FakeUserPreferences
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

object RecordedHaptics {
    val types = mutableListOf<Int>()

    fun taps() = types.count { it == HapticFeedbackConstants.KEYBOARD_TAP }
}

private class RecordingView(context: Context) : View(context) {
    override fun performHapticFeedback(feedbackConstant: Int, flags: Int): Boolean {
        RecordedHaptics.types += feedbackConstant
        return true
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h812dp-port-xxhdpi")
class JournalBackArrowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val previousZone = TimeZone.getDefault()
    private val clock = object : Clock {
        override fun nowMs() = JournalToday.atTime(14, 7).toInstant(ZoneOffset.UTC).toEpochMilli()
    }
    private val repository = FakeJournalRepository()
    private lateinit var layer: JournalDayLayerState
    private var backs = 0
    private var primary = Color.Unspecified

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC))
        RecordedHaptics.types.clear()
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

    private fun show(classic: Boolean, openDay: Boolean) {
        List(6) { index -> journalEntry(JournalToday, 8 * 60 + index * 70, "Entry $index", id = "seed-$index") }
            .forEach { repository.entries.value = repository.entries.value + it }
        val viewModel = JournalViewModel(repository, FakeUserPreferences(), clock)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                primary = MaterialTheme.colorScheme.primary
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    layer = rememberJournalDayLayerState()
                    CompositionLocalProvider(LocalJournalBackHaptics provides Haptics(RecordingView(rule.activity))) {
                        JournalRoute(onBack = { backs++ }, viewModel = viewModel, layer = layer)
                    }
                }
            }
        }
        frame(3)
        if (openDay) {
            rule.onNodeWithTag(JournalScreenTags.card(JournalToday)).performClick()
            frame(2)
            settle()
        }
    }

    private fun icons() = rule.onAllNodesWithTag(JournalBackTags.Icon, useUnmergedTree = true)

    private fun button(openDay: Boolean): SemanticsNodeInteraction {
        val nodes = rule.onAllNodesWithContentDescription("Back")
        return if (openDay) nodes.onLast() else nodes.onFirst()
    }

    private fun tap(node: SemanticsNodeInteraction, finger: Int = 0) {
        node.performTouchInput {
            down(finger, center)
            up(finger)
        }
        frame(3)
        settle()
    }

    private fun sizeCheck(classic: Boolean, openDay: Boolean) {
        show(classic, openDay)
        val side = if (classic) 24.dp else 20.dp
        val icon = icons().let { if (openDay) it.onLast() else it.onFirst() }
        icon.assertWidthIsEqualTo(side)
        icon.assertHeightIsEqualTo(side)
    }

    @Test fun theJournalHeaderArrowIsTwentyDpInTessera() = sizeCheck(classic = false, openDay = false)

    @Test fun theJournalHeaderArrowIsTwentyFourDpInClassic() = sizeCheck(classic = true, openDay = false)

    @Test fun theDayHeaderArrowIsTwentyDpInTessera() = sizeCheck(classic = false, openDay = true)

    @Test fun theDayHeaderArrowIsTwentyFourDpInClassic() = sizeCheck(classic = true, openDay = true)

    private fun journalTap(classic: Boolean) {
        show(classic, openDay = false)
        val before = RecordedHaptics.taps()
        tap(button(false))
        assertEquals(before + 1, RecordedHaptics.taps())
        assertEquals(1, backs)
    }

    @Test fun aTapOnTheJournalArrowGivesOneTickAndClosesInTessera() = journalTap(classic = false)

    @Test fun aTapOnTheJournalArrowGivesOneTickAndClosesInClassic() = journalTap(classic = true)

    private fun dayTap(classic: Boolean) {
        show(classic, openDay = true)
        val before = RecordedHaptics.taps()
        tap(button(true))
        assertEquals(before + 1, RecordedHaptics.taps())
        assertNull(layer.openDay)
    }

    @Test fun aTapOnTheDayArrowGivesOneTickAndClosesInTessera() = dayTap(classic = false)

    @Test fun aTapOnTheDayArrowGivesOneTickAndClosesInClassic() = dayTap(classic = true)

    private fun inTheWindow(classic: Boolean) {
        show(classic, openDay = true)
        val first = rule.onNodeWithTag(JournalTimelineTags.card(JournalEntryId("seed-1")), useUnmergedTree = true)
        first.performTouchInput { down(0, center) }
        rule.mainClock.advanceTimeBy(700)
        frame(80)
        val before = RecordedHaptics.taps()
        tap(button(true), finger = 1)
        button(true).performSemanticsAction(SemanticsActions.OnClick)
        frame(3)
        assertEquals(before, RecordedHaptics.taps())
        assertNotNull(layer.openDay)
        rule.onNodeWithTag(JournalTimelineTags.Root, useUnmergedTree = true).performTouchInput { up(0) }
        settle()
    }

    @Test fun aTapOnTheDayArrowInTheMoveWindowGivesNoTickInTessera() = inTheWindow(classic = false)

    @Test fun aTapOnTheDayArrowInTheMoveWindowGivesNoTickInClassic() = inTheWindow(classic = true)
}
