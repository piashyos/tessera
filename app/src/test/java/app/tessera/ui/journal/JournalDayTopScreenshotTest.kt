package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.ui.theme.TesseraTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val ShotTag = "day_top_shot"

private val RuDays: Map<LocalDate, List<String>> = mapOf(
    dec(14) to listOf("Созвон с командой: план на неделю и разбор задач", "Пишу спеку журнала", "Кофе"),
    dec(13) to listOf("Утренняя пробежка", "Завтрак"),
    dec(11) to listOf("Встреча с Антоном по плану релиза"),
    dec(9) to listOf("Поход в магазин", "Звонок родителям"),
    dec(8) to listOf("Вечерняя тренировка"),
)

private class DayTopScene(private val rule: androidx.compose.ui.test.junit4.ComposeContentTestRule) {
    var date by mutableStateOf(dec(14))

    fun show(
        date: LocalDate = dec(14),
        height: Dp? = 200.dp,
        dark: Boolean = false,
        classic: Boolean = false,
        fontScale: Float = 1f,
        palette: ThemePalette = ThemePalette.Default,
        today: LocalDate = JournalToday,
        entries: Map<LocalDate, List<String>> = RuDays,
        expandMonth: Boolean = false,
    ) {
        this.date = date
        val byDate = journalContent(days = entries, today = today).byDate
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TesseraTheme(darkTheme = dark, dynamicColor = false, palette = palette, classic = classic) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                            Box(modifier = (if (height != null) Modifier.height(height) else Modifier.fillMaxSize()).testTag(ShotTag)) {
                                JournalDayScreen(
                                    date = this@DayTopScene.date,
                                    today = today,
                                    byDate = byDate,
                                    onDateChange = { this@DayTopScene.date = it },
                                    onBack = {},
                                )
                            }
                        }
                    }
                }
            }
        }
        if (expandMonth) {
            rule.onNodeWithTag(JournalDayTags.Handle).performClick()
            rule.waitForIdle()
        }
    }

    fun shot(name: String, wholeScreen: Boolean = false) {
        val target = if (wholeScreen) rule.onRoot() else rule.onNodeWithTag(ShotTag)
        target.captureRoboImage("ui/journal/$name.png")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w375dp-h812dp-port-xxhdpi")
class JournalDayTopScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val scene by lazy { DayTopScene(rule) }

    private val collapsedHeight = 190.dp
    private val monthHeight = 420.dp

    @Test fun stripLight() {
        scene.show(height = collapsedHeight)
        scene.shot("day_top_light")
    }

    @Test fun stripDark() {
        scene.show(height = collapsedHeight, dark = true)
        scene.shot("day_top_dark")
    }

    @Test fun stripClassic() {
        scene.show(height = collapsedHeight, classic = true)
        scene.shot("day_top_classic")
    }

    @Test fun stripClassicDark() {
        scene.show(height = collapsedHeight, classic = true, dark = true)
        scene.shot("day_top_classic_dark")
    }

    @Test fun stripScaled() {
        scene.show(height = 240.dp, fontScale = 1.3f)
        scene.shot("day_top_x13")
    }

    @Test fun stripSage() {
        scene.show(height = collapsedHeight, palette = ThemePalette.SAGE)
        scene.shot("day_top_sage")
    }

    @Test fun stripPastDayWithTodayButton() {
        scene.show(date = dec(9), height = collapsedHeight)
        scene.shot("day_top_past_light")
    }

    @Test fun monthLight() {
        scene.show(height = monthHeight, expandMonth = true)
        scene.shot("day_month_light")
    }

    @Test fun monthDark() {
        scene.show(height = monthHeight, dark = true, expandMonth = true)
        scene.shot("day_month_dark")
    }

    @Test fun monthClassic() {
        scene.show(height = monthHeight, classic = true, expandMonth = true)
        scene.shot("day_month_classic")
    }

    @Test fun monthClassicDark() {
        scene.show(height = monthHeight, classic = true, dark = true, expandMonth = true)
        scene.shot("day_month_classic_dark")
    }

    @Test fun monthScaled() {
        scene.show(height = 470.dp, fontScale = 1.3f, expandMonth = true)
        scene.shot("day_month_x13")
    }

    @Test fun monthSage() {
        scene.show(height = monthHeight, palette = ThemePalette.SAGE, expandMonth = true)
        scene.shot("day_month_sage")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w812dp-h375dp-land-xxhdpi")
class JournalDayLandscapeScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val scene by lazy { DayTopScene(rule) }

    @Test fun monthLandscape() {
        scene.show(height = null, today = LocalDate.of(2026, 8, 20), date = LocalDate.of(2026, 8, 20), entries = RuDays.mapKeys { (date, _) -> date.withMonth(8) }, expandMonth = true)
        scene.shot("day_month_land", wholeScreen = true)
    }

    @Test fun monthLandscapeScaled() {
        scene.show(height = null, fontScale = 1.3f, today = LocalDate.of(2026, 8, 20), date = LocalDate.of(2026, 8, 20), entries = RuDays.mapKeys { (date, _) -> date.withMonth(8) }, expandMonth = true)
        scene.shot("day_month_land_x13", wholeScreen = true)
    }

    @Test fun monthLandscapeDark() {
        scene.show(height = null, dark = true, today = LocalDate.of(2026, 8, 20), date = LocalDate.of(2026, 8, 20), entries = RuDays.mapKeys { (date, _) -> date.withMonth(8) }, expandMonth = true)
        scene.shot("day_month_land_dark", wholeScreen = true)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w1280dp-h800dp")
class JournalDayTabletScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val scene by lazy { DayTopScene(rule) }

    @Test fun tabletStrip() {
        scene.show(height = null)
        scene.shot("day_top_tablet", wholeScreen = true)
    }

    @Test fun tabletMonth() {
        scene.show(height = null, expandMonth = true)
        scene.shot("day_month_tablet", wholeScreen = true)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w375dp-h812dp-port-xxhdpi")
class JournalDayBackdropScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { JournalHost(rule) }

    @Test fun dayLayerPaintsTheSkinBackground() {
        rule.mainClock.autoAdvance = false
        host.backdrop = JournalBackdrop(ThemeMode.LIGHT, false, true, 0.5f, 1, true, false)
        host.show(journalContent(days = RuDays))
        repeat(2) { rule.mainClock.advanceTimeByFrame() }
        rule.onNodeWithTag(JournalScreenTags.card(dec(14)), useUnmergedTree = true).performClick()
        rule.mainClock.advanceTimeBy(3_000)
        rule.onRoot().captureRoboImage("ui/journal/day_backdrop_light.png")
    }
}
