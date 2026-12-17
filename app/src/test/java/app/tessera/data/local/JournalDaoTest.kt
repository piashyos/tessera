package app.tessera.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tessera.data.local.entity.JournalEntryEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JournalDaoTest {
    private lateinit var db: NotesDatabase

    private val dao get() = db.journalDao()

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

    private fun entry(
        id: String,
        epochDay: Long = 20_000,
        minute: Int = 540,
        text: String = "text $id",
        placedAt: Long = 1,
        isNew: Boolean = false,
        deletedAt: Long? = null,
        syncedAt: Long? = null,
        ownerId: String? = "u1",
        updatedAt: Long = 1,
    ) = JournalEntryEntity(id, ownerId, epochDay, minute, text, placedAt, isNew, updatedAt, deletedAt, syncedAt)

    @Test
    fun `a day is ordered by minute, then placedAt, then id`() = runTest {
        dao.upsert(entry("c", minute = 540, placedAt = 10))
        dao.upsert(entry("b", minute = 540, placedAt = 10))
        dao.upsert(entry("a", minute = 540, placedAt = 30))
        dao.upsert(entry("late", minute = 545, placedAt = 1))
        dao.upsert(entry("early", minute = 535, placedAt = 99))

        assertEquals(listOf("early", "b", "c", "a", "late"), dao.observeDay(20_000).first().map { it.id })
    }

    @Test
    fun `the whole list is newest day first and hides tombstones`() = runTest {
        dao.upsert(entry("old", epochDay = 19_990))
        dao.upsert(entry("new", epochDay = 20_005))
        dao.upsert(entry("gone", epochDay = 20_005, deletedAt = 5))

        assertEquals(listOf("new", "old"), dao.observeVisible().first().map { it.id })
        assertEquals(emptyList<String>(), dao.observeDay(20_005).first().filter { it.id == "gone" }.map { it.id })
    }

    @Test
    fun `soft delete makes a tombstone that waits for sync and restore brings the entry back unchanged`() = runTest {
        dao.upsert(entry("e", syncedAt = 3, updatedAt = 3))

        dao.softDelete("e", ts = 10)
        val tomb = dao.getById("e")!!
        assertEquals(10L, tomb.deletedAt)
        assertEquals(10L, tomb.updatedAt)
        assertNull(tomb.syncedAt)
        assertTrue(dao.observeVisible().first().isEmpty())

        dao.restore("e", text = null, ts = 20)
        val back = dao.getById("e")!!
        assertNull(back.deletedAt)
        assertEquals("text e", back.text)
        assertEquals(540, back.minuteOfDay)
        assertEquals(20L, back.updatedAt)
        assertNull(back.syncedAt)
    }

    @Test
    fun `markSynced is ignored when the entry changed after it was read`() = runTest {
        dao.upsert(entry("e", updatedAt = 5))

        dao.markSynced("e", ts = 100, updatedAt = 4)
        assertNull(dao.getById("e")!!.syncedAt)

        dao.markSynced("e", ts = 100, updatedAt = 5)
        assertEquals(100L, dao.getById("e")!!.syncedAt)
    }

    @Test
    fun `pending sync skips new entries, synced ones and other owners`() = runTest {
        dao.upsert(entry("pending"))
        dao.upsert(entry("new", isNew = true))
        dao.upsert(entry("synced", syncedAt = 5))
        dao.upsert(entry("foreign", ownerId = "u2"))
        dao.upsert(entry("guest", ownerId = null))

        assertEquals(listOf("pending"), dao.getPendingSync("u1").map { it.id })
    }

    @Test
    fun `settle drops empty new entries, turns new ones with text into pending regular ones and tombstones erased regular ones`() = runTest {
        dao.upsert(entry("emptyNew", text = "  \n", isNew = true))
        dao.upsert(entry("textNew", text = "kept", isNew = true, syncedAt = null))
        dao.upsert(entry("erased", text = "", syncedAt = 4, updatedAt = 4))
        dao.upsert(entry("regular", text = "fine", syncedAt = 4, updatedAt = 4))

        assertEquals(2, dao.settle(ts = 50))

        assertNull(dao.getById("emptyNew"))
        val text = dao.getById("textNew")!!
        assertFalse(text.isNew)
        assertNull(text.syncedAt)
        assertEquals(50L, text.updatedAt)
        val erased = dao.getById("erased")!!
        assertEquals(50L, erased.deletedAt)
        assertNull(erased.syncedAt)
        val regular = dao.getById("regular")!!
        assertNull(regular.deletedAt)
        assertEquals(4L, regular.syncedAt)
        assertNotNull(regular)
    }

    @Test
    fun `settle treats any unicode whitespace as empty`() = runTest {
        dao.upsert(entry("nbsp", text = "\u00A0\u3000", syncedAt = 4, updatedAt = 4))
        dao.upsert(entry("newNbsp", text = "\u2007", isNew = true))

        assertEquals(1, dao.settle(ts = 50))

        assertEquals(50L, dao.getById("nbsp")!!.deletedAt)
        assertNull(dao.getById("newNbsp"))
    }

    @Test
    fun `finishEdit decides by the given text in one call`() = runTest {
        dao.upsert(entry("n", text = "", isNew = true))
        dao.upsert(entry("r", text = "old", syncedAt = 4, updatedAt = 4))

        assertEquals(app.tessera.domain.model.JournalEditOutcome.Kept, dao.finishEdit("n", "fresh", ts = 10))
        assertEquals("fresh", dao.getById("n")!!.text)
        assertFalse(dao.getById("n")!!.isNew)

        assertEquals(app.tessera.domain.model.JournalEditOutcome.Deleted, dao.finishEdit("r", "  ", ts = 11))
        assertEquals(11L, dao.getById("r")!!.deletedAt)
        assertEquals("old", dao.getById("r")!!.text)

        assertEquals(app.tessera.domain.model.JournalEditOutcome.Discarded, dao.finishEdit("missing", "x", ts = 12))
    }

    @Test
    fun `account queries cover the journal`() = runTest {
        dao.upsert(entry("mine", ownerId = "u1"))
        dao.upsert(entry("guest", ownerId = null, syncedAt = 3))

        assertFalse(dao.hasForeignEntries("u1"))
        assertTrue(dao.hasForeignEntries("u2"))
        assertEquals("u1", dao.getCurrentOwnerId())

        dao.adoptLocalEntries("u2")
        assertEquals("u2", dao.getById("guest")!!.ownerId)
        assertNull(dao.getById("guest")!!.syncedAt)
        assertEquals("u1", dao.getById("mine")!!.ownerId)

        dao.reassignAllEntries("u3")
        assertEquals(setOf("u3"), dao.getAll().map { it.ownerId }.toSet())

        dao.deleteByOwner("u3")
        assertTrue(dao.getAll().isEmpty())
    }

    @Test
    fun `old tombstones are purged and fresh ones stay`() = runTest {
        dao.upsert(entry("old", deletedAt = 5))
        dao.upsert(entry("fresh", deletedAt = 50))
        dao.upsert(entry("live"))

        assertEquals(1, dao.purgeOldTombstones(threshold = 10))

        assertEquals(setOf("fresh", "live"), dao.getAll().map { it.id }.toSet())
    }
}
