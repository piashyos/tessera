package app.tessera.domain.model

import java.time.LocalDate

data class JournalEntry(
    val id: JournalEntryId,
    val date: LocalDate,
    val minuteOfDay: Int,
    val text: String,
    val placedAt: Long,
    val isNew: Boolean,
    val updatedAt: Long,
)

const val JOURNAL_STEP_MINUTES = 5
const val JOURNAL_LAST_MINUTE = 1435

fun snapToJournalStep(minute: Int): Int =
    (minute.coerceIn(0, JOURNAL_LAST_MINUTE + JOURNAL_STEP_MINUTES - 1) / JOURNAL_STEP_MINUTES) * JOURNAL_STEP_MINUTES

fun clampJournalMinute(minute: Int): Int = minute.coerceIn(0, JOURNAL_LAST_MINUTE)

val JournalEntryStepOrder: Comparator<JournalEntry> =
    compareBy<JournalEntry>({ it.minuteOfDay }, { it.placedAt }, { it.id.value })

fun List<JournalEntry>.inStepOrder(): List<JournalEntry> = sortedWith(JournalEntryStepOrder)
