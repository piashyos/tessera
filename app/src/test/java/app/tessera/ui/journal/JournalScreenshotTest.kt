package app.tessera.ui.journal

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.tessera.core.preferences.JournalViewMode
import app.tessera.core.preferences.ThemePalette
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w375dp-h812dp-port-xxhdpi")
class JournalScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { JournalHost(rule) }

    private val days: Map<LocalDate, List<String>> = mapOf(
        dec(14) to listOf("Созвон с командой: план на неделю и разбор задач", "Пишу спеку журнала", "Кофе"),
        dec(13) to listOf("Утренняя пробежка", "Завтрак", "Разбор почты", "Ревью MR", "Обед", "Прогулка", "Чтение"),
        dec(11) to listOf("Встреча с Антоном по плану релиза"),
        dec(8) to listOf("Поход в магазин", "Звонок родителям", "Вечерняя тренировка"),
        dec(1) to listOf("Первый день декабря"),
    )

    private fun shot(name: String) = rule.onRoot().captureRoboImage("ui/journal/$name.png")

    private fun capture(
        name: String,
        mode: JournalViewMode = JournalViewMode.Feed,
        today: LocalDate = JournalToday,
        data: Map<LocalDate, List<String>> = days,
        dark: Boolean = false,
        classic: Boolean = false,
        fontScale: Float = 1f,
        palette: ThemePalette = ThemePalette.Default,
    ) {
        host.show(journalContent(mode, today, data), classic = classic, dark = dark, fontScale = fontScale, palette = palette)
        shot(name)
    }

    private val august = LocalDate.of(2026, 8, 20)
    private val augustDays: Map<LocalDate, List<String>> = mapOf(
        LocalDate.of(2026, 8, 3) to listOf("Планёрка", "Спринт"),
        LocalDate.of(2026, 8, 12) to List(5) { "Запись номер $it" },
        august to listOf("Сегодня пишу", "Ещё запись", "Третья"),
    )

    @Test fun feedLight() = capture("feed_light")

    @Test fun feedDark() = capture("feed_dark", dark = true)

    @Test fun feedClassic() = capture("feed_classic", classic = true)

    @Test fun feedClassicDark() = capture("feed_classic_dark", classic = true, dark = true)

    @Test fun feedSage() = capture("feed_sage", palette = ThemePalette.SAGE)

    @Test fun feedEmptyDark() = capture("feed_empty_dark", data = emptyMap(), dark = true)

    @Test fun feedEmptyClassic() = capture("feed_empty_classic", data = emptyMap(), classic = true)

    @Test fun feedEmptyClassicDark() = capture("feed_empty_classic_dark", data = emptyMap(), classic = true, dark = true)

    @Test fun calendarClassicDark() = capture("calendar_dec_classic_dark", JournalViewMode.Calendar, classic = true, dark = true)

    @Test fun feedScaled() = capture("feed_x13", fontScale = 1.3f)

    @Test fun feedEmpty() = capture("feed_empty_light", data = emptyMap())

    @Test fun calendarLight() = capture("calendar_dec_light", JournalViewMode.Calendar)

    @Test fun calendarDark() = capture("calendar_dec_dark", JournalViewMode.Calendar, dark = true)

    @Test fun calendarClassic() = capture("calendar_dec_classic", JournalViewMode.Calendar, classic = true)

    @Test fun calendarScaled() = capture("calendar_dec_x13", JournalViewMode.Calendar, fontScale = 1.3f)

    @Test fun calendarAugustSixWeeks() =
        capture("calendar_aug_light", JournalViewMode.Calendar, today = august, data = augustDays)

    @Test fun calendarAugustScaled() =
        capture("calendar_aug_x13", JournalViewMode.Calendar, today = august, data = augustDays, fontScale = 1.3f)

    @Test fun openFromCardMiddle() {
        rule.mainClock.autoAdvance = false
        host.show(journalContent(JournalViewMode.Feed, JournalToday, days))
        repeat(2) { rule.mainClock.advanceTimeByFrame() }
        rule.onNodeWithTag(JournalScreenTags.card(dec(13)), useUnmergedTree = true).performClick()
        repeat(9) { rule.mainClock.advanceTimeByFrame() }
        shot("open_from_card_mid")
    }

    @Test fun openFromCellMiddle() {
        rule.mainClock.autoAdvance = false
        host.show(journalContent(JournalViewMode.Calendar, JournalToday, days))
        repeat(2) { rule.mainClock.advanceTimeByFrame() }
        rule.onNodeWithTag(JournalScreenTags.cell(dec(8)), useUnmergedTree = true).performClick()
        repeat(9) { rule.mainClock.advanceTimeByFrame() }
        shot("open_from_cell_mid")
    }

    @Test fun openFromCardMiddleClassic() {
        rule.mainClock.autoAdvance = false
        host.show(journalContent(JournalViewMode.Feed, JournalToday, days), classic = true)
        repeat(2) { rule.mainClock.advanceTimeByFrame() }
        rule.onNodeWithTag(JournalScreenTags.card(dec(13)), useUnmergedTree = true).performClick()
        repeat(9) { rule.mainClock.advanceTimeByFrame() }
        shot("open_from_card_mid_classic")
    }

    @Test fun dayShellLight() {
        rule.mainClock.autoAdvance = false
        host.show(journalContent(JournalViewMode.Feed, JournalToday, days))
        repeat(2) { rule.mainClock.advanceTimeByFrame() }
        rule.onNodeWithTag(JournalScreenTags.card(dec(11)), useUnmergedTree = true).performClick()
        rule.mainClock.advanceTimeBy(3_000)
        shot("day_shell_light")
    }
}
