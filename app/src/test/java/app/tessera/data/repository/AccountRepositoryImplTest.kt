package app.tessera.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tessera.data.local.NotesDatabase
import app.tessera.data.local.entity.FolderEntity
import app.tessera.data.local.entity.JournalEntryEntity
import app.tessera.data.local.entity.NoteEntity
import app.tessera.domain.model.UserId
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
class AccountRepositoryImplTest {
    private lateinit var db: NotesDatabase
    private lateinit var repo: AccountRepositoryImpl

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            NotesDatabase::class.java,
        ).allowMainThreadQueries().build()
        repo = AccountRepositoryImpl(db.noteDao(), db.journalDao(), db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entry(id: String, ownerId: String?, syncedAt: Long? = 5) =
        JournalEntryEntity(id, ownerId, 20_000, 540, "text $id", 1, false, 1, null, syncedAt)

    private fun note(id: String, ownerId: String?) =
        NoteEntity(
            id = id,
            title = "t",
            content = "c",
            isPinned = false,
            createdAt = 1,
            updatedAt = 1,
            deletedAt = null,
            syncedAt = 1,
            ownerId = ownerId,
        )

    @Test
    fun `clearLocalData empties the journal together with notes and folders (R89)`() = runTest {
        db.noteDao().upsert(note("n1", "u1"))
        db.folderDao().upsert(FolderEntity(id = "f1", name = "Work", createdAt = 1))
        db.journalDao().upsert(entry("j1", "u1"))

        repo.clearLocalData()

        assertTrue(db.journalDao().getAll().isEmpty())
        assertNull(db.noteDao().getById("n1"))
    }

    @Test
    fun `journal entries of another account count as foreign data, unowned and own ones do not`() = runTest {
        db.journalDao().upsert(entry("guest", null))
        db.journalDao().upsert(entry("mine", "u1"))
        assertFalse(repo.hasForeignData(UserId("u1")))

        db.journalDao().upsert(entry("theirs", "u2"))
        assertTrue(repo.hasForeignData(UserId("u1")))
    }

    @Test
    fun `a journal without notes still names its owner`() = runTest {
        assertNull(repo.currentOwnerId())

        db.journalDao().upsert(entry("j", "u2"))

        assertEquals(UserId("u2"), repo.currentOwnerId())
    }

    @Test
    fun `adopt gives unowned journal entries to the new account and queues them, leaving other owners alone`() = runTest {
        db.journalDao().upsert(entry("guest", null))
        db.journalDao().upsert(entry("theirs", "u2"))

        repo.adoptLocalNotes(UserId("u1"))

        assertEquals("u1", db.journalDao().getById("guest")!!.ownerId)
        assertNull(db.journalDao().getById("guest")!!.syncedAt)
        assertEquals("u2", db.journalDao().getById("theirs")!!.ownerId)
        assertEquals(5L, db.journalDao().getById("theirs")!!.syncedAt)
    }

    @Test
    fun `move reassigns every journal entry to the new account and queues it`() = runTest {
        db.journalDao().upsert(entry("a", "u2"))
        db.journalDao().upsert(entry("b", null))

        repo.moveAllNotesTo(UserId("u1"))

        assertEquals(setOf("u1"), db.journalDao().getAll().map { it.ownerId }.toSet())
        assertEquals(setOf("a", "b"), db.journalDao().getPendingSync("u1").map { it.id }.toSet())
    }

    @Test
    fun `delete removes the journal of that owner only`() = runTest {
        db.journalDao().upsert(entry("old", "u2"))
        db.journalDao().upsert(entry("guest", null))

        repo.deleteNotesOwnedBy(UserId("u2"))

        assertEquals(listOf("guest"), db.journalDao().getAll().map { it.id })
    }
}
