package app.tessera.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tessera.core.util.Clock
import app.tessera.data.local.NotesDatabase
import app.tessera.data.local.entity.FolderEntity
import app.tessera.data.local.entity.NoteEntity
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderPlacement
import app.tessera.domain.model.FolderSaveResult
import app.tessera.domain.model.NoteId
import app.tessera.domain.repository.SyncScheduler
import app.tessera.domain.usecase.ReorderFolderUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FolderRepositoryImplTest {
    private lateinit var db: NotesDatabase
    private lateinit var repo: FolderRepositoryImpl
    private var syncRequests = 0
    private var now = 1_000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            NotesDatabase::class.java,
        ).allowMainThreadQueries().build()
        repo = FolderRepositoryImpl(
            db.folderDao(),
            db.noteDao(),
            db.tagDao(),
            app.tessera.data.mapper.NoteMapper(),
            object : Clock { override fun nowMs() = ++now },
            object : SyncScheduler { override fun requestSync() { syncRequests++ } },
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun create(name: String, color: String? = null, icon: String? = null) =
        (repo.createFolder(name, color, icon) as FolderSaveResult.Saved).folder

    @Test
    fun `createFolder with a live name in any case is NameTaken and writes nothing`() = runTest {
        create("Work")

        assertEquals(FolderSaveResult.NameTaken, repo.createFolder("Work", null, null))
        assertEquals(FolderSaveResult.NameTaken, repo.createFolder("  wORK ", null, null))
        assertEquals(FolderSaveResult.NameTaken, repo.createSubfolder(FolderId("x"), "work", null, null))
        assertEquals(1, repo.observeFolders().first().size)
    }

    @Test
    fun `name check is case-insensitive for Cyrillic too`() = runTest {
        create("Работа")

        assertEquals(FolderSaveResult.NameTaken, repo.createFolder("работа", null, null))
    }

    @Test
    fun `updateFolder to another live folder's name is NameTaken and changes nothing`() = runTest {
        create("Work")
        val home = create("Home")

        val result = repo.updateFolder(home.id, "WORK", "red", "lucide:star")

        assertEquals(FolderSaveResult.NameTaken, result)
        val stored = db.folderDao().getById(home.id.value)!!
        assertEquals("Home", stored.name)
        assertNull(stored.color)
        assertNull(stored.icon)
    }

    @Test
    fun `tombstone name is free for create and update`() = runTest {
        val old = create("Work")
        repo.deleteFolder(old.id)
        val home = create("Home")

        assertTrue(repo.createFolder("Work", null, null) is FolderSaveResult.Saved)
        // `Work` is now live again; renaming Home onto the tombstone's name must also be allowed
        // once the live one is gone.
        val third = create("Third")
        repo.deleteFolder(third.id)
        assertTrue(repo.updateFolder(home.id, "Third", null, null) is FolderSaveResult.Saved)
    }

    @Test
    fun `recolouring one of two same-named live folders is Saved`() = runTest {
        db.folderDao().upsert(FolderEntity(id = "a", name = "Work", createdAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "b", name = "work", createdAt = 1L))

        val result = repo.updateFolder(FolderId("a"), "Work", "red", null)

        assertTrue(result is FolderSaveResult.Saved)
        assertEquals("red", db.folderDao().getById("a")!!.color)
        assertNull(db.folderDao().getById("b")!!.color)
    }

    @Test
    fun `case-only rename onto a live namesake is NameTaken`() = runTest {
        create("Work")
        val lower = create("home")

        val result = repo.updateFolder(lower.id, "Work", null, null)

        assertEquals(FolderSaveResult.NameTaken, result)
        assertEquals("home", db.folderDao().getById(lower.id.value)!!.name)
    }

    @Test
    fun `updateFolder on a tombstone is Invalid and writes nothing`() = runTest {
        val work = create("Work")
        repo.deleteFolder(work.id)
        val before = db.folderDao().getById(work.id.value)!!
        syncRequests = 0

        val result = repo.updateFolder(work.id, "Renamed", "red", null)

        assertEquals(FolderSaveResult.Invalid("folder not found"), result)
        assertEquals(before, db.folderDao().getById(work.id.value))
        assertEquals(0, syncRequests)
    }

    @Test
    fun `updateFolder on a missing id is Invalid`() = runTest {
        assertEquals(FolderSaveResult.Invalid("folder not found"), repo.updateFolder(FolderId("ghost"), "X", null, null))
    }

    @Test
    fun `two parallel createFolder of one name give one Saved and one NameTaken`() = runTest {
        val results = listOf(
            async(Dispatchers.Default) { repo.createFolder("X", null, null) },
            async(Dispatchers.Default) { repo.createFolder("X", null, null) },
        ).awaitAll()

        assertEquals(1, results.count { it is FolderSaveResult.Saved })
        assertEquals(1, results.count { it == FolderSaveResult.NameTaken })
        assertEquals(1, repo.observeFolders().first().size)
    }

    @Test
    fun `own name is kept, only case and appearance change`() = runTest {
        val work = create("Work")

        val result = repo.updateFolder(work.id, "WORK", "blue", "emoji:🏠")

        val saved = (result as FolderSaveResult.Saved).folder
        assertEquals("WORK", saved.name)
        assertEquals("blue", saved.color)
        assertEquals("emoji:🏠", saved.icon)
    }

    @Test
    fun `colour and icon are written and the folder waits for sync`() = runTest {
        val work = create("Work", color = "teal", icon = "lucide:book")
        db.folderDao().markSynced(work.id.value, 5_000L, db.folderDao().getById(work.id.value)!!.updatedAt)
        assertEquals(5_000L, db.folderDao().getById(work.id.value)!!.syncedAt)

        syncRequests = 0
        repo.updateFolder(work.id, "Work", "pink", null)

        val stored = db.folderDao().getById(work.id.value)!!
        assertEquals("pink", stored.color)
        assertNull(stored.icon)
        assertNull(stored.syncedAt)
        assertTrue(stored.updatedAt > 1_000L)
        assertEquals(1, syncRequests)
    }

    @Test
    fun `created folder carries colour and icon and is pending sync`() = runTest {
        val folder = create("Work", color = "teal", icon = "lucide:book")

        assertEquals("teal", folder.color)
        assertEquals("lucide:book", folder.icon)
        val stored = db.folderDao().getById(folder.id.value)!!
        assertNull(stored.syncedAt)
        assertEquals(1, syncRequests)
    }

    @Test
    fun `observeFolderAssignments maps notes to folders`() = runTest {
        val work = create("Work")
        repo.assignNote(NoteId("n1"), work.id)

        assertEquals(mapOf(NoteId("n1") to work.id), repo.observeFolderAssignments().first())
    }

    @Test
    fun `tree orders by position with the unpositioned tail alphabetical`() = runTest {
        db.folderDao().upsert(FolderEntity(id = "a", name = "Alpha", createdAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "b", name = "Beta", createdAt = 1L, position = 1.0))
        db.folderDao().upsert(FolderEntity(id = "c", name = "Cherry", createdAt = 1L, position = 0.0))
        db.folderDao().upsert(FolderEntity(id = "d", name = "Delta", createdAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "x", name = "Zed", parentId = "a", createdAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "y", name = "Yak", parentId = "a", createdAt = 1L, position = 5.0))
        db.folderDao().upsert(FolderEntity(id = "w", name = "Wolf", parentId = "a", createdAt = 1L))

        val tree = repo.observeFolderTree().first()

        assertEquals(listOf("c", "b", "a", "d"), tree.map { it.folder.id.value })
        assertEquals(listOf("y", "w", "x"), tree[2].children.map { it.id.value })
    }

    @Test
    fun `untouched level stays alphabetical`() = runTest {
        create("banana")
        create("Apple")
        create("cherry")

        assertEquals(listOf("Apple", "banana", "cherry"), repo.observeFolderTree().first().map { it.folder.name })
    }

    @Test
    fun `observeFolders stays alphabetical whatever the positions`() = runTest {
        db.folderDao().upsert(FolderEntity(id = "a", name = "Alpha", createdAt = 1L, position = 9.0))
        db.folderDao().upsert(FolderEntity(id = "b", name = "Beta", createdAt = 1L, position = 1.0))
        db.folderDao().upsert(FolderEntity(id = "c", name = "Cherry", createdAt = 1L, position = 5.0))

        assertEquals(listOf("Alpha", "Beta", "Cherry"), repo.observeFolders().first().map { it.name })
    }

    @Test
    fun `same names in different case order by id`() = runTest {
        db.folderDao().upsert(FolderEntity(id = "2", name = "work", createdAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "1", name = "Work", createdAt = 1L))

        assertEquals(listOf("1", "2"), repo.observeFolders().first().map { it.id.value })
    }

    @Test
    fun `placeFolder moves the folder and numbers the listed neighbours, all pending sync, one request`() = runTest {
        db.folderDao().upsert(FolderEntity(id = "r1", name = "R1", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "r2", name = "R2", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "t1", name = "T1", parentId = "r2", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "c", name = "C", parentId = "r1", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "other", name = "Other", parentId = "r2", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))
        syncRequests = 0

        repo.placeFolder(FolderId("c"), FolderId("r2"), mapOf(FolderId("t1") to 0.0, FolderId("c") to 1.0))

        val c = db.folderDao().getById("c")!!
        assertEquals("r2", c.parentId)
        assertEquals(1.0, c.position)
        assertNull(c.syncedAt)
        assertTrue(c.updatedAt > 1L)
        val t1 = db.folderDao().getById("t1")!!
        assertEquals("r2", t1.parentId)
        assertEquals(0.0, t1.position)
        assertNull(t1.syncedAt)
        assertTrue(t1.updatedAt > 1L)
        val other = db.folderDao().getById("other")!!
        assertNull(other.position)
        assertEquals(1L, other.updatedAt)
        assertEquals(1L, other.syncedAt)
        assertEquals(1, syncRequests)
    }

    @Test
    fun `placeFolder with only the moved folder writes one document`() = runTest {
        db.folderDao().upsert(FolderEntity(id = "a", name = "A", createdAt = 1L, updatedAt = 1L, syncedAt = 1L, position = 0.0))
        db.folderDao().upsert(FolderEntity(id = "b", name = "B", createdAt = 1L, updatedAt = 1L, syncedAt = 1L, position = 1.0))

        repo.placeFolder(FolderId("b"), null, mapOf(FolderId("b") to -1.0))

        assertEquals(listOf("b"), db.folderDao().getPendingSync().map { it.id })
        assertEquals(listOf("b", "a"), repo.observeFolderTree().first().map { it.folder.id.value })
    }

    @Test
    fun `placeFolder exposes no intermediate snapshots`() = runTest {
        db.folderDao().upsert(FolderEntity(id = "a", name = "A", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "b", name = "B", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "c", name = "C", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))
        val final = listOf<Double?>(0.0, 1.0, 2.0)
        val snapshots = async(Dispatchers.Default) {
            withTimeout(10_000) {
                repo.observeFolders()
                    .map { folders -> folders.map { it.position } }
                    .transformWhile { snapshot ->
                        emit(snapshot)
                        snapshot != final
                    }
                    .toList()
            }
        }

        repo.placeFolder(FolderId("c"), null, mapOf(FolderId("a") to 0.0, FolderId("b") to 1.0, FolderId("c") to 2.0))

        val seen = snapshots.await()
        assertEquals(final, seen.last())
        assertTrue(seen.all { snapshot -> snapshot.all { it == null } || snapshot == final })
    }

    @Test
    fun `placeFolder without the moved folder in positions is rejected and writes nothing`() = runTest {
        db.folderDao().upsert(FolderEntity(id = "a", name = "A", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))
        syncRequests = 0

        val failure = runCatching { repo.placeFolder(FolderId("a"), null, mapOf(FolderId("b") to 1.0)) }

        assertTrue(failure.exceptionOrNull() is IllegalArgumentException)
        assertEquals(0, syncRequests)
        assertEquals(1L, db.folderDao().getById("a")!!.syncedAt)
    }

    private suspend fun insertNote(id: String) = db.noteDao().upsert(
        NoteEntity(
            id = id,
            title = id,
            content = "",
            isPinned = false,
            createdAt = 1L,
            updatedAt = 1L,
            deletedAt = null,
            syncedAt = 1L,
            ownerId = null,
        ),
    )

    @Test
    fun `deleting a root lifts its live subfolders to the root and keeps their notes`() = runTest {
        db.folderDao().upsert(FolderEntity(id = "r", name = "Root", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))
        db.folderDao().upsert(
            FolderEntity(id = "c1", name = "Child1", parentId = "r", createdAt = 1L, updatedAt = 1L, syncedAt = 1L, position = 1.0),
        )
        db.folderDao().upsert(
            FolderEntity(id = "c2", name = "Child2", parentId = "r", createdAt = 1L, updatedAt = 1L, syncedAt = 1L, position = 2.0),
        )
        insertNote("n1")
        insertNote("n2")
        repo.assignNote(NoteId("n1"), FolderId("c1"))
        repo.assignNote(NoteId("n2"), FolderId("c2"))
        syncRequests = 0

        repo.deleteFolder(FolderId("r"))

        val root = db.folderDao().getById("r")!!
        val ts = root.deletedAt!!
        assertEquals(ts, root.updatedAt)
        assertNull(root.syncedAt)
        for (id in listOf("c1", "c2")) {
            val child = db.folderDao().getById(id)!!
            assertNull(child.parentId)
            assertNull(child.position)
            assertNull(child.deletedAt)
            assertNull(child.syncedAt)
            assertEquals(ts, child.updatedAt)
        }
        assertEquals(listOf("c1", "c2"), repo.observeFolderTree().first().map { it.folder.id.value })
        assertTrue(repo.observeFolderTree().first().all { it.children.isEmpty() })
        assertNull(db.noteDao().getById("n1")!!.deletedAt)
        assertNull(db.noteDao().getById("n2")!!.deletedAt)
        assertEquals(1, syncRequests)
    }

    @Test
    fun `deleting a root leaves other folders and already deleted subfolders alone`() = runTest {
        db.folderDao().upsert(FolderEntity(id = "r", name = "Root", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "o", name = "Other", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "oc", name = "OtherChild", parentId = "o", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))
        db.folderDao().upsert(
            FolderEntity(id = "dead", name = "Dead", parentId = "r", createdAt = 1L, updatedAt = 1L, deletedAt = 5L, syncedAt = 1L),
        )

        repo.deleteFolder(FolderId("r"))

        assertEquals(FolderEntity(id = "oc", name = "OtherChild", parentId = "o", createdAt = 1L, updatedAt = 1L, syncedAt = 1L), db.folderDao().getById("oc"))
        assertEquals("r", db.folderDao().getById("dead")!!.parentId)
        assertEquals(1L, db.folderDao().getById("dead")!!.updatedAt)
    }

    @Test
    fun `live folder under a tombstone reads as a root without position`() = runTest {
        db.folderDao().upsert(FolderEntity(id = "r", name = "Root", createdAt = 1L, deletedAt = 5L))
        db.folderDao().upsert(FolderEntity(id = "a", name = "Alpha", createdAt = 1L))
        db.folderDao().upsert(FolderEntity(id = "o", name = "Orphan", parentId = "r", createdAt = 1L, position = 3.0))
        db.folderDao().upsert(FolderEntity(id = "k", name = "Kid", parentId = "a", createdAt = 1L, position = 1.0))

        val folders = repo.observeFolders().first().associateBy { it.id.value }

        assertNull(folders.getValue("o").parentId)
        assertNull(folders.getValue("o").position)
        assertEquals(FolderId("a"), folders.getValue("k").parentId)
        assertEquals(1.0, folders.getValue("k").position)
        val tree = repo.observeFolderTree().first()
        assertEquals(listOf("a", "o"), tree.map { it.folder.id.value })
        assertEquals(listOf("k"), tree[0].children.map { it.id.value })
        assertTrue(tree[1].children.isEmpty())
        assertEquals("r", db.folderDao().getById("o")!!.parentId)
    }

    @Test
    fun `ReorderFolderUseCase moves an orphan among roots and writes a null parent`() = runTest {
        db.folderDao().upsert(FolderEntity(id = "r", name = "Root", createdAt = 1L, deletedAt = 5L))
        db.folderDao().upsert(FolderEntity(id = "a", name = "Alpha", createdAt = 1L, updatedAt = 1L, syncedAt = 1L, position = 0.0))
        db.folderDao().upsert(FolderEntity(id = "b", name = "Beta", createdAt = 1L, updatedAt = 1L, syncedAt = 1L, position = 1.0))
        db.folderDao().upsert(FolderEntity(id = "o", name = "Orphan", parentId = "r", createdAt = 1L, updatedAt = 1L, syncedAt = 1L, position = 7.0))

        val result = ReorderFolderUseCase(repo)(FolderPlacement(FolderId("o"), null, 0))

        assertTrue(result.isSuccess)
        val orphan = db.folderDao().getById("o")!!
        assertNull(orphan.parentId)
        assertEquals(-1.0, orphan.position)
        assertNull(orphan.syncedAt)
        assertEquals(listOf("o", "a", "b"), repo.observeFolderTree().first().map { it.folder.id.value })
    }

    @Test
    fun `dropping a root past an orphan keeps the order and detaches the orphan`() = runTest {
        db.folderDao().upsert(FolderEntity(id = "r", name = "Root", createdAt = 1L, deletedAt = 5L))
        db.folderDao().upsert(FolderEntity(id = "a", name = "Alpha", createdAt = 1L, updatedAt = 1L, syncedAt = 1L, position = 0.0))
        db.folderDao().upsert(FolderEntity(id = "b", name = "Beta", createdAt = 1L, updatedAt = 1L, syncedAt = 1L, position = 1.0))
        db.folderDao().upsert(FolderEntity(id = "o", name = "Orphan", parentId = "r", createdAt = 1L, updatedAt = 1L, syncedAt = 1L))

        val result = ReorderFolderUseCase(repo)(FolderPlacement(FolderId("a"), null, 2))

        assertTrue(result.isSuccess)
        assertEquals(listOf("b", "o", "a"), repo.observeFolderTree().first().map { it.folder.id.value })
        assertNull(db.folderDao().getById("o")!!.parentId)
    }

    @Test
    fun `created folder has no position`() = runTest {
        assertNull(create("Work").position)
        assertNull(db.folderDao().getById(create("Home").id.value)!!.position)
    }
}
