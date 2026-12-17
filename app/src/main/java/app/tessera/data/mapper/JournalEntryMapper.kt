package app.tessera.data.mapper

import app.tessera.data.local.entity.JournalEntryEntity
import app.tessera.data.remote.RemoteJournalEntry
import app.tessera.domain.model.JournalEntry
import app.tessera.domain.model.JournalEntryId
import app.tessera.domain.model.snapToJournalStep
import java.time.LocalDate

object JournalEntryMapper {
    const val FIELD_DATE = "date"
    const val FIELD_MINUTE = "minute"
    const val FIELD_TEXT = "text"
    const val FIELD_PLACED_AT = "placedAt"
    const val FIELD_UPDATED_AT = "updatedAt"
    const val FIELD_DELETED_AT = "deletedAt"

    fun toDomain(entity: JournalEntryEntity): JournalEntry =
        JournalEntry(
            id = JournalEntryId(entity.id),
            date = LocalDate.ofEpochDay(entity.epochDay),
            minuteOfDay = entity.minuteOfDay,
            text = entity.text,
            placedAt = entity.placedAt,
            isNew = entity.isNew,
            updatedAt = entity.updatedAt,
        )

    fun toRemote(entity: JournalEntryEntity): RemoteJournalEntry =
        RemoteJournalEntry(
            id = entity.id,
            date = LocalDate.ofEpochDay(entity.epochDay).toString(),
            minute = entity.minuteOfDay,
            text = entity.text,
            placedAt = entity.placedAt,
            updatedAt = entity.updatedAt,
            deletedAt = entity.deletedAt,
        )

    fun toEntity(remote: RemoteJournalEntry, ownerId: String, syncedAt: Long): JournalEntryEntity? {
        val date = runCatching { LocalDate.parse(remote.date) }.getOrNull() ?: return null
        return JournalEntryEntity(
            id = remote.id,
            ownerId = ownerId,
            epochDay = date.toEpochDay(),
            minuteOfDay = snapToJournalStep(remote.minute),
            text = remote.text,
            placedAt = remote.placedAt,
            isNew = false,
            updatedAt = remote.updatedAt,
            deletedAt = remote.deletedAt,
            syncedAt = syncedAt,
        )
    }

    fun toWire(remote: RemoteJournalEntry): Map<String, Any?> =
        mapOf(
            FIELD_DATE to remote.date,
            FIELD_MINUTE to remote.minute,
            FIELD_TEXT to remote.text,
            FIELD_PLACED_AT to remote.placedAt,
            FIELD_UPDATED_AT to remote.updatedAt,
            FIELD_DELETED_AT to remote.deletedAt,
        )

    fun fromWire(id: String, data: Map<String, Any?>?): RemoteJournalEntry? {
        if (data == null) return null
        val date = data[FIELD_DATE] as? String ?: return null
        val minute = (data[FIELD_MINUTE] as? Number)?.toInt() ?: return null
        val text = data[FIELD_TEXT] as? String ?: return null
        val updatedAt = (data[FIELD_UPDATED_AT] as? Number)?.toLong() ?: return null
        val placedAt = (data[FIELD_PLACED_AT] as? Number)?.toLong() ?: updatedAt
        return RemoteJournalEntry(
            id = id,
            date = date,
            minute = minute,
            text = text,
            placedAt = placedAt,
            updatedAt = updatedAt,
            deletedAt = (data[FIELD_DELETED_AT] as? Number)?.toLong(),
        )
    }
}
