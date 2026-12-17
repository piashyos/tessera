package app.tessera.core.ui.components

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarPagingTest {
    private val today = LocalDate.of(2026, 12, 14)

    @Test fun monthWeekCounts() {
        assertEquals(5, weeksInMonth(YearMonth.of(2026, 12)))
        assertEquals(6, weeksInMonth(YearMonth.of(2026, 8)))
        assertEquals(4, weeksInMonth(YearMonth.of(2027, 2)))
    }

    @Test fun currentMonthIsLastPageAndDecember1926IsFirst() {
        val oldest = oldestMonth(today)
        val count = monthPageCount(oldest, today)
        assertEquals(YearMonth.of(1926, 12), oldest)
        assertEquals(1201, count)
        assertEquals(count - 1, monthPageOf(oldest, today, YearMonth.of(2026, 12)))
        assertEquals(0, monthPageOf(oldest, today, YearMonth.of(1926, 12)))
    }

    @Test fun monthTargetsOutsideTheRangeAreClamped() {
        val oldest = oldestMonth(today)
        val last = monthPageCount(oldest, today) - 1
        assertEquals(last, monthPageOf(oldest, today, YearMonth.of(2027, 3)))
        assertEquals(0, monthPageOf(oldest, today, YearMonth.of(1900, 1)))
    }

    @Test fun currentWeekIsLastPageAndHundredYearsBackIsAvailable() {
        val oldest = oldestWeekStart(today)
        val count = weekPageCount(oldest, today)
        assertEquals(DayOfWeek.MONDAY, oldest.dayOfWeek)
        assertEquals(count - 1, weekPageOf(oldest, today, today))
        assertEquals(count - 1, weekPageOf(oldest, today, LocalDate.of(2026, 12, 20)))
        assertEquals(count - 2, weekPageOf(oldest, today, LocalDate.of(2026, 12, 13)))
        assertEquals(0, weekPageOf(oldest, today, LocalDate.of(1926, 12, 14)))
        assertEquals(count - 1, weekPageOf(oldest, today, LocalDate.of(2027, 1, 5)))
    }

    @Test fun weekStartIsMonday() {
        assertEquals(LocalDate.of(2026, 12, 14), weekStartOf(LocalDate.of(2026, 12, 20)))
        assertEquals(LocalDate.of(2026, 12, 14), weekStartOf(LocalDate.of(2026, 12, 14)))
        assertEquals(LocalDate.of(2026, 12, 7), weekStartOf(LocalDate.of(2026, 12, 13)))
    }

    @Test fun russianLabels() {
        val ru = Locale("ru")
        assertEquals("Декабрь 2026", formatMonthTitle(YearMonth.of(2026, 12), ru))
        assertEquals("Август 2026", formatMonthTitle(YearMonth.of(2026, 8), ru))
        assertEquals("Пн", formatWeekdayShort(DayOfWeek.MONDAY, ru))
        assertEquals("Вс", formatWeekdayShort(DayOfWeek.SUNDAY, ru))
    }

    @Test fun englishLabels() {
        val en = Locale.ENGLISH
        assertEquals("December 2026", formatMonthTitle(YearMonth.of(2026, 12), en))
        assertEquals("Mon", formatWeekdayShort(DayOfWeek.MONDAY, en))
        assertEquals("Sun", formatWeekdayShort(DayOfWeek.SUNDAY, en))
    }
}
