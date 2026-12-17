package app.tessera.data.remote

import kotlinx.coroutines.flow.Flow

interface RemoteJournalDataSource {
    suspend fun fetchAll(uid: String): List<RemoteJournalEntry>
    suspend fun upsertAll(uid: String, entries: List<RemoteJournalEntry>)
    fun observeEntries(uid: String): Flow<List<RemoteJournalEntry>>
    suspend fun deleteOlderTombstones(uid: String, threshold: Long): Int
}
