package app.tessera.ui.journal

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class JournalDateFormatTest {
    private val today = LocalDate.of(2026, 12, 14)
    private val ru = Locale.forLanguageTag("ru")
    private val en = Locale.ENGLISH

    private fun day(date: LocalDate, locale: Locale) =
        formatJournalDay(date, today, locale, todayLabel = "Сегодня", yesterdayLabel = "Вчера")

    @Test
    fun todayAndYesterdayUseLabels() {
        assertEquals("Сегодня", day(today, ru))
        assertEquals("Вчера", day(today.minusDays(1), ru))
    }

    @Test
    fun russianUsesGenitiveMonthAndLowercaseWeekday() {
        assertEquals("пятница, 11 декабря", day(LocalDate.of(2026, 12, 11), ru))
        assertEquals("вторник, 1 декабря", day(LocalDate.of(2026, 12, 1), ru))
    }

    @Test
    fun englishFormat() {
        assertEquals("Monday, December 14", formatJournalDate(today, today, en))
        assertEquals("Friday, December 11", day(LocalDate.of(2026, 12, 11), en))
    }

    @Test
    fun yearAppearsOnlyWhenNotCurrent() {
        assertEquals("четверг, 11 декабря 2025", day(LocalDate.of(2025, 12, 11), ru))
        assertEquals("Thursday, December 11, 2025", formatJournalDate(LocalDate.of(2025, 12, 11), today, en))
    }

    @Test
    fun timeIsTwentyFourHourWithLeadingZero() {
        assertEquals("09:05", formatJournalTime(9 * 60 + 5))
        assertEquals("00:00", formatJournalTime(0))
        assertEquals("23:55", formatJournalTime(1435))
    }
}
