package app.tessera.ui.journal

import app.tessera.R
import app.tessera.core.preferences.JournalViewMode
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.ui.journal.components.JournalEntryCardTags
import dagger.hilt.android.testing.HiltAndroidTest
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Test

@HiltAndroidTest
class JournalShotsTest : JournalAppHarness() {

    private fun parity(mode: ThemeMode, tag: String = "ru") {
        theme(mode, ThemePalette.WARM, grain = true, gradient = true, motion = false)
        language(tag)
        clockAt()
    }

    private fun capture(name: String, settleMs: Long = 900) {
        d.settle(settleMs)
        shot(name)
        dump(name)
    }

    private fun openToday() {
        openJournal()
        openDay(today)
    }

    private fun openMonth() {
        d.tap(handle())
        d.awaitTrue("the month open") { monthOpen() }
    }

    private fun openNovemberThird() {
        openMonth()
        d.tap(d.nodes().first { JournalDayTags.Month in it.tags && it.desc == t(R.string.journal_month_previous) && d.onScreen(it) })
        val third = YearMonth.from(today).minusMonths(1).atDay(3)
        val prefix = formatJournalDate(third, today, locale)
        d.tap(d.await("the 3rd of the previous month") { d.nodes().firstOrNull { JournalDayTags.Month in it.tags && it.desc.startsWith(prefix) && d.onScreen(it) } })
        d.awaitTrue("the month folded on the 3rd") { !monthOpen() && selectedStripDay()?.desc?.startsWith(prefix) == true }
    }

    private fun editT2() {
        softKeyboard()
        d.tap(cardText("t2") ?: error("no t2"))
        d.awaitIme()
        d.awaitTrue("the field of t2") { field()?.focused == true }
    }

    private fun liftT1To(plateText: String): Touch {
        val c = cardText("t1") ?: error("no t1")
        val touch = hold(c)
        awaitLifted()
        var (x, y) = touch.position(0)
        repeat(200) {
            if (plate() == plateText) return touch
            y += d.dp(2f)
            touch.move(0, x, y)
            Thread.sleep(40)
        }
        error("the plate never showed $plateText, it shows ${plate()}")
    }

