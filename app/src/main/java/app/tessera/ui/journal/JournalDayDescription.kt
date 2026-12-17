package app.tessera.ui.journal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import app.tessera.R
import java.time.LocalDate

@Composable
internal fun rememberJournalDayDescription(
    byDate: Map<LocalDate, List<JournalLine>>,
    today: LocalDate,
): (LocalDate) -> String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(byDate, today, context, configuration) {
        { date: LocalDate ->
            val count = byDate[date]?.size ?: 0
            val suffix = if (count == 0) {
                context.resources.getString(R.string.journal_no_entries)
            } else {
                context.resources.getQuantityString(R.plurals.journal_entries_count, count, count)
            }
            "${formatJournalDate(date, today, configuration.locales[0])}, $suffix"
        }
    }
}
