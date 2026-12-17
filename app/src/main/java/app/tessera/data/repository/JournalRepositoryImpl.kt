package app.tessera.data.repository

import app.tessera.core.util.Clock
import app.tessera.data.local.dao.JournalDao
import app.tessera.data.local.entity.JournalEntryEntity
import app.tessera.data.mapper.JournalEntryMapper
import app.tessera.domain.model.JournalEditOutcome
import app.tessera.domain.model.JournalEntry
import app.tessera.domain.model.JournalEntryId
import app.tessera.domain.model.snapToJournalStep
import app.tessera.domain.repository.AuthRepository
import app.tessera.domain.repository.JournalRepository
import app.tessera.domain.repository.SyncScheduler
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class JournalRepositoryImpl @Inject constructor(
    private val journalDao: JournalDao,
    private val authRepository: AuthRepository,
    private val clock: Clock,
    private val syncScheduler: SyncScheduler,
) : JournalRepository {
    private val settleMutex = Mutex()

    @Volatile
    private var settled = false

    private suspend fun ensureSettled() {
        if (settled) return
        settleMutex.withLock {
            if (settled) return
            val changedForSync = journalDao.settle(clock.nowMs())
            settled = true
            if (changedForSync > 0) syncScheduler.requestSync()
        }
    }

    private fun List<JournalEntryEntity>.toDomain(): List<JournalEntry> = map(JournalEntryMapper::toDomain)

    override fun observeEntries(): Flow<List<JournalEntry>> =
        flow {
            ensureSettled()
            emitAll(journalDao.observeVisible().map { it.toDomain() }.distinctUntilChanged())
        }

    override fun observeDay(date: LocalDate): Flow<List<JournalEntry>> =
        flow {
            ensureSettled()
            emitAll(journalDao.observeDay(date.toEpochDay()).map { it.toDomain() }.distinctUntilChanged())
        }

    override suspend fun create(date: LocalDate, minuteOfDay: Int): JournalEntryId {
        ensureSettled()
        val now = clock.nowMs()
        val id = UUID.randomUUID().toString()
        journalDao.upsert(
            JournalEntryEntity(
                id = id,
                ownerId = authRepository.currentUser.value?.value,
                epochDay = date.toEpochDay(),
                minuteOfDay = snapToJournalStep(minuteOfDay),
                text = "",
                placedAt = now,
                isNew = true,
                updatedAt = now,
            ),
        )
        return JournalEntryId(id)
    }

    override suspend fun updateText(id: JournalEntryId, text: String) {
        ensureSettled()
        journalDao.updateText(id.value, text, clock.nowMs())
        val entry = journalDao.getById(id.value) ?: return
        if (!entry.isNew) syncScheduler.requestSync()
    }

    override suspend fun finishEdit(id: JournalEntryId, text: String): JournalEditOutcome {
        ensureSettled()
        val outcome = journalDao.finishEdit(id.value, text, clock.nowMs())
        val row = journalDao.getById(id.value)
        if (outcome != JournalEditOutcome.Discarded && row != null && row.syncedAt == null) {
            syncScheduler.requestSync()
        }
        return outcome
    }

    override suspend fun move(id: JournalEntryId, minuteOfDay: Int) {
        ensureSettled()
        val entry = journalDao.getById(id.value)?.takeIf { it.deletedAt == null } ?: return
        val minute = snapToJournalStep(minuteOfDay)
        if (minute == entry.minuteOfDay) return
        journalDao.place(entry.id, minute, clock.nowMs())
        if (!entry.isNew) syncScheduler.requestSync()
    }

    override suspend fun delete(id: JournalEntryId): JournalEditOutcome {
        ensureSettled()
        val entry = journalDao.getById(id.value)?.takeIf { it.deletedAt == null }
            ?: return JournalEditOutcome.Discarded
        if (entry.isNew) {
            journalDao.hardDelete(entry.id)
            return JournalEditOutcome.Discarded
        }
        journalDao.softDelete(entry.id, clock.nowMs())
        syncScheduler.requestSync()
        return JournalEditOutcome.Deleted
    }

    override suspend fun continueAfterRemoteDelete(
        id: JournalEntryId,
        date: LocalDate,
        minuteOfDay: Int,
        placedAt: Long,
        text: String,
    ): JournalEntryId? {
        ensureSettled()
        val newId = UUID.randomUUID().toString()
        val continued = journalDao.continueFromDeleted(
            id = id.value,
            newId = newId,
            ownerId = authRepository.currentUser.value?.value,
            epochDay = date.toEpochDay(),
            minuteOfDay = minuteOfDay,
            placedAt = placedAt,
            text = text,
            ts = clock.nowMs(),
        )
        return if (continued) JournalEntryId(newId) else null
    }

    override suspend fun restore(id: JournalEntryId, text: String?) {
        ensureSettled()
        if (journalDao.getById(id.value)?.deletedAt == null) return
        journalDao.restore(id.value, text, clock.nowMs())
        syncScheduler.requestSync()
    }
}
