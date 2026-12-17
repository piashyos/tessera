package app.tessera.core.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

internal const val CalendarHistoryYears = 100L

fun weekStartOf(date: LocalDate): LocalDate = date.minusDays((date.dayOfWeek.value - 1).toLong())

fun weeksInMonth(month: YearMonth): Int {
    val leadingBlanks = month.atDay(1).dayOfWeek.value - 1
    return (leadingBlanks + month.lengthOfMonth() + 6) / 7
}

internal fun oldestMonth(today: LocalDate): YearMonth = YearMonth.from(today).minusYears(CalendarHistoryYears)

internal fun oldestWeekStart(today: LocalDate): LocalDate = weekStartOf(today.minusYears(CalendarHistoryYears))

internal fun monthPageCount(oldest: YearMonth, today: LocalDate): Int =
    (ChronoUnit.MONTHS.between(oldest, YearMonth.from(today)) + 1).toInt()

internal fun monthPageOf(oldest: YearMonth, today: LocalDate, month: YearMonth): Int =
    ChronoUnit.MONTHS.between(oldest, month).toInt().coerceIn(0, monthPageCount(oldest, today) - 1)

internal fun weekPageCount(oldest: LocalDate, today: LocalDate): Int =
    (ChronoUnit.WEEKS.between(oldest, weekStartOf(today)) + 1).toInt()

internal fun weekPageOf(oldest: LocalDate, today: LocalDate, date: LocalDate): Int =
    ChronoUnit.WEEKS.between(oldest, weekStartOf(date)).toInt().coerceIn(0, weekPageCount(oldest, today) - 1)

fun formatMonthTitle(month: YearMonth, locale: Locale): String =
    DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(month).replaceFirstChar { it.titlecase(locale) }

fun formatWeekdayShort(day: DayOfWeek, locale: Locale): String =
    day.getDisplayName(TextStyle.SHORT_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }

internal fun Modifier.skipMeasureWithoutWidth(): Modifier = layout { measurable, constraints ->
    if (constraints.maxWidth == 0) {
        layout(0, 0) {}
    } else {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}
