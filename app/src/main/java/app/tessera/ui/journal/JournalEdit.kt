package app.tessera.ui.journal

import app.tessera.domain.model.JournalEntryId
import java.time.LocalDate

data class JournalEdit(
    val id: JournalEntryId,
    val date: LocalDate,
    val minuteOfDay: Int,
    val text: String,
    val isNew: Boolean,
    val startedAtMs: Long,
    val originalText: String,
    val keyId: JournalEntryId = id,
    val placedAt: Long? = null,
    val seen: Boolean = false,
)

internal data class JournalEditPin(
    val keyId: JournalEntryId,
    val id: JournalEntryId,
    val date: LocalDate,
    val minuteOfDay: Int,
    val placedAt: Long?,
)

internal fun JournalEdit.pin() = JournalEditPin(keyId, id, date, minuteOfDay, placedAt)

sealed interface JournalEvent {
    data class EntryDeleted(val id: JournalEntryId, val text: String) : JournalEvent
}

internal class JournalEditing(
    val edit: JournalEdit? = null,
    val onCreate: (LocalDate) -> Unit = {},
    val onFreeTap: (LocalDate, Long) -> Unit = { _, _ -> },
    val onStartEdit: (LocalDate, JournalLine) -> Unit = { _, _ -> },
    val onTextChange: (String) -> Unit = {},
    val onFinish: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onTimeChosen: (JournalEntryId, Int) -> Unit = { _, _ -> },
    val onUndoDelete: (JournalEntryId, String) -> Unit = { _, _ -> },
    val onMove: (JournalEntryId, Int) -> Unit = { _, _ -> },
)
