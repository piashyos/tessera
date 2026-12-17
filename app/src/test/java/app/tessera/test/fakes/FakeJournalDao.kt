package app.tessera.test.fakes

import app.tessera.data.local.dao.JournalDao
import app.tessera.data.local.entity.JournalEntryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeJournalDao : JournalDao {
    private val rows = MutableStateFlow<Map<String, JournalEntryEntity>>(emptyMap())

    private fun change(id: String, transform: (JournalEntryEntity) -> JournalEntryEntity) {
        rows.value[id]?.let { rows.value = rows.value + (id to transform(it)) }
    }

    private val order = compareBy<JournalEntryEntity>({ it.minuteOfDay }, { it.placedAt }, { it.id })

    override fun observeVisible(): Flow<List<JournalEntryEntity>> =
        rows.map { all ->
            all.values.filter { it.deletedAt == null }
                .sortedWith(compareByDescending<JournalEntryEntity> { it.epochDay }.then(order))
        }

    override fun observeDay(epochDay: Long): Flow<List<JournalEntryEntity>> =
        rows.map { all -> all.values.filter { it.deletedAt == null && it.epochDay == epochDay }.sortedWith(order) }

    override suspend fun getById(id: String): JournalEntryEntity? = rows.value[id]

    override suspend fun getAll(): List<JournalEntryEntity> = rows.value.values.toList()

    override suspend fun upsert(entry: JournalEntryEntity) {
        rows.value = rows.value + (entry.id to entry)
    }

    override suspend fun updateText(id: String, text: String, ts: Long) =
        change(id) { if (it.deletedAt == null) it.copy(text = text, updatedAt = ts, syncedAt = null) else it }

    override suspend fun commitNew(id: String, ts: Long) =
        change(id) { if (it.isNew) it.copy(isNew = false, updatedAt = ts, syncedAt = null) else it }

    override suspend fun place(id: String, minuteOfDay: Int, ts: Long) =
        change(id) {
            if (it.deletedAt == null) it.copy(minuteOfDay = minuteOfDay, placedAt = ts, updatedAt = ts, syncedAt = null) else it
        }

    override suspend fun softDelete(id: String, ts: Long) =
        change(id) { it.copy(deletedAt = ts, updatedAt = ts, syncedAt = null) }

    override suspend fun restore(id: String, text: String?, ts: Long) =
        change(id) { it.copy(deletedAt = null, text = text ?: it.text, updatedAt = ts, syncedAt = null) }

    override suspend fun hardDelete(id: String) {
        rows.value = rows.value - id
    }

    override suspend fun getLive(): List<JournalEntryEntity> = rows.value.values.filter { it.deletedAt == null }

    override suspend fun getPendingSync(uid: String): List<JournalEntryEntity> =
        rows.value.values.filter { it.syncedAt == null && !it.isNew && it.ownerId == uid }

    override suspend fun markSynced(id: String, ts: Long, updatedAt: Long) =
        change(id) { if (it.updatedAt == updatedAt) it.copy(syncedAt = ts) else it }

    override suspend fun purgeOldTombstones(threshold: Long): Int {
        val stale = rows.value.filterValues { it.deletedAt != null && it.deletedAt < threshold }
        rows.value = rows.value - stale.keys
        return stale.size
    }

    override suspend fun getCurrentOwnerId(): String? = rows.value.values.firstNotNullOfOrNull { it.ownerId }

    override suspend fun hasForeignEntries(uid: String): Boolean =
        rows.value.values.any { it.ownerId != null && it.ownerId != uid }

    override suspend fun adoptLocalEntries(uid: String) {
        rows.value = rows.value.mapValues { (_, e) -> if (e.ownerId == null) e.copy(ownerId = uid, syncedAt = null) else e }
    }

    override suspend fun reassignAllEntries(uid: String) {
        rows.value = rows.value.mapValues { (_, e) -> e.copy(ownerId = uid, syncedAt = null) }
    }

    override suspend fun deleteByOwner(uid: String) {
        rows.value = rows.value.filterValues { it.ownerId != uid }
    }
}
