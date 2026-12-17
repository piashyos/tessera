package app.tessera.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import app.tessera.data.local.entity.JournalEntryEntity
import app.tessera.domain.model.JournalEditOutcome
import kotlinx.coroutines.flow.Flow

@Dao
interface JournalDao {
    @Query("SELECT * FROM journal_entries WHERE deletedAt IS NULL ORDER BY epochDay DESC, minuteOfDay, placedAt, id")
    fun observeVisible(): Flow<List<JournalEntryEntity>>

    @Query("SELECT * FROM journal_entries WHERE deletedAt IS NULL AND epochDay = :epochDay ORDER BY minuteOfDay, placedAt, id")
    fun observeDay(epochDay: Long): Flow<List<JournalEntryEntity>>

    @Query("SELECT * FROM journal_entries WHERE id = :id")
    suspend fun getById(id: String): JournalEntryEntity?

    @Query("SELECT * FROM journal_entries")
    suspend fun getAll(): List<JournalEntryEntity>

    @Upsert
    suspend fun upsert(entry: JournalEntryEntity)

    @Query("UPDATE journal_entries SET text = :text, updatedAt = :ts, syncedAt = NULL WHERE id = :id AND deletedAt IS NULL")
    suspend fun updateText(id: String, text: String, ts: Long)

    @Query("UPDATE journal_entries SET isNew = 0, updatedAt = :ts, syncedAt = NULL WHERE id = :id AND isNew = 1")
    suspend fun commitNew(id: String, ts: Long)

    @Query("UPDATE journal_entries SET minuteOfDay = :minuteOfDay, placedAt = :ts, updatedAt = :ts, syncedAt = NULL WHERE id = :id AND deletedAt IS NULL")
    suspend fun place(id: String, minuteOfDay: Int, ts: Long)

    @Query("UPDATE journal_entries SET deletedAt = :ts, updatedAt = :ts, syncedAt = NULL WHERE id = :id")
    suspend fun softDelete(id: String, ts: Long)

    @Query("UPDATE journal_entries SET deletedAt = NULL, text = COALESCE(:text, text), updatedAt = :ts, syncedAt = NULL WHERE id = :id")
    suspend fun restore(id: String, text: String?, ts: Long)

    @Query("DELETE FROM journal_entries WHERE id = :id")
    suspend fun hardDelete(id: String)

    @Query("SELECT * FROM journal_entries WHERE deletedAt IS NULL")
    suspend fun getLive(): List<JournalEntryEntity>

    @Transaction
    suspend fun settle(ts: Long): Int {
        var changedForSync = 0
        for (entry in getLive()) {
            val blank = entry.text.isBlank()
            when {
                entry.isNew && blank -> hardDelete(entry.id)
                entry.isNew -> {
                    commitNew(entry.id, ts)
                    changedForSync++
                }
                blank -> {
                    softDelete(entry.id, ts)
                    changedForSync++
                }
            }
        }
        return changedForSync
    }

    @Transaction
    suspend fun finishEdit(id: String, text: String, ts: Long): JournalEditOutcome {
        val entry = getById(id)?.takeIf { it.deletedAt == null } ?: return JournalEditOutcome.Discarded
        val blank = text.isBlank()
        return when {
            entry.isNew && blank -> {
                hardDelete(id)
                JournalEditOutcome.Discarded
            }
            entry.isNew -> {
                updateText(id, text, ts)
                commitNew(id, ts)
                JournalEditOutcome.Kept
            }
            blank -> {
                softDelete(id, ts)
                JournalEditOutcome.Deleted
            }
            else -> {
                if (text != entry.text) updateText(id, text, ts)
                JournalEditOutcome.Kept
            }
        }
    }

    @Transaction
    suspend fun continueFromDeleted(
        id: String,
        newId: String,
        ownerId: String?,
        epochDay: Long,
        minuteOfDay: Int,
        placedAt: Long,
        text: String,
        ts: Long,
    ): Boolean {
        getById(id)?.takeIf { it.deletedAt != null } ?: return false
        upsert(
            JournalEntryEntity(
                id = newId,
                ownerId = ownerId,
                epochDay = epochDay,
                minuteOfDay = minuteOfDay,
                text = text,
                placedAt = placedAt,
                isNew = true,
                updatedAt = ts,
            ),
        )
        return true
    }

    @Query("SELECT * FROM journal_entries WHERE syncedAt IS NULL AND isNew = 0 AND ownerId = :uid")
    suspend fun getPendingSync(uid: String): List<JournalEntryEntity>

    @Query("UPDATE journal_entries SET syncedAt = :ts WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markSynced(id: String, ts: Long, updatedAt: Long)

    @Query("DELETE FROM journal_entries WHERE deletedAt IS NOT NULL AND deletedAt < :threshold")
    suspend fun purgeOldTombstones(threshold: Long): Int

    @Query("SELECT DISTINCT ownerId FROM journal_entries WHERE ownerId IS NOT NULL LIMIT 1")
    suspend fun getCurrentOwnerId(): String?

    @Query("SELECT EXISTS(SELECT 1 FROM journal_entries WHERE ownerId IS NOT NULL AND ownerId != :uid)")
    suspend fun hasForeignEntries(uid: String): Boolean

    @Query("UPDATE journal_entries SET ownerId = :uid, syncedAt = NULL WHERE ownerId IS NULL")
    suspend fun adoptLocalEntries(uid: String)

    @Query("UPDATE journal_entries SET ownerId = :uid, syncedAt = NULL")
    suspend fun reassignAllEntries(uid: String)

    @Query("DELETE FROM journal_entries WHERE ownerId = :uid")
    suspend fun deleteByOwner(uid: String)
}
