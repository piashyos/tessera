package app.tessera.ui.journal

import java.time.LocalDate

fun dayAfterWeekPaged(selected: LocalDate, pagedWeekStart: LocalDate, today: LocalDate): LocalDate {
    val sameWeekday = pagedWeekStart.plusDays((selected.dayOfWeek.value - 1).toLong())
    return if (sameWeekday.isAfter(today)) today else sameWeekday
}
