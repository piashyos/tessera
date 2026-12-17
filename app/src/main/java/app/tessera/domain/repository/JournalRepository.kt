package app.tessera.domain.repository

import app.tessera.domain.model.JournalEditOutcome
import app.tessera.domain.model.JournalEntry
import app.tessera.domain.model.JournalEntryId
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

interface JournalRepository {
    fun observeEntries(): Flow<List<JournalEntry>>

    fun observeDay(date: LocalDate): Flow<List<JournalEntry>>

    suspend fun create(date: LocalDate, minuteOfDay: Int): JournalEntryId

    suspend fun updateText(id: JournalEntryId, text: String)

    suspend fun finishEdit(id: JournalEntryId, text: String): JournalEditOutcome

    suspend fun move(id: JournalEntryId, minuteOfDay: Int)

    suspend fun delete(id: JournalEntryId): JournalEditOutcome

    suspend fun restore(id: JournalEntryId, text: String? = null)

    suspend fun continueAfterRemoteDelete(id: JournalEntryId, date: LocalDate, minuteOfDay: Int, placedAt: Long, text: String): JournalEntryId?
}
