package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import app.tessera.core.preferences.JournalViewMode
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.ui.theme.TesseraTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val ShotTag = "timeline_shot"

private val J04 = listOf(
    jline(0, minutes(13, 20), "Созвон с командой: план на неделю и разбор задач"),
    jline(1, minutes(14, 5), "Пишу спеку журнала"),
    jline(2, minutes(15, 30), "Кофе"),
)

private val Nov3 = LocalDate.of(2026, 11, 3)

private class TimelineScene(private val rule: androidx.compose.ui.test.junit4.ComposeContentTestRule) {
    var date by mutableStateOf(JournalToday)
    lateinit var timelineState: JournalTimelineState

    fun show(
        date: LocalDate = JournalToday,
        lines: List<JournalLine> = J04,
        now: Int? = minutes(14, 7),
        dark: Boolean = false,
        classic: Boolean = false,
        fontScale: Float = 1f,
        palette: ThemePalette = ThemePalette.Default,
        expandMonth: Boolean = false,
    ) {
        this.date = date
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TesseraTheme(darkTheme = dark, dynamicColor = false, palette = palette, classic = classic) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        timelineState = rememberJournalTimelineState(this@TimelineScene.date)
                        Box(modifier = Modifier.fillMaxSize().testTag(ShotTag)) {
                            JournalDayScreen(
                                date = this@TimelineScene.date,
                                today = JournalToday,
                                byDate = mapOf(this@TimelineScene.date to lines),
                                onDateChange = { this@TimelineScene.date = it },
                                onBack = {},
                                timeline = { day, bodyState ->
                                    JournalDayTimeline(
                                        date = day,
                                        today = JournalToday,
                                        nowMinute = now ?: 0,
                                        lines = lines,
                                        bodyState = bodyState,
                                        timelineState = timelineState,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        if (expandMonth) {
            rule.onNodeWithTag(JournalDayTags.Handle).performClick()
        }
        rule.waitForIdle()
    }

    fun openRuler(topStep: Int) {
        rule.runOnUiThread { runBlocking { timelineState.jumpTo(1f) } }
        rule.waitForIdle()
        val geometry = timelineState.lastGeometry!!
        val target = geometry.stepTops[topStep] - 12f * 3f
        rule.runOnUiThread { timelineState.consumeScroll(target - timelineState.offsetPx) }
        rule.waitForIdle()
    }

    fun shot(name: String) {
        rule.onNodeWithTag(ShotTag).captureRoboImage("ui/journal/$name.png")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w375dp-h812dp-port-xxhdpi")
class JournalTimelineScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val scene by lazy { TimelineScene(rule) }

    @Test fun dayLight() {
        scene.show()
        scene.shot("timeline_day_light")
    }

    @Test fun dayDark() {
        scene.show(dark = true)
        scene.shot("timeline_day_dark")
    }

    @Test fun dayClassic() {
        scene.show(classic = true)
        scene.shot("timeline_day_classic")
    }

    @Test fun dayClassicDark() {
        scene.show(classic = true, dark = true)
        scene.shot("timeline_day_classic_dark")
    }

    @Test fun dayScaled() {
        scene.show(fontScale = 1.3f)
        scene.shot("timeline_day_x13")
    }

    @Test fun daySage() {
        scene.show(palette = ThemePalette.SAGE)
        scene.shot("timeline_day_sage")
    }

    @Test fun emptyPastDayLight() {
        scene.show(date = Nov3, lines = emptyList(), now = null)
        scene.shot("timeline_empty_light")
    }

    @Test fun emptyPastDayDark() {
        scene.show(date = Nov3, lines = emptyList(), now = null, dark = true)
        scene.shot("timeline_empty_dark")
    }

    @Test fun emptyPastDayClassic() {
        scene.show(date = Nov3, lines = emptyList(), now = null, classic = true)
        scene.shot("timeline_empty_classic")
    }

    @Test fun emptyPastDayClassicDark() {
        scene.show(date = Nov3, lines = emptyList(), now = null, classic = true, dark = true)
        scene.shot("timeline_empty_classic_dark")
    }

    @Test fun dayUnderTheMonth() {
        scene.show(expandMonth = true)
        scene.shot("timeline_month_light")
    }

    @Test fun rulerOpened() {
        scene.show(now = null)
        scene.openRuler(topStep = 13 * 12 + 2)
        scene.shot("timeline_ruler_light")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w375dp-h812dp-port-xxhdpi")
class JournalTimelineBackdropScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { JournalHost(rule) }

    @Test fun dayWithTheSkinBackground() {
        rule.mainClock.autoAdvance = false
        host.backdrop = JournalBackdrop(ThemeMode.LIGHT, false, true, 0.5f, 1, true, false)
        val entries = J04.map { journalEntry(JournalToday, it.minuteOfDay, it.text, id = it.id.value) }
        val byDate = groupJournalDays(entries)
        host.show(
            JournalState.Content(
                JournalViewMode.Feed,
                JournalToday,
                buildJournalFeed(byDate, JournalToday),
                byDate,
                nowMinute = minutes(14, 7),
            ),
        )
        repeat(2) { rule.mainClock.advanceTimeByFrame() }
        rule.onNodeWithTag(JournalScreenTags.card(JournalToday), useUnmergedTree = true).performClick()
        rule.mainClock.advanceTimeBy(3_000)
        rule.onRoot().captureRoboImage("ui/journal/timeline_day_backdrop_light.png")
    }
}
