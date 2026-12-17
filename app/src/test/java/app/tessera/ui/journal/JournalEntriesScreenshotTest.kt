package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.util.Clock
import app.tessera.domain.model.JournalEntryId
import app.tessera.test.fakes.FakeUserPreferences
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.time.LocalDate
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
@Config(sdk = [34], qualifiers = "ru-w375dp-h812dp-port-xxhdpi")
class JournalEntriesScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val previousZone = TimeZone.getDefault()
    private var clockDay: LocalDate = JournalToday
    private val clock = object : Clock {
        override fun nowMs() = clockDay.atTime(14, 7).toInstant(ZoneOffset.UTC).toEpochMilli()
    }

    private val emptyToday = LocalDate.of(2026, 12, 20)
    private val emptyPast = LocalDate.of(2026, 12, 16)

    @Before fun setUp() = TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC))

    @After fun tearDown() = TimeZone.setDefault(previousZone)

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

    private fun open(day: LocalDate, dark: Boolean, classic: Boolean, edit: Boolean = false, pick: LocalDate? = null) {
        clockDay = day
        val repository = FakeJournalRepository()
        repository.entries.value = listOf(
            journalEntry(JournalToday, 13 * 60 + 20, "Созвон с командой: план на неделю и разбор задач", id = "a"),
            journalEntry(JournalToday, 14 * 60 + 5, "Пишу спеку журнала", id = "b"),
            journalEntry(JournalToday, 15 * 60 + 30, "Кофе", id = "c"),
        )
        val viewModel = JournalViewModel(repository, FakeUserPreferences(), clock)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    JournalRoute(onBack = {}, viewModel = viewModel, layer = rememberJournalDayLayerState())
                }
            }
        }
        frame(3)
        rule.onNodeWithTag(JournalScreenTags.card(day)).performClick()
        frame(2)
        settle()
        if (pick != null) {
            val label = formatJournalDate(pick, day, java.util.Locale("ru"))
            rule.onNode(hasContentDescription(label, substring = true) and hasAnyAncestor(hasTestTag(JournalDayTags.Strip))).performClick()
            frame(2)
            settle()
        }
        if (edit) {
            rule.onNodeWithTag(JournalTimelineTags.entry(JournalEntryId("b"))).performClick()
            frame(2)
            settle()
        }
    }

    private fun dialogShot(name: String, dark: Boolean, classic: Boolean) {
        open(JournalToday, dark = dark, classic = classic)
        rule.onNode(hasContentDescription("14:05", substring = true)).performClick()
        frame(2)
        settle()
        captureScreenRoboImage("ui/journal/$name.png")
    }

    private fun shot(name: String) = rule.onRoot().captureRoboImage("ui/journal/$name.png")

    @Test fun j04Light() { open(JournalToday, dark = false, classic = false); shot("entries_j04_light") }

    @Test fun j04Dark() { open(JournalToday, dark = true, classic = false); shot("entries_j04_dark") }

    @Test fun j04Classic() { open(JournalToday, dark = false, classic = true); shot("entries_j04_classic") }

    @Test fun j06Light() { open(JournalToday, dark = false, classic = false, edit = true); shot("entries_j06_light") }

    @Test fun j06Dark() { open(JournalToday, dark = true, classic = false, edit = true); shot("entries_j06_dark") }

    @Test fun j06Classic() { open(JournalToday, dark = false, classic = true, edit = true); shot("entries_j06_classic") }

    @Test fun j04ClassicDark() { open(JournalToday, dark = true, classic = true); shot("entries_j04_classic_dark") }

    @Test fun j06ClassicDark() { open(JournalToday, dark = true, classic = true, edit = true); shot("entries_j06_classic_dark") }

    @Test fun j08ClassicDark() { open(emptyToday, dark = true, classic = true, pick = emptyPast); shot("entries_j08_classic_dark") }

    @Test fun j08Light() { open(emptyToday, dark = false, classic = false, pick = emptyPast); shot("entries_j08_light") }

    @Test fun j08Classic() { open(emptyToday, dark = false, classic = true, pick = emptyPast); shot("entries_j08_classic") }

    @Test fun timeDialogLight() = dialogShot("entries_time_dialog_light", dark = false, classic = false)

    @Test fun timeDialogDark() = dialogShot("entries_time_dialog_dark", dark = true, classic = false)

    @Test fun timeDialogClassic() = dialogShot("entries_time_dialog_classic", dark = false, classic = true)
}