    @Test
    fun j01Feed() {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            parity(mode)
            seedMock()
            openJournal()
            capture("j01_feed_${mode.name.lowercase()}")
            d.close()
        }
    }

    @Test
    fun j02FeedEmpty() {
        parity(ThemeMode.LIGHT)
        openJournal()
        capture("j02_feed_empty_light")
    }

    @Test
    fun j03Calendar() {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            parity(mode)
            runBlocking { prefs.setJournalViewMode(JournalViewMode.Calendar) }
            seedMock()
            openJournal()
            capture("j03_calendar_${mode.name.lowercase()}")
            d.close()
        }
    }

    @Test
    fun j04DayToday() {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            parity(mode)
            seedMock()
            openToday()
            capture("j04_day_today_${mode.name.lowercase()}")
            d.close()
        }
    }

    @Test
    fun j05DayMonth() {
        parity(ThemeMode.LIGHT)
        seedMock()
        openToday()
        openMonth()
        capture("j05_day_month_light")
    }

    @Test
    fun j06EntryEdit() {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            parity(mode)
            seedMock()
            openToday()
            editT2()
            capture("j06_entry_edit_${mode.name.lowercase()}", 1_200)
            d.back()
            d.close()
        }
    }

    @Test
    fun j07EntryDrag() {
        parity(ThemeMode.LIGHT)
        seedMock()
        openToday()
        val touch = liftT1To("13:45")
        capture("j07_entry_drag_light", 700)
        d.back()
        awaitStack()
        touch.upAll()
    }

    @Test
    fun j07EntryDragDarkAndClassic() {
        parity(ThemeMode.DARK)
        seedMock()
        openToday()
        for ((classic, mode) in listOf(false to ThemeMode.DARK, true to ThemeMode.LIGHT, true to ThemeMode.DARK)) {
            runBlocking {
                prefs.setClassicMaterial(classic)
                prefs.setThemeMode(mode)
            }
            d.settle(1_500)
            val touch = liftT1To("13:45")
            capture("j07_entry_drag_${if (classic) "classic" else "tessera"}_${mode.name.lowercase()}", 700)
            d.back()
            awaitStack()
            touch.upAll()
            d.settle(1_000)
        }
    }

    @Test
    fun j08DayEmptyPast() {
        parity(ThemeMode.LIGHT)
        seedMock()
        openToday()
        openNovemberThird()
        capture("j08_day_empty_past_light")
    }

    @Test
    fun loadPalettesSkinsModes() {
        parity(ThemeMode.LIGHT)
        seedMock()
        openToday()
        for (classic in listOf(false, true)) {
            for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                for (palette in ThemePalette.entries) {
                    runBlocking {
                        prefs.setClassicMaterial(classic)
                        prefs.setThemeMode(mode)
                        prefs.setThemePalette(palette)
                    }
                    capture("load_j04_${if (classic) "classic" else "tessera"}_${mode.name.lowercase()}_${palette.name.lowercase()}", 1_200)
                }
            }
        }
    }

    @Test
    fun loadFontScale() {
        parity(ThemeMode.LIGHT)
        d.shell("settings put system font_scale 1.3")
        onExit { d.shell("settings put system font_scale 1.0") }
        seedMock()
        longDay(today.minusDays(2), count = 8, prefix = "w")
        entry("w_long", today.minusDays(2), 23 * 60 + 55, "Очень длинная запись ".repeat(30).trim())
        openJournal()
        capture("load_font13_j01_light")
        openDay(today)
        capture("load_font13_j04_light")
        openMonth()
        capture("load_font13_j05_light")
        d.back()
        d.awaitTrue("the month folded") { !monthOpen() }
        editT2()
        capture("load_font13_j06_light", 1_200)
    }

    @Test
    fun loadLandscape() {
        parity(ThemeMode.LIGHT)
        d.shell("settings put system accelerometer_rotation 0")
        d.shell("settings put system user_rotation 1")
        onExit {
            d.shell("settings put system user_rotation 0")
            d.shell("settings put system accelerometer_rotation 1")
        }
        seedMock()
        openJournal()
        capture("load_land_j01_light", 1_500)
        d.tap(d.await("the card of today") { feedCard(today) })
        d.awaitTrue("the day open", 8_000) { dayFull() && d.byTag(JournalTimelineTags.Root).isNotEmpty() }
        capture("load_land_j04_light", 1_200)
        openMonth()
        capture("load_land_j05_light", 1_200)
        d.back()
        d.awaitTrue("the month folded") { !monthOpen() }
        editT2()
        capture("load_land_j06_light", 1_200)
    }

    @Test
    fun loadEnglish() {
        parity(ThemeMode.LIGHT, "en")
        seedMock()
        openJournal()
        capture("load_en_j01_light")
        openDay(today)
        capture("load_en_j04_light")
        openNovemberThird()
        capture("load_en_j08_light")
        d.back()
        d.awaitTrue("the day closed", 8_000) { dayClosed() }
        runBlocking { prefs.setJournalViewMode(JournalViewMode.Calendar) }
        d.awaitTrue("the calendar") { d.byTag(JournalScreenTags.Calendar).isNotEmpty() }
        capture("load_en_j03_light")
    }

    @Test
    fun statesEdges() {
        parity(ThemeMode.LIGHT)
        entry("m0", today.minusDays(1), 0, "Полночь ровно")
        entry("m1", today.minusDays(1), 23 * 60 + 55, "Последние пять минут дня")
        entry("big", today.minusDays(2), 12 * 60, "Очень длинный текст записи без переносов ".repeat(40).trim())
        longDay(today.minusDays(4), count = 40, prefix = "many", from = 5)
        openJournal()
        capture("state_feed_edges_light")
        openDay(today.minusDays(1))
        capture("state_day_midnight_top_light")
        val tl = timeline().bounds
        repeat(4) { d.drag(tl.centerX(), tl.bottom - d.dp(60f), tl.top + d.dp(60f)) }
        capture("state_day_midnight_bottom_light")
        d.tap(stripDay(today.minusDays(2)) ?: error("no strip day -2"))
        d.awaitTrue("the long text day") { cardText("big") != null }
        capture("state_day_long_text_light")
        d.tap(stripDay(today.minusDays(4)) ?: error("no strip day -4"))
        d.awaitTrue("the full day") { cardText("many0") != null || card("many0") != null }
        capture("state_day_many_top_light")
        repeat(6) { d.drag(tl.centerX(), tl.bottom - d.dp(60f), tl.top + d.dp(60f)) }
        capture("state_day_many_bottom_light")
        d.tap(stripDay(today.minusDays(5)) ?: error("no strip day -5"))
        d.awaitTrue("the empty past day") { d.byTag(JournalEntryCardTags.Field).isEmpty() && card("many0") == null }
        capture("state_day_empty_past_light")
    }
}
