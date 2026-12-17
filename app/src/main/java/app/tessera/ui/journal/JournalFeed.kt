package app.tessera.ui.journal

import app.tessera.domain.model.JournalEntry
import app.tessera.domain.model.JournalEntryId
import app.tessera.domain.model.inStepOrder
import java.time.LocalDate

const val JOURNAL_FEED_PREVIEW_LINES = 3

data class JournalLine(
    val id: JournalEntryId,
    val minuteOfDay: Int,
    val text: String,
    val body: String = text,
)

data class JournalFeedDay(
    val date: LocalDate,
    val count: Int,
    val lines: List<JournalLine>,
    val moreCount: Int,
)

private val LineBreaks = Regex("\\s*[\\r\\n]+\\s*")

fun journalPreviewText(text: String): String = text.trim().replace(LineBreaks, " ")

fun groupJournalDays(entries: List<JournalEntry>, keep: JournalEntryId? = null): Map<LocalDate, List<JournalLine>> =
    entries
        .filterNot { it.isNew && it.text.isBlank() && it.id != keep }
        .groupBy { it.date }
        .mapValues { (_, day) ->
            day.inStepOrder().map { JournalLine(it.id, it.minuteOfDay, journalPreviewText(it.text), it.text) }
        }

internal fun groupJournalTimeline(entries: List<JournalEntry>, pin: JournalEditPin): Map<LocalDate, List<JournalLine>> {
    val edited = entries.firstOrNull { it.id == pin.id }
    val pinned = JournalEntry(
        id = pin.keyId,
        date = pin.date,
        minuteOfDay = pin.minuteOfDay,
        text = edited?.text.orEmpty(),
        placedAt = pin.placedAt ?: edited?.placedAt ?: Long.MAX_VALUE,
        isNew = false,
        updatedAt = edited?.updatedAt ?: 0L,
    )
    return (entries.filterNot { (it.isNew && it.text.isBlank()) || it.id == pin.id || it.id == pin.keyId } + pinned)
        .groupBy { it.date }
        .mapValues { (_, day) ->
            day.inStepOrder().map { JournalLine(it.id, it.minuteOfDay, journalPreviewText(it.text), it.text) }
        }
}

fun buildJournalFeed(byDate: Map<LocalDate, List<JournalLine>>, today: LocalDate): List<JournalFeedDay> {
    val past = byDate.filter { (date, lines) -> date.isBefore(today) && lines.isNotEmpty() }.keys.sortedDescending()
    return (listOf(today) + past).map { date ->
        val lines = byDate[date].orEmpty()
        JournalFeedDay(
            date = date,
            count = lines.size,
            lines = lines.take(JOURNAL_FEED_PREVIEW_LINES),
            moreCount = (lines.size - JOURNAL_FEED_PREVIEW_LINES).coerceAtLeast(0),
        )
    }
}
