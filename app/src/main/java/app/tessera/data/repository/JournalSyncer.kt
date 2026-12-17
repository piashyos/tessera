package app.tessera.data.repository

import android.util.Log
import app.tessera.core.util.Clock
import app.tessera.data.local.Transactor
import app.tessera.data.local.dao.JournalDao
import app.tessera.data.mapper.JournalEntryMapper
import app.tessera.data.remote.RemoteJournalDataSource
import app.tessera.data.remote.RemoteJournalEntry
import app.tessera.domain.model.UserId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

@Singleton
class JournalSyncer @Inject constructor(
    private val transactor: Transactor,
    private val journalDao: JournalDao,
    private val remote: RemoteJournalDataSource,
    private val clock: Clock,
) {
    suspend fun fetch(uid: UserId): List<RemoteJournalEntry> {
        val entries = remote.fetchAll(uid.value)
        Log.d(TAG, "Pulled ${entries.size} journal entr(ies) from Firestore")
        return entries
    }

    suspend fun push(uid: UserId) {
        val pending = journalDao.getPendingSync(uid.value)
            .filterNot { it.deletedAt == null && it.text.isBlank() }
        if (pending.isEmpty()) return
        Log.d(TAG, "Pushing ${pending.size} journal entr(ies) to Firestore")
        remote.upsertAll(uid.value, pending.map(JournalEntryMapper::toRemote))
        val now = clock.nowMs()
        pending.forEach { journalDao.markSynced(it.id, now, it.updatedAt) }
    }

    suspend fun merge(uid: UserId, entries: List<RemoteJournalEntry>) {
        transactor.transaction {
            val now = clock.nowMs()
            for (remoteEntry in entries) {
                val local = journalDao.getById(remoteEntry.id)
                if (local != null && local.updatedAt >= remoteEntry.updatedAt) continue
                val entity = JournalEntryMapper.toEntity(remoteEntry, ownerId = uid.value, syncedAt = now) ?: continue
                journalDao.upsert(entity)
            }
        }
    }

    suspend fun purgeTombstones(uid: UserId, threshold: Long) {
        journalDao.purgeOldTombstones(threshold)
        remote.deleteOlderTombstones(uid.value, threshold)
    }

    suspend fun purgeLocalTombstones(threshold: Long) {
        journalDao.purgeOldTombstones(threshold)
    }

    fun observe(uid: UserId, merge: suspend (List<RemoteJournalEntry>) -> Unit): Flow<Unit> =
        remote.observeEntries(uid.value)
            .onEach { entries ->
                Log.d(TAG, "Remote journal snapshot: ${entries.size} doc(s)")
                merge(entries)
            }
            .catch { error -> Log.w(TAG, "Journal snapshot listener stopped", error) }
            .map { }

    private companion object {
        const val TAG = "JournalSyncer"
    }
}
