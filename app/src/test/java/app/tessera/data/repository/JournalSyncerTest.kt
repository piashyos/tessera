package app.tessera.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tessera.core.util.Clock
import app.tessera.data.local.NotesDatabase
import app.tessera.data.local.RoomTransactor
import app.tessera.data.local.entity.JournalEntryEntity
import app.tessera.data.remote.RemoteJournalEntry
import app.tessera.domain.model.JournalEntryId
import app.tessera.domain.model.UserId
import app.tessera.domain.repository.SyncScheduler
import app.tessera.test.fakes.FakeAuthRepository
import app.tessera.test.fakes.FakeRemoteJournalDataSource
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JournalSyncerTest {
    private val uid = UserId("u1")
    private val day = LocalDate.of(2026, 12, 14)
    private val time = AtomicLong(1_000)
    private val clock = object : Clock {
        override fun nowMs() = time.incrementAndGet()
    }
    private val cloud = FakeRemoteJournalDataSource()
    private val devices = mutableListOf<Device>()

    private inner class Device {
        val db: NotesDatabase = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            NotesDatabase::class.java,
        ).allowMainThreadQueries().build()
        val repo = JournalRepositoryImpl(
            db.journalDao(),
            FakeAuthRepository(uid),
            clock,
            object : SyncScheduler {
                override fun requestSync() = Unit
            },
        )
        val syncer = JournalSyncer(RoomTransactor(db), db.journalDao(), cloud, clock)

        init {
            devices += this
        }

        suspend fun write(minute: Int, text: String): JournalEntryId {
            val id = repo.create(day, minute)
            repo.updateText(id, text)
            repo.finishEdit(id, text)
            return id
        }

        suspend fun sync() {
            syncer.merge(uid, syncer.fetch(uid))
            syncer.push(uid)
        }

        suspend fun entries() = repo.observeEntries().first()
    }

    @After
    fun tearDown() {
        devices.forEach { it.db.close() }
    }

    @Test
    fun `an entry written on A shows up on B with the same day, time and text (R63)`() = runTest {
        val a = Device()
        val b = Device()
        val id = a.write(575, "09:35 на устройстве A")

        a.sync()
        b.sync()

        val entry = b.entries().single()
        assertEquals(id, entry.id)
        assertEquals(day, entry.date)
        assertEquals(575, entry.minuteOfDay)
        assertEquals("09:35 на устройстве A", entry.text)
        assertEquals("u1", b.db.journalDao().getById(id.value)!!.ownerId)
        assertTrue(b.db.journalDao().getPendingSync("u1").isEmpty())
    }

    @Test
    fun `a snapshot of the cloud lands on B without a restart (R63)`() = runTest {
        val a = Device()
        val b = Device()
        a.write(575, "live")
        a.sync()

        b.syncer.merge(uid, cloud.fetchAll("u1"))

        assertEquals(listOf("live"), b.entries().map { it.text })
    }

    @Test
    fun `offline edits of two different entries survive on both devices (R64)`() = runTest {
        val a = Device()
        val b = Device()
        val first = a.write(540, "one")
        val second = a.write(545, "two")
        a.sync()
        b.sync()

        a.repo.updateText(first, "one edited on A")
        b.repo.updateText(second, "two edited on B")
        a.sync()
        b.sync()
        a.sync()

        for (device in listOf(a, b)) {
            assertEquals(
                mapOf("one edited on A" to 540, "two edited on B" to 545),
                device.entries().associate { it.text to it.minuteOfDay },
            )
        }
    }

    @Test
    fun `the later edit of one entry wins as a whole, text and time together (R65)`() = runTest {
        val a = Device()
        val b = Device()
        val id = a.write(540, "original")
        a.sync()
        b.sync()

        a.repo.updateText(id, "A text")
        b.repo.updateText(id, "B text")
        b.repo.move(id, 600)
        a.sync()
        b.sync()
        a.sync()

        for (device in listOf(a, b)) {
            val entry = device.entries().single()
            assertEquals("B text", entry.text)
            assertEquals(600, entry.minuteOfDay)
        }
    }

    @Test
    fun `entries of one step keep their order on the second device after a move (R35)`() = runTest {
        val a = Device()
        val b = Device()
        val first = a.write(540, "A")
        val second = a.write(545, "B")
        a.repo.move(second, 540)

        a.sync()
        b.sync()

        assertEquals(listOf(first, second), b.repo.observeDay(day).first().map { it.id })
        assertEquals(listOf(first, second), a.repo.observeDay(day).first().map { it.id })
    }

    @Test
    fun `a later text-only edit wins over an earlier move, time included (R65)`() = runTest {
        val a = Device()
        val b = Device()
        val id = a.write(540, "original")
        a.sync()
        b.sync()

        a.repo.move(id, 600)
        b.repo.updateText(id, "B text")
        a.sync()
        b.sync()
        a.sync()

        for (device in listOf(a, b)) {
            val entry = device.entries().single()
            assertEquals("B text", entry.text)
            assertEquals(540, entry.minuteOfDay)
        }
    }

    @Test
    fun `an unsynced edit older than a delete does not bring the entry back (R66)`() = runTest {
        val a = Device()
        val b = Device()
        val id = a.write(540, "doomed")
        a.sync()
        b.sync()

        b.repo.updateText(id, "stale edit on B")
        a.repo.delete(id)
        a.sync()
        b.sync()
        a.sync()

        assertTrue(a.entries().isEmpty())
        assertTrue(b.entries().isEmpty())
        assertTrue(cloud.stored("u1").getValue(id.value).deletedAt != null)
    }

    @Test
    fun `an older cloud copy never replaces a newer local edit`() = runTest {
        val a = Device()
        val id = a.write(540, "v1")
        a.sync()
        a.repo.updateText(id, "v2")

        a.syncer.merge(uid, cloud.fetchAll("u1"))

        assertEquals("v2", a.entries().single().text)
        a.sync()
        assertEquals("v2", cloud.stored("u1").getValue(id.value).text)
    }

    @Test
    fun `a delete on A removes the entry on B and a stale copy does not bring it back (R66)`() = runTest {
        val a = Device()
        val b = Device()
        val id = a.write(540, "short-lived")
        a.sync()
        b.sync()

        a.repo.delete(id)
        a.sync()
        b.sync()
        a.sync()
        b.sync()

        assertTrue(a.entries().isEmpty())
        assertTrue(b.entries().isEmpty())
        assertTrue(cloud.stored("u1").getValue(id.value).deletedAt != null)
    }

    @Test
    fun `new entries stay out of the cloud until the edit ends (R78)`() = runTest {
        val a = Device()
        val typing = a.repo.create(day, 540)
        a.repo.updateText(typing, "still typing")

        a.sync()
        assertTrue(cloud.stored("u1").isEmpty())

        a.repo.finishEdit(typing, "still typing")
        a.sync()
        assertEquals(setOf(typing.value), cloud.stored("u1").keys)
    }

    @Test
    fun `entries of another owner and of a guest are not pushed to this account`() = runTest {
        val a = Device()
        a.db.journalDao().upsert(JournalEntryEntity("foreign", "u2", day.toEpochDay(), 540, "x", 1, false, 1))
        a.db.journalDao().upsert(JournalEntryEntity("guest", null, day.toEpochDay(), 545, "y", 1, false, 1))

        a.sync()

        assertTrue(cloud.stored("u1").isEmpty())
    }

    @Test
    fun `a failing cloud makes the sync throw and keeps the entry pending`() = runTest {
        val a = Device()
        val id = a.write(540, "x")
        cloud.failure = IllegalStateException("PERMISSION_DENIED")

        val result = runCatching { a.sync() }

        assertTrue(result.isFailure)
        assertNull(a.db.journalDao().getById(id.value)!!.syncedAt)
    }

    @Test
    fun `a malformed cloud document is skipped and the rest merges`() = runTest {
        val a = Device()
        cloud.seed("u1", RemoteJournalEntry("bad", "garbage", 5, "x", 1, 1))
        cloud.seed("u1", RemoteJournalEntry("good", "2026-12-14", 540, "ok", 1, 1))

        a.sync()

        assertEquals(listOf("good"), a.entries().map { it.id.value })
    }

    @Test
    fun `old tombstones are purged locally and in the cloud`() = runTest {
        val a = Device()
        val id = a.write(540, "x")
        a.repo.delete(id)
        a.sync()

        a.syncer.purgeTombstones(uid, threshold = Long.MAX_VALUE)

        assertNull(a.db.journalDao().getById(id.value))
        assertTrue(cloud.stored("u1").isEmpty())
    }

    @Test
    fun `a deletion later than the last save on the other device deletes the entry there`() = runTest {
        val a = Device()
        val b = Device()
        val id = a.write(540, "x")
        a.sync()
        b.sync()
        b.repo.updateText(id, "saved on b")
        a.repo.delete(id)
        a.sync()

        b.sync()

        assertTrue(b.entries().isEmpty())
        assertTrue(b.db.journalDao().getById(id.value)!!.deletedAt != null)
    }

    @Test
    fun `a deletion earlier than the last save on the other device loses and the text goes back`() = runTest {
        val a = Device()
        val b = Device()
        val id = a.write(540, "x")
        a.sync()
        b.sync()
        a.repo.delete(id)
        b.repo.updateText(id, "saved on b")
        a.sync()

        b.sync()
        a.sync()

        assertEquals(listOf("saved on b"), b.entries().map { it.text })
        assertEquals(listOf("saved on b"), a.entries().map { it.text })
        assertEquals("saved on b", cloud.stored("u1").getValue(id.value).text)
    }

    @Test
    fun `a continued entry takes the place of the deleted one on the other device`() = runTest {
        val a = Device()
        val b = Device()
        val first = a.write(540, "first")
        a.write(540, "second")
        a.sync()
        b.sync()
        a.repo.delete(first)
        a.sync()
        b.syncer.merge(uid, b.syncer.fetch(uid))
        val continued = b.repo.continueAfterRemoteDelete(first, day, 540, b.db.journalDao().getById(first.value)!!.placedAt, "first, continued")!!
        b.repo.finishEdit(continued, "first, continued")
        b.sync()

        a.sync()

        assertEquals(listOf("first, continued", "second"), a.entries().map { it.text })
        assertEquals(listOf("first, continued", "second"), b.entries().map { it.text })
    }
}
