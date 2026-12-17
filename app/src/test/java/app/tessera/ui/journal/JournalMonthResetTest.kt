package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.util.Clock
import app.tessera.test.fakes.FakeUserPreferences
import java.time.ZoneOffset
import java.util.TimeZone
import org.junit.After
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
class JournalMonthResetTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val previousZone = TimeZone.getDefault()
    private val clock = object : Clock {
        var now = JournalToday.atTime(14, 7).toInstant(ZoneOffset.UTC).toEpochMilli()
        override fun nowMs() = now
    }
    private val repository = FakeJournalRepository()

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(previousZone)
    }

    private fun frame(count: Int = 1) = repeat(count) {
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeByFrame()
        rule.onAllNodes(isRoot()).fetchSemanticsNodes()
    }

    private fun settle() {
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(3_000)
        rule.onAllNodes(isRoot()).fetchSemanticsNodes()
    }

    @Test
    fun aMonthExpandedInOneDayDoesNotComeBackInTheNextDayAfterANewStateAndTheClose() {
        repository.entries.value = listOf(
            journalEntry(JournalToday, 9 * 60, "Today", id = "t0"),
            journalEntry(dec(13), 9 * 60, "Before", id = "b0"),
        )
        val viewModel = JournalViewModel(repository, FakeUserPreferences(), clock)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    JournalRoute(onBack = {}, viewModel = viewModel, layer = rememberJournalDayLayerState())
                }
            }
        }
        frame(3)
        rule.onNodeWithTag(JournalScreenTags.card(JournalToday)).performClick()
        frame(2)
        settle()
        rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        settle()
        rule.onAllNodesWithTag(JournalDayTags.Month, useUnmergedTree = true).assertCountEquals(1)
        repository.entries.value = repository.entries.value + journalEntry(dec(11), 9 * 60, "New", id = "n0")
        frame(3)
        rule.onAllNodesWithContentDescription("Back").onLast().performClick()
        settle()
        rule.onNodeWithTag(JournalScreenTags.card(dec(13))).performClick()
        frame(2)
        settle()
        rule.onAllNodesWithTag(JournalDayTags.Month, useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithContentDescription("Show month").onFirst().assertExists()
    }
}
