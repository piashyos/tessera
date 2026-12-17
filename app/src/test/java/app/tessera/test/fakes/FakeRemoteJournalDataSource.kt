package app.tessera.test.fakes

import app.tessera.data.remote.RemoteJournalDataSource
import app.tessera.data.remote.RemoteJournalEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeRemoteJournalDataSource : RemoteJournalDataSource {
    private val store = MutableStateFlow<Map<String, Map<String, RemoteJournalEntry>>>(emptyMap())
    var failure: Throwable? = null
    var fetchCalls = 0
        private set
    var upsertCalls = 0
        private set

    fun stored(uid: String): Map<String, RemoteJournalEntry> = store.value[uid].orEmpty()

    fun seed(uid: String, entry: RemoteJournalEntry) {
        store.value = store.value + (uid to (stored(uid) + (entry.id to entry)))
    }

    override suspend fun fetchAll(uid: String): List<RemoteJournalEntry> {
        fetchCalls++
        failure?.let { throw it }
        return stored(uid).values.toList()
    }

    override suspend fun upsertAll(uid: String, entries: List<RemoteJournalEntry>) {
        upsertCalls++
        failure?.let { throw it }
        entries.forEach { seed(uid, it) }
    }

    override fun observeEntries(uid: String): Flow<List<RemoteJournalEntry>> =
        store.map { it[uid].orEmpty().values.toList() }

    override suspend fun deleteOlderTombstones(uid: String, threshold: Long): Int {
        failure?.let { throw it }
        val (stale, kept) = stored(uid).values.partition { it.deletedAt != null && it.deletedAt < threshold }
        store.value = store.value + (uid to kept.associateBy { it.id })
        return stale.size
    }
}
