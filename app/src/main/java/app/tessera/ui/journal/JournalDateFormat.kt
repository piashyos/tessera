package app.tessera.ui.journal

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import app.tessera.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

fun formatJournalDate(date: LocalDate, today: LocalDate, locale: Locale): String {
    val withYear = date.year != today.year
    val pattern = if (locale.language == "ru") {
        if (withYear) "EEEE, d MMMM yyyy" else "EEEE, d MMMM"
    } else {
        if (withYear) "EEEE, MMMM d, yyyy" else "EEEE, MMMM d"
    }
    return date.format(DateTimeFormatter.ofPattern(pattern, locale))
}

fun formatJournalDay(
    date: LocalDate,
    today: LocalDate,
    locale: Locale,
    todayLabel: String,
    yesterdayLabel: String,
): String = when (date) {
    today -> todayLabel
    today.minusDays(1) -> yesterdayLabel
    else -> formatJournalDate(date, today, locale)
}

fun formatJournalTime(minuteOfDay: Int): String =
    String.format(Locale.ROOT, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)

@Composable
fun journalDayLabel(date: LocalDate, today: LocalDate): String =
    formatJournalDay(
        date = date,
        today = today,
        locale = LocalConfiguration.current.locales[0],
        todayLabel = stringResource(R.string.note_date_today),
        yesterdayLabel = stringResource(R.string.note_date_yesterday),
    )
