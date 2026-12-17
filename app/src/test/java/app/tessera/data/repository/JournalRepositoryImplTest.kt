package app.tessera.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import app.tessera.core.util.Clock
import app.tessera.data.local.NotesDatabase
import app.tessera.data.local.entity.JournalEntryEntity
import app.tessera.domain.model.JournalEditOutcome
import app.tessera.domain.model.JournalEntryId
import app.tessera.domain.model.UserId
import app.tessera.domain.repository.SyncScheduler
import app.tessera.sync.SyncWorker
import app.tessera.sync.WorkManagerSyncScheduler
import app.tessera.test.fakes.FakeAuthRepository
import java.time.LocalDate
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JournalRepositoryImplTest {
    private lateinit var db: NotesDatabase
    private val auth = FakeAuthRepository(UserId("u1"))
    private var syncRequests = 0
    private var now = 1_000L
    private val day = LocalDate.of(2026, 12, 14)

    private val clock = object : Clock {
        override fun nowMs() = ++now
    }
    private val scheduler = object : SyncScheduler {
        override fun requestSync() {
            syncRequests++
        }
    }

    private fun repo(scheduler: SyncScheduler = this.scheduler) =
        JournalRepositoryImpl(db.journalDao(), auth, clock, scheduler)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            NotesDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `a created entry is new, owned by the account, snapped to five minutes and not synced`() = runTest {
        val repository = repo()

        val id = repository.create(day, 577)

        val row = db.journalDao().getById(id.value)!!
        assertTrue(row.isNew)
        assertEquals("u1", row.ownerId)
        assertEquals(575, row.minuteOfDay)
        assertEquals(day.toEpochDay(), row.epochDay)
        assertEquals("", row.text)
        assertEquals(0, syncRequests)
        assertEquals(listOf(id), repository.observeDay(day).first().map { it.id })
    }

    @Test
    fun `a guest entry has no owner`() = runTest {
        auth.setUser(null)

        val id = repo().create(day, 600)

        assertNull(db.journalDao().getById(id.value)!!.ownerId)
    }

    @Test
    fun `typed text of a new entry reaches Room at once and stays out of sync (R45, R78)`() = runTest {
        val repository = repo()
        val id = repository.create(day, 600)

        repository.updateText(id, "по")
        repository.updateText(id, "полёт")

        assertEquals("полёт", db.journalDao().getById(id.value)!!.text)
        assertEquals(0, syncRequests)
        assertTrue(db.journalDao().getPendingSync("u1").isEmpty())
    }

    @Test
    fun `finishing a new entry with text makes it regular and asks for sync (R78)`() = runTest {
        val repository = repo()
        val id = repository.create(day, 600)
        repository.updateText(id, "text")

        val outcome = repository.finishEdit(id, "text")

        assertEquals(JournalEditOutcome.Kept, outcome)
        val row = db.journalDao().getById(id.value)!!
        assertFalse(row.isNew)
        assertNull(row.syncedAt)
        assertEquals(listOf(id.value), db.journalDao().getPendingSync("u1").map { it.id })
        assertEquals(1, syncRequests)
    }

    @Test
    fun `finishing a new entry with only spaces removes it without a trace (R49)`() = runTest {
        val repository = repo()
        val id = repository.create(day, 600)
        repository.updateText(id, "  \n ")

        val outcome = repository.finishEdit(id, "  \n ")

        assertEquals(JournalEditOutcome.Discarded, outcome)
        assertNull(db.journalDao().getById(id.value))
        assertEquals(0, syncRequests)
        assertTrue(repository.observeEntries().first().isEmpty())
    }

    @Test
    fun `deleting a new entry removes it silently`() = runTest {
        val repository = repo()
        val id = repository.create(day, 600)

        assertEquals(JournalEditOutcome.Discarded, repository.delete(id))

        assertNull(db.journalDao().getById(id.value))
        assertEquals(0, syncRequests)
    }

    @Test
    fun `erasing the text of a regular entry deletes it as a tombstone and restore brings it back (R48)`() = runTest {
        val repository = repo()
        val id = repository.create(day, 600)
        repository.updateText(id, "text")
        repository.finishEdit(id, "text")
        syncRequests = 0

        repository.updateText(id, "")
        val outcome = repository.finishEdit(id, "")

        assertEquals(JournalEditOutcome.Deleted, outcome)
        assertTrue(db.journalDao().getById(id.value)!!.deletedAt != null)
        assertTrue(repository.observeEntries().first().isEmpty())

        repository.restore(id, text = "text")
        val back = repository.observeDay(day).first().single()
        assertEquals("text", back.text)
        assertEquals(600, back.minuteOfDay)
        assertTrue(syncRequests >= 2)
    }

    @Test
    fun `delete of a regular entry is a tombstone, restore returns text and time unchanged (R48)`() = runTest {
        val repository = repo()
        val id = repository.create(day, 600)
        repository.updateText(id, "keep me")
        repository.finishEdit(id, "keep me")

        assertEquals(JournalEditOutcome.Deleted, repository.delete(id))
        assertTrue(repository.observeDay(day).first().isEmpty())

        repository.restore(id)
        val back = repository.observeDay(day).first().single()
        assertEquals("keep me", back.text)
        assertEquals(600, back.minuteOfDay)
        assertEquals(day, back.date)
    }

    @Test
    fun `editing a regular entry asks for sync on every save`() = runTest {
        val repository = repo()
        val id = repository.create(day, 600)
        repository.updateText(id, "a")
        repository.finishEdit(id, "a")
        syncRequests = 0

        repository.updateText(id, "ab")

        assertEquals(1, syncRequests)
        assertNull(db.journalDao().getById(id.value)!!.syncedAt)
    }

    @Test
    fun `moving gives the entry a new placedAt, so it stands last in its new step (R35)`() = runTest {
        val repository = repo()
        val first = repository.create(day, 600).also { repository.updateText(it, "first"); repository.finishEdit(it, "first") }
        val second = repository.create(day, 605).also { repository.updateText(it, "second"); repository.finishEdit(it, "second") }

        repository.move(first, 605)

        assertEquals(listOf(second, first), repository.observeDay(day).first().map { it.id })
        assertEquals(605, db.journalDao().getById(first.value)!!.minuteOfDay)
    }

    @Test
    fun `moving to the same step or past the end of the day is snapped, and same step changes nothing`() = runTest {
        val repository = repo()
        val id = repository.create(day, 600).also { repository.updateText(it, "x"); repository.finishEdit(it, "x") }
        val before = db.journalDao().getById(id.value)!!

        repository.move(id, 603)
        assertEquals(before, db.journalDao().getById(id.value))

        repository.move(id, 2000)
        assertEquals(1435, db.journalDao().getById(id.value)!!.minuteOfDay)
        repository.move(id, -50)
        assertEquals(0, db.journalDao().getById(id.value)!!.minuteOfDay)
    }

    @Test
    fun `moving a deleted entry changes nothing, it stays deleted with the same time and version (R99)`() = runTest {
        val repository = repo()
        val id = repository.create(day, 600)
        repository.finishEdit(id, "to be deleted")
        repository.delete(id)
        val before = db.journalDao().getById(id.value)!!
        assertTrue(before.deletedAt != null)
        syncRequests = 0

        repository.move(id, 700)

        val after = db.journalDao().getById(id.value)!!
        assertEquals(before, after)
        assertEquals(before.deletedAt, after.deletedAt)
        assertEquals(600, after.minuteOfDay)
        assertEquals(before.updatedAt, after.updatedAt)
        assertEquals(before.placedAt, after.placedAt)
        assertEquals(0, syncRequests)
        assertTrue(repository.observeDay(day).first().isEmpty())
    }

    @Test
    fun `a future time of today is stored as is (R43)`() = runTest {
        val id = repo().create(day, 1435)

        assertEquals(1435, db.journalDao().getById(id.value)!!.minuteOfDay)
    }

    @Test
    fun `at process start empty new entries vanish and new ones with text become pending regular ones, before the first read (R49, R78)`() = runTest {
        val dao = db.journalDao()
        dao.upsert(JournalEntryEntity("empty", "u1", day.toEpochDay(), 600, "", 1, true, 1))
        dao.upsert(JournalEntryEntity("typed", "u1", day.toEpochDay(), 605, "typed before kill", 1, true, 1))

        val restarted = repo()
        val visible = restarted.observeEntries().first()

        assertEquals(listOf("typed"), visible.map { it.id.value })
        assertFalse(visible.single().isNew)
        assertNull(dao.getById("empty"))
        assertEquals(listOf("typed"), dao.getPendingSync("u1").map { it.id })
        assertEquals(1, syncRequests)
    }

    @Test
    fun `at process start nothing asks for sync when settling changed nothing for it`() = runTest {
        val dao = db.journalDao()
        dao.upsert(JournalEntryEntity("empty", "u1", day.toEpochDay(), 600, " ", 1, true, 1))
        dao.upsert(JournalEntryEntity("fine", "u1", day.toEpochDay(), 605, "fine", 1, false, 1, null, 1))

        repo().observeEntries().first()

        assertEquals(0, syncRequests)
    }

    @Test
    fun `a regular entry erased to a no-break space and killed becomes a tombstone at process start and asks for sync`() = runTest {
        val dao = db.journalDao()
        dao.upsert(JournalEntryEntity("erased", "u1", day.toEpochDay(), 600, "\u00A0", 1, false, 1, null, 1))

        val visible = repo().observeEntries().first()

        assertTrue(visible.isEmpty())
        assertTrue(dao.getById("erased")!!.deletedAt != null)
        assertEquals(1, syncRequests)
    }

    @Test
    fun `done with text that never reached Room through updateText keeps the entry with that text`() = runTest {
        val repository = repo()
        val id = repository.create(day, 600)

        val outcome = repository.finishEdit(id, "Купить хлеб")

        assertEquals(JournalEditOutcome.Kept, outcome)
        val row = db.journalDao().getById(id.value)!!
        assertEquals("Купить хлеб", row.text)
        assertFalse(row.isNew)
        assertEquals(1, syncRequests)
    }

    @Test
    fun `done with an empty field on a new entry discards it even if Room still holds old text`() = runTest {
        val repository = repo()
        val id = repository.create(day, 600)
        repository.updateText(id, "typed")

        assertEquals(JournalEditOutcome.Discarded, repository.finishEdit(id, "  "))

        assertNull(db.journalDao().getById(id.value))
    }

    @Test
    fun `done with changed text on a regular entry saves it and asks for sync, unchanged text asks for nothing`() = runTest {
        val repository = repo()
        val id = repository.create(day, 600)
        repository.finishEdit(id, "v1")
        db.journalDao().markSynced(id.value, 5, db.journalDao().getById(id.value)!!.updatedAt)
        syncRequests = 0

        assertEquals(JournalEditOutcome.Kept, repository.finishEdit(id, "v1"))
        assertEquals(0, syncRequests)

        assertEquals(JournalEditOutcome.Kept, repository.finishEdit(id, "v2"))
        assertEquals("v2", db.journalDao().getById(id.value)!!.text)
        assertEquals(1, syncRequests)
    }

    @Test
    fun `day flow does not repeat equal lists when only sync bookkeeping changes`() = runTest {
        val repository = repo()
        val id = repository.create(day, 600)
        repository.finishEdit(id, "x")

        repository.observeDay(day).test {
            awaitItem()
            db.journalDao().markSynced(id.value, 99, db.journalDao().getById(id.value)!!.updatedAt)
            withContext(Dispatchers.Default) { delay(500) }
            expectNoEvents()
        }
    }

    @Test
    fun `settling happens once, so an entry created later is not settled away`() = runTest {
        val repository = repo()
        repository.observeEntries().first()

        val id = repository.create(day, 600)
        repository.observeEntries().first()

        assertTrue(db.journalDao().getById(id.value)!!.isNew)
    }

    @Test
    fun `day and minute do not move when the device time zone changes (R68)`() = runTest {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Moscow"))
            val repository = repo()
            val id = repository.create(LocalDate.of(2026, 12, 14), 575)
            repository.updateText(id, "в Москве")
            repository.finishEdit(id, "в Москве")

            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            val entry = repo().observeEntries().first().single()

            assertEquals(LocalDate.of(2026, 12, 14), entry.date)
            assertEquals(575, entry.minuteOfDay)
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun `a save queues the sync work with a network condition, which then waits for the network (R83)`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val workManager = WorkManager.getInstance(context)
        val repository = repo(WorkManagerSyncScheduler(workManager, auth))
        val id = repository.create(day, 600)
        repository.updateText(id, "offline")

        repository.finishEdit(id, "offline")

        val infos = workManager.getWorkInfosForUniqueWork(SyncWorker.UNIQUE_NAME).get()
        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.ENQUEUED, infos.single().state)
        assertEquals(androidx.work.NetworkType.CONNECTED, infos.single().constraints.requiredNetworkType)
    }

    @Test
    fun `a continued entry keeps the text saved while typing and becomes a regular pending one at restart`() = runTest {
        val dao = db.journalDao()
        dao.upsert(JournalEntryEntity("x", "u1", day.toEpochDay(), 600, "old", 7, false, 1, deletedAt = 50))
        val repository = repo()

        val continued = repository.continueAfterRemoteDelete(JournalEntryId("x"), day, 600, 7L, "ab")!!
        repository.updateText(continued, "abc")
        val stored = dao.getById(continued.value)!!

        assertTrue(stored.isNew)
        assertEquals(600, stored.minuteOfDay)
        assertEquals(7L, stored.placedAt)
        assertEquals("abc", stored.text)

        val restarted = repo()
        val visible = restarted.observeEntries().first()

        assertEquals(listOf(continued.value), visible.map { it.id.value })
        assertFalse(visible.single().isNew)
        assertEquals("abc", visible.single().text)
        assertTrue(continued.value in dao.getPendingSync("u1").map { it.id })
        assertTrue(dao.getById("x")!!.deletedAt != null)
    }

    @Test
    fun `no copy is made for a row without a deletion mark or for a missing row`() = runTest {
        val dao = db.journalDao()
        dao.upsert(JournalEntryEntity("live", "u1", day.toEpochDay(), 600, "t", 7, false, 1))
        val repository = repo()

        assertNull(repository.continueAfterRemoteDelete(JournalEntryId("live"), day, 600, 7L, "t"))
        assertNull(repository.continueAfterRemoteDelete(JournalEntryId("gone"), day, 600, 7L, "t"))
        assertEquals(1, dao.getById("live")?.let { 1 } ?: 0)
        assertEquals(listOf("live"), repository.observeEntries().first().map { it.id.value })
    }
}
