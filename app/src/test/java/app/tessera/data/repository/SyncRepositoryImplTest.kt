package app.tessera.data.repository

import app.tessera.core.util.Clock
import app.tessera.data.local.Transactor
import app.tessera.data.local.dao.NoteDao
import app.tessera.data.local.dao.NoteImageDao
import app.tessera.data.local.dao.ShareContactRow
import app.tessera.data.local.dao.SharedMemberDao
import app.tessera.data.local.dao.TagDao
import app.tessera.data.local.entity.NoteEntity
import app.tessera.data.local.entity.NoteImageEntity
import app.tessera.data.local.entity.ImageStatus
import app.tessera.data.local.entity.NoteTagCrossRef
import app.tessera.data.local.entity.SharedMemberEntity
import app.tessera.data.local.entity.TagEntity
import app.tessera.data.mapper.NoteImageMapper
import app.tessera.data.mapper.NoteMapper
import app.tessera.data.mapper.SharedNoteMapper
import app.tessera.data.remote.RemoteNote
import app.tessera.data.remote.RemoteNotesDataSource
import app.tessera.data.remote.RemoteShareMember
import app.tessera.data.remote.RemoteSharedNote
import app.tessera.data.remote.RemoteSharedNotesDataSource
import app.tessera.domain.model.NoteId
import app.tessera.domain.model.UserId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Runs merge blocks without a real DB transaction — fakes don't need (or have) one. */
internal object PassThroughTransactor : Transactor {
    override suspend fun <T> transaction(block: suspend () -> T): T = block()
}

class SyncRepositoryImplTest {
    private val uid = UserId("owner-1")

    private fun entity(
        id: String,
        title: String = "title",
        content: String = "content",
        updatedAt: Long = 1L,
        deletedAt: Long? = null,
        syncedAt: Long? = null,
        ownerId: String? = "owner-1",
    ) = NoteEntity(
        id = id,
        title = title,
        content = content,
        isPinned = false,
        createdAt = 1L,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        syncedAt = syncedAt,
        ownerId = ownerId,
    )

    private fun create(
        noteDao: NoteDao = SyncFakeNoteDao(),
        tagDao: TagDao = SyncFakeTagDao(),
        folderDao: SyncFakeFolderDao = SyncFakeFolderDao(),
        sharedMemberDao: FakeSharedMemberDao = FakeSharedMemberDao(),
        remote: RemoteNotesDataSource = FakeRemoteNotesDataSource(),
        remoteFolders: SyncFakeRemoteFoldersDataSource = SyncFakeRemoteFoldersDataSource(),
        remoteShared: FakeRemoteSharedNotesDataSource = FakeRemoteSharedNotesDataSource(),
        remoteTags: SyncFakeRemoteTagsDataSource = SyncFakeRemoteTagsDataSource(),
        noteImageDao: NoteImageDao = SyncFakeNoteImageDao(),
        clock: Clock = SyncTestClock(1000L),
        remoteJournal: app.tessera.test.fakes.FakeRemoteJournalDataSource = app.tessera.test.fakes.FakeRemoteJournalDataSource(),
        journalDao: app.tessera.test.fakes.FakeJournalDao = app.tessera.test.fakes.FakeJournalDao(),
    ) = SyncRepositoryImpl(
        PassThroughTransactor,
        noteDao,
        tagDao,
        folderDao,
        sharedMemberDao,
        noteImageDao,
        remote,
        remoteFolders,
        remoteShared,
        remoteTags,
        NoteMapper(),
        SharedNoteMapper(),
        NoteImageMapper(),
        clock,
        JournalSyncer(PassThroughTransactor, journalDao, remoteJournal, clock),
    )

    private fun journalEntity(
        id: String,
        text: String = "text",
        isNew: Boolean = false,
        syncedAt: Long? = null,
        ownerId: String? = "owner-1",
        updatedAt: Long = 1L,
        deletedAt: Long? = null,
    ) = app.tessera.data.local.entity.JournalEntryEntity(
        id = id,
        ownerId = ownerId,
        epochDay = 20_000L,
        minuteOfDay = 540,
        text = text,
        placedAt = 1L,
        isNew = isNew,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        syncedAt = syncedAt,
    )

    @Test
    fun `syncNow pushes pending journal entries after notes and marks them synced`() =
        runTest {
            val journalDao = app.tessera.test.fakes.FakeJournalDao()
            val remoteJournal = app.tessera.test.fakes.FakeRemoteJournalDataSource()
            val repo = create(journalDao = journalDao, remoteJournal = remoteJournal, clock = SyncTestClock(700L))
            journalDao.upsert(journalEntity("j1"))
            journalDao.upsert(journalEntity("typing", isNew = true))

            val result = repo.syncNow(uid)

            assertTrue(result.isSuccess)
            assertEquals(setOf("j1"), remoteJournal.stored("owner-1").keys)
            assertEquals(700L, journalDao.getById("j1")?.syncedAt)
            assertNull(journalDao.getById("typing")?.syncedAt)
        }

    @Test
    fun `syncNow pulls journal entries from the cloud`() =
        runTest {
            val journalDao = app.tessera.test.fakes.FakeJournalDao()
            val remoteJournal = app.tessera.test.fakes.FakeRemoteJournalDataSource()
            remoteJournal.seed(
                "owner-1",
                app.tessera.data.remote.RemoteJournalEntry("j9", "2026-12-14", 575, "from cloud", 5L, 6L),
            )
            val repo = create(journalDao = journalDao, remoteJournal = remoteJournal)

            repo.syncNow(uid)

            assertEquals("from cloud", journalDao.getById("j9")?.text)
            assertEquals("owner-1", journalDao.getById("j9")?.ownerId)
        }

    @Test
    fun `a failing journal makes syncNow fail after the notes already went through (R69)`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val remoteJournal = app.tessera.test.fakes.FakeRemoteJournalDataSource()
            remoteJournal.failure = IllegalStateException("PERMISSION_DENIED")
            val repo = create(noteDao = noteDao, remote = remote, remoteJournal = remoteJournal)
            noteDao.upsert(entity("a", syncedAt = null))

            val result = repo.syncNow(uid)

            assertTrue(result.isFailure)
            assertEquals(setOf("a"), remote.uploaded.keys)
            assertNotNull(noteDao.getById("a")?.syncedAt)
        }

    @Test
    fun `a retry after the journal recovers syncs it (R69)`() =
        runTest {
            val journalDao = app.tessera.test.fakes.FakeJournalDao()
            val remoteJournal = app.tessera.test.fakes.FakeRemoteJournalDataSource()
            remoteJournal.failure = IllegalStateException("offline")
            val repo = create(journalDao = journalDao, remoteJournal = remoteJournal)
            journalDao.upsert(journalEntity("j1"))
            assertTrue(repo.syncNow(uid).isFailure)

            remoteJournal.failure = null

            assertTrue(repo.syncNow(uid).isSuccess)
            assertEquals(setOf("j1"), remoteJournal.stored("owner-1").keys)
        }

    @Test
    fun `pushLocalChanges flushes the journal before an account wipe`() =
        runTest {
            val journalDao = app.tessera.test.fakes.FakeJournalDao()
            val remoteJournal = app.tessera.test.fakes.FakeRemoteJournalDataSource()
            val repo = create(journalDao = journalDao, remoteJournal = remoteJournal)
            journalDao.upsert(journalEntity("j1"))

            assertTrue(repo.pushLocalChanges(uid).isSuccess)

            assertEquals(setOf("j1"), remoteJournal.stored("owner-1").keys)
        }

    @Test
    fun `purge drops old journal tombstones locally and in the cloud`() =
        runTest {
            val journalDao = app.tessera.test.fakes.FakeJournalDao()
            val remoteJournal = app.tessera.test.fakes.FakeRemoteJournalDataSource()
            val repo = create(journalDao = journalDao, remoteJournal = remoteJournal, clock = SyncTestClock(10_000_000_000L))
            journalDao.upsert(journalEntity("old", deletedAt = 5L, syncedAt = 5L))
            journalDao.upsert(journalEntity("live"))
            remoteJournal.seed(
                "owner-1",
                app.tessera.data.remote.RemoteJournalEntry("old", "2026-12-14", 540, "x", 1L, 5L, deletedAt = 5L),
            )

            assertTrue(repo.purgeTombstones(uid).isSuccess)

            assertNull(journalDao.getById("old"))
            assertNotNull(journalDao.getById("live"))
            assertTrue(remoteJournal.stored("owner-1").isEmpty())
        }

    @Test
    fun `purgeLocalTombstones also drops old journal tombstones`() =
        runTest {
            val journalDao = app.tessera.test.fakes.FakeJournalDao()
            val repo = create(journalDao = journalDao, clock = SyncTestClock(10_000_000_000L))
            journalDao.upsert(journalEntity("old", deletedAt = 5L, syncedAt = 5L))

            assertTrue(repo.purgeLocalTombstones().isSuccess)

            assertNull(journalDao.getById("old"))
        }

    @Test
    fun `a journal snapshot from the listener is merged`() =
        runTest {
            val journalDao = app.tessera.test.fakes.FakeJournalDao()
            val remoteJournal = app.tessera.test.fakes.FakeRemoteJournalDataSource()
            val repo = create(journalDao = journalDao, remoteJournal = remoteJournal)
            remoteJournal.seed(
                "owner-1",
                app.tessera.data.remote.RemoteJournalEntry("live", "2026-12-14", 600, "pushed", 5L, 6L),
            )

            repo.observeRemote(uid).first { journalDao.getById("live") != null }

            assertEquals("pushed", journalDao.getById("live")?.text)
        }

    @Test
    fun `pushPending uploads unsynced non-blank notes and marks them synced`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val clock = SyncTestClock(500L)
            val repo = create(noteDao = noteDao, remote = remote, clock = clock)
            noteDao.upsert(entity("a", syncedAt = null))
            noteDao.upsert(entity("b", syncedAt = 1L))
            noteDao.upsert(entity("blank", title = "  ", content = "", syncedAt = null))

            repo.syncNow(uid)

            assertEquals(setOf("a"), remote.uploaded.keys)
            assertEquals(500L, noteDao.getById("a")?.syncedAt)
            assertNull(noteDao.getById("blank")?.syncedAt)
        }

    @Test
    fun `pushPending uploads a note even when its ownerId is null`() =
        runTest {
            // A note created while the ownerId column was unset still syncs: the push routes by the
            // signed-in uid from syncNow, not by the note's ownerId field.
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val clock = SyncTestClock(500L)
            val repo = create(noteDao = noteDao, remote = remote, clock = clock)
            noteDao.upsert(entity("orphan", syncedAt = null, ownerId = null))

            repo.syncNow(uid)

            assertEquals(setOf("orphan"), remote.uploaded.keys)
            assertEquals(500L, noteDao.getById("orphan")?.syncedAt)
        }

    @Test
    fun `pull writes a brand-new remote note into Room with synced flag`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val clock = SyncTestClock(700L)
            val repo = create(noteDao = noteDao, remote = remote, clock = clock)
            remote.store(RemoteNote(id = "r1", title = "Cloud", content = "Body", updatedAt = 10L))

            repo.syncNow(uid)

            val stored = noteDao.getById("r1")
            assertNotNull(stored)
            assertEquals("Cloud", stored?.title)
            assertEquals("owner-1", stored?.ownerId)
            assertEquals(700L, stored?.syncedAt)
        }

    @Test
    fun `pull lands a manifest image with no local row as UPLOADED with null localPath`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val images = SyncFakeNoteImageDao()
            val repo = create(noteDao = noteDao, remote = remote, noteImageDao = images)
            remote.store(
                RemoteNote(
                    id = "r1",
                    title = "Cloud",
                    content = "Body",
                    updatedAt = 10L,
                    images = mapOf(
                        "img-1" to app.tessera.data.remote.RemoteImageRef(
                            driveFileId = "drive-1",
                            resourceKey = "rk-1",
                            ownerUid = "someone-else",
                            width = 100,
                            height = 200,
                        ),
                    ),
                ),
            )

            repo.syncNow(uid)

            val row = images.byId("img-1")
            assertNotNull(row)
            assertEquals(ImageStatus.UPLOADED, row?.status)
            assertNull(row?.localPath)
            assertEquals("drive-1", row?.driveFileId)
            // The row carries the real owner's uid, never the pulling device's.
            assertEquals("someone-else", row?.ownerUid)
        }

    @Test
    fun `pull never overwrites an existing local image row`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val images = SyncFakeNoteImageDao()
            // A local, in-flight upload the owner already has on this device.
            images.upsert(
                NoteImageEntity(
                    imageId = "img-1",
                    noteId = "r1",
                    ownerUid = "owner-1",
                    localPath = "/local/img-1.webp",
                    status = ImageStatus.LOCAL_ONLY,
                    width = 100,
                    height = 200,
                ),
            )
            val repo = create(noteDao = noteDao, remote = remote, noteImageDao = images)
            remote.store(
                RemoteNote(
                    id = "r1",
                    title = "Cloud",
                    content = "Body",
                    updatedAt = 10L,
                    images = mapOf(
                        "img-1" to app.tessera.data.remote.RemoteImageRef(driveFileId = "drive-1", ownerUid = "owner-1"),
                    ),
                ),
            )

            repo.syncNow(uid)

            val row = images.byId("img-1")
            assertEquals(ImageStatus.LOCAL_ONLY, row?.status)
            assertEquals("/local/img-1.webp", row?.localPath)
        }

    @Test
    fun `pull lands a manifest entry that arrives after its content edit`() =
        runTest {
            // Another device saves the content first and records the uploaded image later, without
            // bumping updatedAt: the content is already here, the image still has to be.
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val images = SyncFakeNoteImageDao()
            val repo = create(noteDao = noteDao, remote = remote, noteImageDao = images)
            noteDao.upsert(entity("r1", content = "tessera-img://img-1", updatedAt = 10L, syncedAt = 5L))
            remote.store(
                RemoteNote(
                    id = "r1",
                    content = "tessera-img://img-1",
                    updatedAt = 10L,
                    images = mapOf(
                        "img-1" to app.tessera.data.remote.RemoteImageRef(driveFileId = "drive-1", ownerUid = "owner-1"),
                    ),
                ),
            )

            repo.syncNow(uid)

            assertEquals("drive-1", images.byId("img-1")?.driveFileId)
        }

    @Test
    fun `sync puts back my uploaded image the cloud manifest lost, only while its content references it`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val images = SyncFakeNoteImageDao()
            val repo = create(noteDao = noteDao, remote = remote, noteImageDao = images)
            fun uploaded(imageId: String, ownerUid: String = "owner-1") =
                NoteImageEntity(
                    imageId = imageId,
                    noteId = "r1",
                    ownerUid = ownerUid,
                    localPath = null,
                    driveFileId = "drive-$imageId",
                    status = ImageStatus.UPLOADED,
                    width = 10,
                    height = 20,
                )
            images.upsert(uploaded("lost"))
            images.upsert(uploaded("kept"))
            images.upsert(uploaded("removed")) // another device took it out of the content
            images.upsert(uploaded("theirs", ownerUid = "someone-else"))
            images.upsert(uploaded("pending").copy(driveFileId = null, status = ImageStatus.LOCAL_ONLY))
            remote.store(
                RemoteNote(
                    id = "r1",
                    content = "tessera-img://lost tessera-img://kept tessera-img://theirs tessera-img://pending",
                    updatedAt = 10L,
                    images = mapOf(
                        "kept" to app.tessera.data.remote.RemoteImageRef(driveFileId = "drive-kept", ownerUid = "owner-1"),
                    ),
                ),
            )

            repo.syncNow(uid)

            assertEquals(
                listOf(
                    Triple(
                        "r1",
                        "lost",
                        app.tessera.data.remote.RemoteImageRef(
                            driveFileId = "drive-lost",
                            ownerUid = "owner-1",
                            width = 10,
                            height = 20,
                        ),
                    ),
                ),
                remote.manifestWrites,
            )
        }

    @Test
    fun `merge keeps local when local is newer and overwrites when remote is newer`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val repo = create(noteDao = noteDao, remote = remote)
            noteDao.upsert(entity("newer", title = "LocalNew", updatedAt = 100L, syncedAt = 5L))
            noteDao.upsert(entity("older", title = "LocalOld", updatedAt = 1L, syncedAt = 5L))
            remote.store(RemoteNote(id = "newer", title = "RemoteOld", content = "c", updatedAt = 50L))
            remote.store(RemoteNote(id = "older", title = "RemoteNew", content = "c", updatedAt = 99L))

            repo.syncNow(uid)

            assertEquals("LocalNew", noteDao.getById("newer")?.title)
            assertEquals("RemoteNew", noteDao.getById("older")?.title)
        }

    @Test
    fun `remote tombstone soft-deletes the local note`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val repo = create(noteDao = noteDao, remote = remote)
            noteDao.upsert(entity("t", title = "Live", updatedAt = 10L, syncedAt = 5L))
            remote.store(
                RemoteNote(id = "t", title = "Live", content = "content", updatedAt = 20L, deletedAt = 20L),
            )

            repo.syncNow(uid)

            assertEquals(20L, noteDao.getById("t")?.deletedAt)
            assertTrue(noteDao.observeActive().first().none { it.id == "t" })
        }

    @Test
    fun `observeRemote ignores a stale snapshot that would clobber a fresh local edit`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val repo = create(noteDao = noteDao, remote = remote)
            noteDao.upsert(entity("x", title = "FreshLocal", updatedAt = 100L, syncedAt = null))

            remote.emit(listOf(RemoteNote(id = "x", title = "StaleRemote", content = "c", updatedAt = 40L)))
            repo.observeRemote(uid).first()

            assertEquals("FreshLocal", noteDao.getById("x")?.title)
        }

    @Test
    fun `offline edit older remote - listener snapshot first, then sync - edit survives and is pushed`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val repo = create(noteDao = noteDao, remote = remote, clock = SyncTestClock(500L))
            noteDao.upsert(entity("x", title = "OfflineEdit", updatedAt = 100L, syncedAt = null))
            remote.store(RemoteNote(id = "x", title = "OldCloud", content = "c", updatedAt = 40L))
            remote.emit(listOf(RemoteNote(id = "x", title = "OldCloud", content = "c", updatedAt = 40L)))

            repo.observeRemote(uid).first() // connection is back: the listener fires before the worker
            repo.syncNow(uid)

            assertEquals("OfflineEdit", noteDao.getById("x")?.title)
            assertEquals("OfflineEdit", remote.uploaded["x"]?.title)
            assertEquals(500L, noteDao.getById("x")?.syncedAt)
        }

    @Test
    fun `offline edit while another device saved later - listener snapshot keeps the edit as a copy`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val repo = create(noteDao = noteDao, remote = remote)
            noteDao.upsert(entity("x", title = "OfflineEdit", content = "mine", updatedAt = 100L, syncedAt = null))
            remote.emit(listOf(RemoteNote(id = "x", title = "OtherDevice", content = "theirs", updatedAt = 200L)))

            repo.observeRemote(uid).first()

            assertEquals("theirs", noteDao.getById("x")?.content)
            val copy = noteDao.getAll().single { it.id != "x" }
            assertEquals("mine", copy.content)
            assertNull(copy.syncedAt)
        }

    @Test
    fun `offline edit while another device saved later - sync keeps both and does not overwrite the cloud`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val repo = create(noteDao = noteDao, remote = remote)
            noteDao.upsert(entity("x", title = "OfflineEdit", content = "mine", updatedAt = 100L, syncedAt = null))
            remote.store(RemoteNote(id = "x", title = "OtherDevice", content = "theirs", updatedAt = 200L))

            repo.syncNow(uid)

            assertEquals("theirs", noteDao.getById("x")?.content)
            assertEquals("theirs", remote.uploaded["x"]?.content ?: "theirs")
            val copy = noteDao.getAll().single { it.id != "x" }
            assertEquals("mine", copy.content)
            assertEquals("mine", remote.uploaded[copy.id]?.content)
            assertNotNull(noteDao.getById(copy.id)?.syncedAt)
        }

    @Test
    fun `a newer cloud copy with unchanged content makes no conflict copy`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val repo = create(noteDao = noteDao, remote = remote)
            // only a pin toggle is pending locally; the text is the same as in the cloud
            noteDao.upsert(entity("x", content = "same", updatedAt = 100L, syncedAt = null))
            remote.store(RemoteNote(id = "x", title = "title", content = "same", updatedAt = 200L))

            repo.syncNow(uid)

            assertEquals(1, noteDao.getAll().size)
        }

    @Test
    fun `an edit saved while the push is in flight stays pending`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val inner = FakeRemoteNotesDataSource()
            val racing =
                object : RemoteNotesDataSource by inner {
                    override suspend fun upsertAll(uid: String, notes: List<RemoteNote>) {
                        inner.upsertAll(uid, notes)
                        // the user keeps typing: the editor saves while the batch commit is awaited
                        noteDao.upsert(entity("x", title = "TypedDuringPush", updatedAt = 200L, syncedAt = null))
                    }
                }
            val repo = create(noteDao = noteDao, remote = racing)
            noteDao.upsert(entity("x", title = "Before", updatedAt = 100L, syncedAt = null))

            repo.pushLocalChanges(uid)

            assertNull(noteDao.getById("x")?.syncedAt)
        }

    @Test
    fun `pulled tags are persisted to the tag tables`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val tagDao = SyncFakeTagDao()
            val remote = FakeRemoteNotesDataSource()
            val repo = create(noteDao = noteDao, tagDao = tagDao, remote = remote)
            remote.store(
                RemoteNote(id = "tagged", title = "T", content = "c", tags = listOf("alpha", "beta"), updatedAt = 10L),
            )

            repo.syncNow(uid)

            assertEquals(listOf("alpha", "beta"), tagDao.tagsForNote("tagged").sorted())
        }

    @Test
    fun `pull writes a remote folder into Room and reattaches assigned notes`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val folderDao = SyncFakeFolderDao()
            val remote = FakeRemoteNotesDataSource()
            val remoteFolders = SyncFakeRemoteFoldersDataSource()
            val clock = SyncTestClock(700L)
            val repo = create(
                noteDao = noteDao,
                folderDao = folderDao,
                remote = remote,
                remoteFolders = remoteFolders,
                clock = clock,
            )
            remoteFolders.store(
                app.tessera.data.remote.RemoteFolder(
                    id = "folder-1",
                    name = "Work",
                    createdAt = 5L,
                    updatedAt = 10L,
                ),
            )
            remote.store(
                RemoteNote(
                    id = "note-1",
                    title = "Hello",
                    content = "Body",
                    updatedAt = 20L,
                    folderId = "folder-1",
                ),
            )

            repo.syncNow(uid)

            val pulledFolder = folderDao.getById("folder-1")
            assertNotNull(pulledFolder)
            assertEquals("Work", pulledFolder?.name)
            assertEquals(700L, pulledFolder?.syncedAt)

            val pulledNote = noteDao.getById("note-1")
            assertNotNull(pulledNote)
            assertEquals("Hello", pulledNote?.title)
            assertEquals("folder-1", folderDao.folderIdForNote("note-1"))
        }

    @Test
    fun `newer remote tag appearance is applied and keeps the tag id and note links`() =
        runTest {
            val tagDao = SyncFakeTagDao()
            val remoteTags = SyncFakeRemoteTagsDataSource()
            val repo = create(tagDao = tagDao, remoteTags = remoteTags, clock = SyncTestClock(900L))
            tagDao.insertTags(listOf(TagEntity(id = "t1", name = "idea", color = "red", updatedAt = 10L, syncedAt = 10L)))
            tagDao.linkTagsToNote(listOf(NoteTagCrossRef(noteId = "n1", tagId = "t1")))
            remoteTags.store(app.tessera.data.remote.RemoteTag("idea", "blue", "lucide:star", updatedAt = 20L))

            repo.syncNow(uid)

            val tag = tagDao.findByNames(listOf("idea")).single()
            assertEquals("t1", tag.id)
            assertEquals("blue", tag.color)
            assertEquals("lucide:star", tag.icon)
            assertEquals(20L, tag.updatedAt)
            assertEquals(900L, tag.syncedAt)
            assertEquals(listOf("idea"), tagDao.tagsForNote("n1"))
        }

    @Test
    fun `older remote tag appearance is ignored and the local one is pushed`() =
        runTest {
            val tagDao = SyncFakeTagDao()
            val remoteTags = SyncFakeRemoteTagsDataSource()
            val repo = create(tagDao = tagDao, remoteTags = remoteTags)
            tagDao.insertTags(listOf(TagEntity(id = "t1", name = "idea", color = "red", updatedAt = 30L)))
            remoteTags.store(app.tessera.data.remote.RemoteTag("idea", "blue", null, updatedAt = 20L))

            repo.syncNow(uid)

            assertEquals("red", tagDao.findByNames(listOf("idea")).single().color)
            assertEquals("red", remoteTags.uploaded["idea"]?.color)
        }

    @Test
    fun `remote tag without a local row is created`() =
        runTest {
            val tagDao = SyncFakeTagDao()
            val remoteTags = SyncFakeRemoteTagsDataSource()
            val repo = create(tagDao = tagDao, remoteTags = remoteTags)
            remoteTags.store(app.tessera.data.remote.RemoteTag("fresh", "teal", null, updatedAt = 5L))

            repo.syncNow(uid)

            assertEquals("teal", tagDao.findByNames(listOf("fresh")).single().color)
        }

    @Test
    fun `pending tag is pushed and marked synced only for the version that went out`() =
        runTest {
            val tagDao = SyncFakeTagDao()
            val remoteTags = SyncFakeRemoteTagsDataSource()
            val repo = create(tagDao = tagDao, remoteTags = remoteTags, clock = SyncTestClock(800L))
            tagDao.insertTags(listOf(TagEntity(id = "t1", name = "idea", color = "red", updatedAt = 10L)))
            tagDao.insertTags(listOf(TagEntity(id = "t2", name = "plain")))

            repo.syncNow(uid)

            assertEquals(setOf("idea"), remoteTags.uploaded.keys)
            assertEquals(10L, remoteTags.uploaded["idea"]?.updatedAt)
            assertEquals(800L, tagDao.findByNames(listOf("idea")).single().syncedAt)

            // Edited while the push is in flight: its newer version must stay pending.
            tagDao.updateAppearance("idea", "green", null, updatedAt = 11L, syncedAt = null)
            remoteTags.duringUpsert = { tagDao.updateAppearance("idea", "pink", null, updatedAt = 12L, syncedAt = null) }
            remoteTags.store(app.tessera.data.remote.RemoteTag("idea", "red", null, updatedAt = 10L))

            repo.syncNow(uid)

            val tag = tagDao.findByNames(listOf("idea")).single()
            assertEquals("pink", tag.color)
            assertNull(tag.syncedAt)
        }

    @Test
    fun `a failing tags fetch does not stop notes from syncing`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val remoteTags = SyncFakeRemoteTagsDataSource().apply { fetchError = IllegalStateException("PERMISSION_DENIED") }
            val repo = create(noteDao = noteDao, remote = remote, remoteTags = remoteTags)
            noteDao.upsert(entity("a", syncedAt = null))
            remote.store(RemoteNote(id = "b", title = "Pulled", content = "Body", updatedAt = 20L))

            val result = repo.syncNow(uid)

            assertTrue(result.isSuccess)
            assertEquals(setOf("a"), remote.uploaded.keys)
            assertNotNull(noteDao.getById("b"))
        }

    @Test
    fun `folder colour and icon are pulled`() =
        runTest {
            val folderDao = SyncFakeFolderDao()
            val remoteFolders = SyncFakeRemoteFoldersDataSource()
            val repo = create(folderDao = folderDao, remoteFolders = remoteFolders)
            remoteFolders.store(
                app.tessera.data.remote.RemoteFolder(
                    id = "f1", name = "Work", createdAt = 1L, updatedAt = 10L, color = "teal", icon = "emoji:🏠",
                ),
            )

            repo.syncNow(uid)

            assertEquals("teal", folderDao.getById("f1")?.color)
            assertEquals("emoji:🏠", folderDao.getById("f1")?.icon)
        }

    @Test
    fun `folder colour and icon are pushed and the edit made during the push stays pending`() =
        runTest {
            val folderDao = SyncFakeFolderDao()
            val remoteFolders = SyncFakeRemoteFoldersDataSource()
            val repo = create(folderDao = folderDao, remoteFolders = remoteFolders)
            folderDao.upsert(
                app.tessera.data.local.entity.FolderEntity(
                    id = "f1", name = "Work", createdAt = 1L, updatedAt = 10L, color = "red", icon = "lucide:book",
                ),
            )

            repo.syncNow(uid)

            assertEquals("red", remoteFolders.uploaded["f1"]?.color)
            assertEquals("lucide:book", remoteFolders.uploaded["f1"]?.icon)
            assertNotNull(folderDao.getById("f1")?.syncedAt)

            // Edited while the push is in flight: its newer version must stay pending.
            remoteFolders.duringUpsert = { folderDao.update("f1", "Work", "pink", null, ts = 20L) }
            folderDao.update("f1", "Work", "green", null, ts = 15L)

            repo.syncNow(uid)

            assertEquals("pink", folderDao.getById("f1")?.color)
            assertNull(folderDao.getById("f1")?.syncedAt)
        }

    @Test
    fun `folder position is pulled`() =
        runTest {
            val folderDao = SyncFakeFolderDao()
            val remoteFolders = SyncFakeRemoteFoldersDataSource()
            val repo = create(folderDao = folderDao, remoteFolders = remoteFolders)
            remoteFolders.store(
                app.tessera.data.remote.RemoteFolder(id = "f1", name = "Work", createdAt = 1L, updatedAt = 10L, position = 2.5),
            )

            repo.syncNow(uid)

            assertEquals(2.5, folderDao.getById("f1")?.position)
        }

    @Test
    fun `folder position is pushed`() =
        runTest {
            val folderDao = SyncFakeFolderDao()
            val remoteFolders = SyncFakeRemoteFoldersDataSource()
            val repo = create(folderDao = folderDao, remoteFolders = remoteFolders)
            folderDao.upsert(
                app.tessera.data.local.entity.FolderEntity(id = "f1", name = "Work", createdAt = 1L, updatedAt = 10L, position = -1.5),
            )

            repo.syncNow(uid)

            assertEquals(-1.5, remoteFolders.uploaded["f1"]?.position)
        }

    @Test
    fun `local folder position is kept when the newer remote document has none`() =
        runTest {
            val folderDao = SyncFakeFolderDao()
            val remoteFolders = SyncFakeRemoteFoldersDataSource()
            val repo = create(folderDao = folderDao, remoteFolders = remoteFolders)
            folderDao.upsert(
                app.tessera.data.local.entity.FolderEntity(
                    id = "f1", name = "Work", createdAt = 1L, updatedAt = 10L, syncedAt = 10L, position = 3.0,
                ),
            )
            remoteFolders.store(
                app.tessera.data.remote.RemoteFolder(id = "f1", name = "Renamed", createdAt = 1L, updatedAt = 20L),
            )

            repo.syncNow(uid)

            assertEquals("Renamed", folderDao.getById("f1")?.name)
            assertEquals(3.0, folderDao.getById("f1")?.position)
        }

    @Test
    fun `local folder position is dropped when the remote document moved the folder to another parent`() =
        runTest {
            val folderDao = SyncFakeFolderDao()
            val remoteFolders = SyncFakeRemoteFoldersDataSource()
            val repo = create(folderDao = folderDao, remoteFolders = remoteFolders)
            folderDao.upsert(
                app.tessera.data.local.entity.FolderEntity(
                    id = "f1", name = "Work", parentId = "p1", createdAt = 1L, updatedAt = 10L, syncedAt = 10L, position = 3.0,
                ),
            )
            remoteFolders.store(
                app.tessera.data.remote.RemoteFolder(id = "f1", name = "Work", parentId = "p2", createdAt = 1L, updatedAt = 20L),
            )

            repo.syncNow(uid)

            assertEquals("p2", folderDao.getById("f1")?.parentId)
            assertNull(folderDao.getById("f1")?.position)
        }

    @Test
    fun `remote folder position wins over the local one when present`() =
        runTest {
            val folderDao = SyncFakeFolderDao()
            val remoteFolders = SyncFakeRemoteFoldersDataSource()
            val repo = create(folderDao = folderDao, remoteFolders = remoteFolders)
            folderDao.upsert(
                app.tessera.data.local.entity.FolderEntity(
                    id = "f1", name = "Work", createdAt = 1L, updatedAt = 10L, syncedAt = 10L, position = 3.0,
                ),
            )
            remoteFolders.store(
                app.tessera.data.remote.RemoteFolder(id = "f1", name = "Work", createdAt = 1L, updatedAt = 20L, position = 7.0),
            )

            repo.syncNow(uid)

            assertEquals(7.0, folderDao.getById("f1")?.position)
        }

    @Test
    fun `pushLocalChanges pushes pending tags`() =
        runTest {
            val tagDao = SyncFakeTagDao()
            val remoteTags = SyncFakeRemoteTagsDataSource()
            val repo = create(tagDao = tagDao, remoteTags = remoteTags)
            tagDao.insertTags(listOf(TagEntity(id = "t1", name = "idea", color = "red", updatedAt = 10L)))

            assertTrue(repo.pushLocalChanges(uid).isSuccess)

            assertEquals("red", remoteTags.uploaded["idea"]?.color)
        }

    @Test
    fun `pushLocalChanges survives a tags push error and still pushes notes`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val tagDao = SyncFakeTagDao()
            val remoteTags = SyncFakeRemoteTagsDataSource().apply { upsertError = IllegalStateException("PERMISSION_DENIED") }
            val repo = create(noteDao = noteDao, remote = remote, tagDao = tagDao, remoteTags = remoteTags)
            noteDao.upsert(entity("a", syncedAt = null))
            tagDao.insertTags(listOf(TagEntity(id = "t1", name = "idea", color = "red", updatedAt = 10L)))

            val result = repo.pushLocalChanges(uid)

            assertTrue(result.isSuccess)
            assertEquals(setOf("a"), remote.uploaded.keys)
            assertNull(tagDao.findByNames(listOf("idea")).single().syncedAt)
        }

    @Test
    fun `purgeTombstones purges local and remote older than the retention window`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val now = 40L * 24 * 60 * 60 * 1000
            val clock = SyncTestClock(now)
            val repo = create(noteDao = noteDao, remote = remote, clock = clock)
            val retention = 30L * 24 * 60 * 60 * 1000
            val threshold = now - retention
            noteDao.upsert(entity("old", updatedAt = 1L, deletedAt = threshold - 1))
            noteDao.upsert(entity("recent", updatedAt = 1L, deletedAt = threshold + 1))

            repo.purgeTombstones(uid)

            assertNull(noteDao.getById("old"))
            assertNotNull(noteDao.getById("recent"))
            assertEquals(threshold, remote.purgedThreshold)
        }

    @Test
    fun `a shared note push and merge carry no journal data (R71)`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val journalDao = app.tessera.test.fakes.FakeJournalDao()
            val remoteJournal = app.tessera.test.fakes.FakeRemoteJournalDataSource()
            val remoteShared = FakeRemoteSharedNotesDataSource()
            val repo = create(noteDao = noteDao, journalDao = journalDao, remoteJournal = remoteJournal, remoteShared = remoteShared)
            val secret = "JOURNAL-SECRET-TEXT"
            journalDao.upsert(journalEntity("j1", text = secret))
            remoteJournal.seed(
                "owner-1",
                app.tessera.data.remote.RemoteJournalEntry("j9", "2026-12-14", 575, "$secret from cloud", 5L, 6L),
            )
            remoteShared.store(sharedRemote("s1", updatedAt = 1L, myRole = "EDITOR"))
            noteDao.upsert(
                entity("s1", updatedAt = 1L, syncedAt = null)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "EDITOR"),
            )

            repo.syncNow(uid)

            val pushed = remoteShared.pushed.getValue("s1")
            assertFalse(pushed.toString().contains(secret))
            assertEquals(emptyList<String>(), pushed.tags)
            assertFalse(remoteShared.fetchAll(uid.value).toString().contains(secret))
            assertFalse(noteDao.getById("s1").toString().contains(secret))
            assertEquals(secret, journalDao.getById("j1")?.text)
            assertEquals(secret, remoteJournal.stored("owner-1")["j1"]?.text)
        }

    @Test
    fun `the shared note document has no journal fields (R71)`() {
        val names = RemoteSharedNote::class.java.declaredFields.map { it.name.lowercase() }
        val journalNames = listOf("journal", "minute", "epochday", "placedat", "entries")
        assertEquals(emptyList<String>(), names.filter { name -> journalNames.any { name.contains(it) } })
    }

    private fun sharedRemote(
        id: String,
        updatedAt: Long = 5L,
        deletedAt: Long? = null,
        myRole: String = "EDITOR",
        title: String = "remote",
        content: String = "remote-body",
        extraMembers: Map<String, RemoteShareMember> = emptyMap(),
    ): RemoteSharedNote {
        val members =
            mapOf(
                uid.value to RemoteShareMember(role = myRole, displayName = "me", email = "me@x.io", joinedAt = 1L),
            ) + extraMembers
        return RemoteSharedNote(
            id = id,
            ownerId = "owner-x",
            title = title,
            content = content,
            updatedAt = updatedAt,
            deletedAt = deletedAt,
            members = members,
            memberIds = members.keys.toList(),
        )
    }

    @Test
    fun `mergeRemoteShared upserts the note, mirrors members and sets myRole`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val members = FakeSharedMemberDao()
            val remoteShared = FakeRemoteSharedNotesDataSource()
            val repo = create(noteDao = noteDao, sharedMemberDao = members, remoteShared = remoteShared)
            remoteShared.store(
                sharedRemote(
                    "s1",
                    myRole = "EDITOR",
                    extraMembers = mapOf(
                        "buddy" to RemoteShareMember(role = "VIEWER", displayName = "Bud", email = "b@x.io", joinedAt = 2L),
                    ),
                ),
            )

            repo.syncNow(uid)

            val local = noteDao.getById("s1")
            assertEquals(NoteEntity.SHARE_STATE_SHARED, local?.shareState)
            assertEquals("EDITOR", local?.myRole)
            assertEquals(setOf(uid.value, "buddy"), members.getForNote("s1").map { it.uid }.toSet())
        }

    @Test
    fun `pushPending routes shared notes to sharedNotes when the user can edit`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val remoteShared = FakeRemoteSharedNotesDataSource()
            val repo = create(noteDao = noteDao, remote = remote, remoteShared = remoteShared)
            remoteShared.store(sharedRemote("s1", updatedAt = 1L, myRole = "EDITOR"))
            noteDao.upsert(
                entity("s1", updatedAt = 1L, syncedAt = null)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "EDITOR"),
            )

            repo.syncNow(uid)

            assertTrue(remoteShared.pushed.containsKey("s1"))
            assertTrue(remote.uploaded.isEmpty())
            assertNotNull(noteDao.getById("s1")?.syncedAt)
        }

    @Test
    fun `pushPending skips shared content push when the user is a viewer`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remoteShared = FakeRemoteSharedNotesDataSource()
            val repo = create(noteDao = noteDao, remoteShared = remoteShared)
            remoteShared.store(sharedRemote("s1", updatedAt = 1L, myRole = "VIEWER"))
            noteDao.upsert(
                entity("s1", updatedAt = 1L, syncedAt = null)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "VIEWER"),
            )

            repo.syncNow(uid)

            // A viewer's local edit is never pushed; it is rolled back by the merge instead.
            assertTrue(remoteShared.pushed.isEmpty())
        }

    @Test
    fun `pushPending does not push an editor's tombstone (delete-for-all is manager-only)`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remoteShared = FakeRemoteSharedNotesDataSource()
            val repo = create(noteDao = noteDao, remoteShared = remoteShared)
            remoteShared.store(sharedRemote("s1", updatedAt = 1L, myRole = "EDITOR"))
            noteDao.upsert(
                entity("s1", updatedAt = 2L, deletedAt = 2L, syncedAt = null)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "EDITOR"),
            )

            repo.syncNow(uid)

            // The editor's soft-delete must not propagate to all members; it stays pending so the
            // merge can roll it back. (The merge that follows in syncNow refreshes from remote.)
            assertTrue(remoteShared.pushed.isEmpty())
        }

    @Test
    fun `pushPending pushes a manager's tombstone (delete-for-all)`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remoteShared = FakeRemoteSharedNotesDataSource()
            val repo = create(noteDao = noteDao, remoteShared = remoteShared)
            remoteShared.store(sharedRemote("s1", updatedAt = 1L, myRole = "MANAGER"))
            noteDao.upsert(
                entity("s1", updatedAt = 2L, deletedAt = 2L, syncedAt = null)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "MANAGER"),
            )

            repo.syncNow(uid)

            assertTrue(remoteShared.pushed.containsKey("s1"))
            assertEquals(2L, remoteShared.pushed["s1"]?.deletedAt)
        }

    @Test
    fun `pushPending pushes an owner's tombstone (delete-for-all)`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remoteShared = FakeRemoteSharedNotesDataSource()
            val repo = create(noteDao = noteDao, remoteShared = remoteShared)
            remoteShared.store(sharedRemote("s1", updatedAt = 1L, myRole = "OWNER"))
            noteDao.upsert(
                entity("s1", updatedAt = 2L, deletedAt = 2L, syncedAt = null)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "OWNER"),
            )

            repo.syncNow(uid)

            assertTrue(remoteShared.pushed.containsKey("s1"))
        }

    @Test
    fun `pushPending still pushes an editor's ordinary content edit (no tombstone)`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remoteShared = FakeRemoteSharedNotesDataSource()
            val repo = create(noteDao = noteDao, remoteShared = remoteShared)
            remoteShared.store(sharedRemote("s1", updatedAt = 1L, myRole = "EDITOR"))
            noteDao.upsert(
                entity("s1", title = "edited", updatedAt = 2L, deletedAt = null, syncedAt = null)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "EDITOR"),
            )

            repo.syncNow(uid)

            assertTrue(remoteShared.pushed.containsKey("s1"))
        }

    @Test
    fun `mergeRemoteShared evicts a non-owner note removed from the member set`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val repo = create(noteDao = noteDao)
            noteDao.upsert(
                entity("s1", syncedAt = 1L)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "EDITOR"),
            )

            repo.syncNow(uid) // remote snapshot has no shared notes -> removed

            assertNull(noteDao.getById("s1"))
        }

    @Test
    fun `mergeRemoteShared keeps an owner note absent from the snapshot`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val repo = create(noteDao = noteDao)
            noteDao.upsert(
                entity("s1", syncedAt = 1L)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "OWNER"),
            )

            repo.syncNow(uid)

            assertNotNull(noteDao.getById("s1"))
        }

    @Test
    fun `mergeRemoteShared rolls back unsynced edits when the role is downgraded below editor`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val repo = create(noteDao = noteDao)
            // Local has newer, unsynced edits but the remote role is now VIEWER.
            noteDao.upsert(
                entity("s1", title = "local-edit", updatedAt = 100L, syncedAt = null)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "EDITOR"),
            )

            // Drive the merge directly to isolate it from the push step.
            repo.mergeRemoteShared(
                uid,
                listOf(sharedRemote("s1", updatedAt = 5L, myRole = "VIEWER", title = "remote")),
            )

            val local = noteDao.getById("s1")
            assertEquals("remote", local?.title)
            assertEquals("VIEWER", local?.myRole)
        }

    @Test
    fun `mergeRemote does not clobber a shared note with a stale private tombstone`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val repo = create(noteDao = noteDao, remote = remote)
            noteDao.upsert(
                entity("s1", updatedAt = 1L, syncedAt = 1L)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "OWNER"),
            )
            // Private subtree still holds a tombstone for the same id left behind on share.
            remote.store(
                RemoteNote(id = "s1", title = "old", content = "old", updatedAt = 50L, deletedAt = 50L),
            )

            repo.syncNow(uid)

            assertNull(noteDao.getById("s1")?.deletedAt)
            assertEquals(NoteEntity.SHARE_STATE_SHARED, noteDao.getById("s1")?.shareState)
        }

    private fun imageRow(
        imageId: String,
        noteId: String,
        status: ImageStatus,
        driveFileId: String? = "drive-$imageId",
        ownerUid: String? = "owner-x",
    ) = NoteImageEntity(
        imageId = imageId,
        noteId = noteId,
        ownerUid = ownerUid,
        localPath = null,
        driveFileId = driveFileId,
        status = status,
        width = 10,
        height = 10,
    )

    @Test
    fun `mergeRemoteShared marks a vanished live shared note's images ACCESS_LOST`() =
        runTest {
            // A shared note we're a live member of dropping out of the membership-filtered snapshot
            // means our access was revoked — protect the owner's image rows instead of deleting them.
            val noteDao = SyncFakeNoteDao()
            val images = SyncFakeNoteImageDao()
            val repo = create(noteDao = noteDao, noteImageDao = images)
            noteDao.upsert(
                entity("s1", syncedAt = 1L) // live: deletedAt == null
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "EDITOR"),
            )
            images.upsert(imageRow("img-1", "s1", ImageStatus.UPLOADED))

            repo.mergeRemoteShared(uid, emptyList()) // s1 removed from the member set

            assertNull(noteDao.getById("s1"))
            assertEquals(ImageStatus.ACCESS_LOST, images.byId("img-1")?.status)
        }

    @Test
    fun `mergeRemoteShared leaves images alone for a delete-for-all tombstone`() =
        runTest {
            // A genuine document delete arrives as an in-snapshot tombstone (we're still a member);
            // it must NOT mark images ACCESS_LOST — the normal orphan flow reclaims them later.
            val noteDao = SyncFakeNoteDao()
            val images = SyncFakeNoteImageDao()
            val repo = create(noteDao = noteDao, noteImageDao = images)
            noteDao.upsert(
                entity("s1", updatedAt = 1L, syncedAt = 1L)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "EDITOR"),
            )
            images.upsert(imageRow("img-1", "s1", ImageStatus.UPLOADED))

            repo.mergeRemoteShared(uid, listOf(sharedRemote("s1", updatedAt = 50L, deletedAt = 50L)))

            assertEquals(ImageStatus.UPLOADED, images.byId("img-1")?.status)
        }

    @Test
    fun `mergeRemoteShared restores ACCESS_LOST images status-aware when access is regained`() =
        runTest {
            // s1 was evicted earlier; its image rows survived as ACCESS_LOST. Regaining access flips
            // them back by status: a real Drive file -> UPLOADED, a never-uploaded local -> LOCAL_ONLY.
            val noteDao = SyncFakeNoteDao()
            val images = SyncFakeNoteImageDao()
            val repo = create(noteDao = noteDao, noteImageDao = images)
            images.upsert(imageRow("uploaded", "s1", ImageStatus.ACCESS_LOST, driveFileId = "drive-1"))
            images.upsert(imageRow("localonly", "s1", ImageStatus.ACCESS_LOST, driveFileId = null))

            repo.mergeRemoteShared(uid, listOf(sharedRemote("s1")))

            assertEquals(ImageStatus.UPLOADED, images.byId("uploaded")?.status)
            assertEquals(ImageStatus.LOCAL_ONLY, images.byId("localonly")?.status)
        }

    @Test
    fun `a private note deleted from the trash does not come back on the next sync`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val repo = create(noteDao = noteDao, remote = remote)
            noteDao.upsert(entity("p1", updatedAt = 50L, deletedAt = 50L, syncedAt = 60L))
            remote.store(RemoteNote(id = "p1", title = "t", content = "c", updatedAt = 50L, deletedAt = 50L))

            repo.permanentlyDelete(uid, listOf(NoteId("p1")))
            repo.syncNow(uid)

            assertNull(noteDao.getById("p1"))
        }

    @Test
    fun `an owner's shared note deleted from the trash does not come back on the next sync`() =
        runTest {
            val noteDao = SyncFakeNoteDao()
            val remoteShared = FakeRemoteSharedNotesDataSource()
            val repo = create(noteDao = noteDao, remoteShared = remoteShared)
            noteDao.upsert(
                entity("s1", updatedAt = 50L, deletedAt = 50L, syncedAt = 60L)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "OWNER"),
            )
            remoteShared.store(sharedRemote("s1", updatedAt = 50L, deletedAt = 50L, myRole = "OWNER"))

            repo.permanentlyDelete(uid, listOf(NoteId("s1")))
            repo.syncNow(uid)

            assertNull(noteDao.getById("s1"))
        }

    @Test
    fun `an editor deleting a shared note from the trash leaves it, the note stays for the others`() =
        runTest {
            // An editor's trash tombstone never reached the cloud (delete-for-all is manager-only).
            val noteDao = SyncFakeNoteDao()
            val remoteShared = FakeRemoteSharedNotesDataSource()
            val repo = create(noteDao = noteDao, remoteShared = remoteShared)
            noteDao.upsert(
                entity("s1", updatedAt = 50L, deletedAt = 50L, syncedAt = null)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "EDITOR"),
            )
            val owner = RemoteShareMember(role = "OWNER", displayName = "o", email = "o@x.io", joinedAt = 1L)
            remoteShared.store(sharedRemote("s1", updatedAt = 40L, extraMembers = mapOf("owner-x" to owner)))

            repo.permanentlyDelete(uid, listOf(NoteId("s1")))
            repo.syncNow(uid)

            assertNull(noteDao.getById("s1"))
            assertEquals(1, remoteShared.fetchAll("owner-x").size)
        }

    @Test
    fun `a shared note already deleted in the cloud still leaves the trash, with the rest of the batch`() =
        runTest {
            // Another member (or the owner's other device) deleted the document; the rules deny a second delete.
            val noteDao = SyncFakeNoteDao()
            val remote = FakeRemoteNotesDataSource()
            val repo = create(noteDao = noteDao, remote = remote)
            noteDao.upsert(
                entity("s1", updatedAt = 50L, deletedAt = 50L, syncedAt = 60L)
                    .copy(shareState = NoteEntity.SHARE_STATE_SHARED, myRole = "OWNER"),
            )
            noteDao.upsert(entity("p1", updatedAt = 50L, deletedAt = 50L, syncedAt = 60L))
            remote.store(RemoteNote(id = "p1", updatedAt = 50L, deletedAt = 50L))

            val result = repo.permanentlyDelete(uid, listOf(NoteId("s1"), NoteId("p1")))
            repo.syncNow(uid)

            assertTrue(result.isSuccess)
            assertNull(noteDao.getById("s1"))
            assertNull(noteDao.getById("p1"))
        }
}

private class SyncTestClock(
    var now: Long,
) : Clock {
    override fun nowMs(): Long = now
}

private class FakeRemoteNotesDataSource : RemoteNotesDataSource {
    private val notes = linkedMapOf<String, RemoteNote>()
    private val flow = MutableStateFlow(emptyList<RemoteNote>())
    val uploaded = linkedMapOf<String, RemoteNote>()
    var purgedThreshold: Long? = null

    fun store(note: RemoteNote) {
        notes[note.id] = note
    }

    fun emit(remoteNotes: List<RemoteNote>) {
        flow.value = remoteNotes
    }

    override suspend fun fetchAll(uid: String): List<RemoteNote> = notes.values.toList()

    override suspend fun upsertAll(uid: String, notes: List<RemoteNote>) {
        notes.forEach { note ->
            this.notes[note.id] = note
            uploaded[note.id] = note
        }
    }

    override fun observeNotes(uid: String): Flow<List<RemoteNote>> = flow

    override suspend fun deleteOlderTombstones(uid: String, threshold: Long): Int {
        purgedThreshold = threshold
        val stale = notes.values.filter { it.deletedAt != null && it.deletedAt < threshold }.map { it.id }
        stale.forEach { notes.remove(it) }
        return stale.size
    }

    override suspend fun deleteByIds(uid: String, ids: List<String>) {
        ids.forEach { notes.remove(it) }
    }

    val manifestWrites = mutableListOf<Triple<String, String, app.tessera.data.remote.RemoteImageRef?>>()

    override suspend fun updateImageManifest(
        uid: String,
        noteId: String,
        imageId: String,
        ref: app.tessera.data.remote.RemoteImageRef?,
    ) {
        manifestWrites += Triple(noteId, imageId, ref)
    }
}

private class SyncFakeNoteDao : NoteDao {
    private val notes = linkedMapOf<String, NoteEntity>()
    private val activeFlow = MutableStateFlow(emptyList<NoteEntity>())

    override fun observeActive(): Flow<List<NoteEntity>> = activeFlow

    override fun observeArchived(): Flow<List<NoteEntity>> = MutableStateFlow(emptyList())

    override fun observeDeleted(): Flow<List<NoteEntity>> = MutableStateFlow(emptyList())

    override fun observeShared(): Flow<List<NoteEntity>> = MutableStateFlow(emptyList())

    override fun observeById(id: String): Flow<NoteEntity?> = MutableStateFlow(notes[id])

    override suspend fun getById(id: String): NoteEntity? = notes[id]

    override suspend fun getAll(): List<NoteEntity> = notes.values.toList()

    override fun search(query: String): Flow<List<NoteEntity>> = activeFlow

    override suspend fun upsert(note: NoteEntity) {
        notes[note.id] = note
        emitActive()
    }

    override suspend fun upsertAll(notes: List<NoteEntity>) {
        notes.forEach { this.notes[it.id] = it }
        emitActive()
    }

    override suspend fun softDelete(id: String, ts: Long) {
        notes[id]?.let { notes[id] = it.copy(deletedAt = ts, updatedAt = ts, syncedAt = null) }
        emitActive()
    }

    override suspend fun restore(id: String, ts: Long) {
        notes[id]?.let { notes[id] = it.copy(deletedAt = null, updatedAt = ts, syncedAt = null) }
        emitActive()
    }

    override suspend fun setPinned(id: String, pinned: Boolean, ts: Long) {
        notes[id]?.let { notes[id] = it.copy(isPinned = pinned, updatedAt = ts, syncedAt = null) }
        emitActive()
    }

    override suspend fun setArchived(id: String, archived: Boolean, ts: Long) {
        notes[id]?.let { notes[id] = it.copy(isArchived = archived, updatedAt = ts, syncedAt = null) }
        emitActive()
    }

    override suspend fun setShareState(id: String, shareState: String, myRole: String?) {
        notes[id]?.let { notes[id] = it.copy(shareState = shareState, myRole = myRole) }
        emitActive()
    }

    override suspend fun adoptOwnerAndShareState(
        id: String,
        ownerId: String,
        shareState: String,
        myRole: String?,
    ) {
        notes[id]?.let {
            notes[id] = it.copy(ownerId = ownerId, shareState = shareState, myRole = myRole)
        }
        emitActive()
    }

    override suspend fun purgeOldTombstones(threshold: Long): Int {
        val stale = notes.values.filter { it.deletedAt != null && it.deletedAt < threshold }.map { it.id }
        stale.forEach { notes.remove(it) }
        emitActive()
        return stale.size
    }

    override suspend fun hardDelete(id: String) {
        notes.remove(id)
        emitActive()
    }

    override suspend fun getPendingSync(): List<NoteEntity> = notes.values.filter { it.syncedAt == null }

    override suspend fun getSharedNotes(): List<NoteEntity> =
        notes.values.filter { it.shareState == NoteEntity.SHARE_STATE_SHARED }

    override suspend fun markSynced(id: String, ts: Long, updatedAt: Long) {
        notes[id]?.takeIf { it.updatedAt == updatedAt }?.let { notes[id] = it.copy(syncedAt = ts) }
    }

    override suspend fun markPendingSync(id: String, ts: Long) {
        notes[id]?.let { notes[id] = it.copy(syncedAt = null, updatedAt = ts) }
        emitActive()
    }

    override suspend fun getCurrentOwnerId(): String? = notes.values.firstOrNull { it.ownerId != null }?.ownerId

    override suspend fun hasForeignNotes(uid: String): Boolean = false

    override suspend fun adoptLocalNotes(uid: String) {
        notes.entries.forEach { e ->
            if (e.value.ownerId == null) e.setValue(e.value.copy(ownerId = uid, syncedAt = null))
        }
        emitActive()
    }

    override suspend fun reassignAllNotes(uid: String) {
        notes.entries.forEach { e -> e.setValue(e.value.copy(ownerId = uid, syncedAt = null)) }
        emitActive()
    }

    override suspend fun deleteByOwner(uid: String) {
        val ids = notes.values.filter { it.ownerId == uid }.map { it.id }
        ids.forEach { notes.remove(it) }
        emitActive()
    }

    private fun emitActive() {
        activeFlow.value =
            notes.values
                .filter { it.deletedAt == null }
                .sortedWith(compareByDescending<NoteEntity> { it.isPinned }.thenByDescending { it.updatedAt })
    }
}

private class SyncFakeTagDao : TagDao {
    private val tagsByName = linkedMapOf<String, TagEntity>()
    private val tagIdsByNote = mutableMapOf<String, MutableSet<String>>()

    override fun observeAll(): Flow<List<TagEntity>> = MutableStateFlow(tagsByName.values.toList())

    override suspend fun insertTags(tags: List<TagEntity>) {
        tags.forEach { tagsByName.putIfAbsent(it.name, it) }
    }

    override suspend fun findByNames(names: List<String>): List<TagEntity> = names.mapNotNull(tagsByName::get)

    override fun observeAppearances(): Flow<List<TagEntity>> =
        MutableStateFlow(tagsByName.values.filter { it.color != null || it.icon != null })

    override suspend fun getPendingSync(): List<TagEntity> =
        tagsByName.values.filter { it.syncedAt == null && it.updatedAt > 0 }

    override suspend fun markSynced(name: String, ts: Long, updatedAt: Long) {
        tagsByName[name]?.takeIf { it.updatedAt == updatedAt }?.let { tagsByName[name] = it.copy(syncedAt = ts) }
    }

    override suspend fun updateAppearance(name: String, color: String?, icon: String?, updatedAt: Long, syncedAt: Long?) {
        tagsByName[name]?.let { tagsByName[name] = it.copy(color = color, icon = icon, updatedAt = updatedAt, syncedAt = syncedAt) }
    }

    override suspend fun linkTagsToNote(refs: List<NoteTagCrossRef>) {
        refs.forEach { ref -> tagIdsByNote.getOrPut(ref.noteId) { linkedSetOf() }.add(ref.tagId) }
    }

    override suspend fun clearTagsForNote(noteId: String) {
        tagIdsByNote.remove(noteId)
    }

    override suspend fun tagsForNote(noteId: String): List<String> =
        tagIdsByNote[noteId].orEmpty().mapNotNull { id -> tagsByName.values.firstOrNull { it.id == id }?.name }

    override fun observeTagsForNote(noteId: String): Flow<List<String>> = MutableStateFlow(emptyList())

    override fun observeAllCrossRefs(): Flow<List<NoteTagCrossRef>> = MutableStateFlow(emptyList())
}

private class SyncFakeFolderDao : app.tessera.data.local.dao.FolderDao {
    private val folders = linkedMapOf<String, app.tessera.data.local.entity.FolderEntity>()
    private val assignments = mutableMapOf<String, String>()

    override fun observeAll(): Flow<List<app.tessera.data.local.entity.FolderEntity>> =
        MutableStateFlow(folders.values.filter { it.deletedAt == null })

    override suspend fun getById(id: String) = folders[id]

    override suspend fun upsert(folder: app.tessera.data.local.entity.FolderEntity) {
        folders[folder.id] = folder
    }

    override suspend fun softDelete(id: String, ts: Long) {
        folders[id]?.let { folders[id] = it.copy(deletedAt = ts, updatedAt = ts, syncedAt = null) }
    }

    override suspend fun hardDelete(id: String) {
        folders.remove(id)
    }

    override suspend fun update(id: String, name: String, color: String?, icon: String?, ts: Long) {
        folders[id]?.let {
            folders[id] = it.copy(name = name, color = color, icon = icon, updatedAt = ts, syncedAt = null)
        }
    }

    override fun observeAllAssignments(): Flow<List<app.tessera.data.local.entity.NoteFolderCrossRef>> =
        MutableStateFlow(assignments.map { (noteId, folderId) ->
            app.tessera.data.local.entity.NoteFolderCrossRef(noteId, folderId)
        })

    override suspend fun liftSubfolders(parentId: String, ts: Long) {
        folders.values.filter { it.parentId == parentId && it.deletedAt == null }.forEach {
            folders[it.id] = it.copy(parentId = null, position = null, updatedAt = ts, syncedAt = null)
        }
    }

    override suspend fun updatePlacement(id: String, parentId: String?, position: Double, ts: Long) {
        folders[id]?.let {
            folders[id] = it.copy(parentId = parentId, position = position, updatedAt = ts, syncedAt = null)
        }
    }

    override suspend fun getPendingSync() = folders.values.filter { it.syncedAt == null }
    override suspend fun markSynced(id: String, ts: Long, updatedAt: Long) {
        folders[id]?.takeIf { it.updatedAt == updatedAt }?.let { folders[id] = it.copy(syncedAt = ts) }
    }

    override suspend fun purgeOldTombstones(threshold: Long): Int {
        val gone = folders.values.filter { it.deletedAt != null && it.deletedAt < threshold }
        gone.forEach { folders.remove(it.id) }
        return gone.size
    }

    override suspend fun assignNote(ref: app.tessera.data.local.entity.NoteFolderCrossRef) {
        assignments[ref.noteId] = ref.folderId
    }

    override suspend fun clearAssignment(noteId: String) {
        assignments.remove(noteId)
    }

    override fun observeFolderForNote(noteId: String): Flow<String?> =
        MutableStateFlow(assignments[noteId])

    override suspend fun folderIdForNote(noteId: String): String? = assignments[noteId]

    override fun observeNotesInFolder(folderId: String): Flow<List<NoteEntity>> =
        MutableStateFlow(emptyList())
}

private class SyncFakeRemoteFoldersDataSource : app.tessera.data.remote.RemoteFoldersDataSource {
    private val folders = linkedMapOf<String, app.tessera.data.remote.RemoteFolder>()
    val uploaded = linkedMapOf<String, app.tessera.data.remote.RemoteFolder>()
    /** Runs while an upsert is "in flight" — lets a test edit a folder locally mid-push. */
    var duringUpsert: suspend () -> Unit = {}

    fun store(folder: app.tessera.data.remote.RemoteFolder) {
        folders[folder.id] = folder
    }

    override suspend fun fetchAll(uid: String) = folders.values.toList()
    override suspend fun upsertAll(uid: String, folders: List<app.tessera.data.remote.RemoteFolder>) {
        duringUpsert()
        folders.forEach { uploaded[it.id] = it; this.folders[it.id] = it }
    }
    override fun observeFolders(uid: String) =
        MutableStateFlow(folders.values.toList())

    override suspend fun deleteOlderTombstones(uid: String, threshold: Long) = 0
}

private class SyncFakeRemoteTagsDataSource : app.tessera.data.remote.RemoteTagsDataSource {
    private val tags = linkedMapOf<String, app.tessera.data.remote.RemoteTag>()
    val uploaded = linkedMapOf<String, app.tessera.data.remote.RemoteTag>()
    var fetchError: Exception? = null
    var upsertError: Exception? = null
    /** Runs while an upsert is "in flight" — lets a test edit the tag locally mid-push. */
    var duringUpsert: suspend () -> Unit = {}

    fun store(tag: app.tessera.data.remote.RemoteTag) {
        tags[tag.name] = tag
    }

    override suspend fun fetchAll(uid: String): List<app.tessera.data.remote.RemoteTag> {
        fetchError?.let { throw it }
        return tags.values.toList()
    }

    override suspend fun upsertAll(uid: String, tags: List<app.tessera.data.remote.RemoteTag>) {
        upsertError?.let { throw it }
        duringUpsert()
        tags.forEach { uploaded[it.name] = it; this.tags[it.name] = it }
    }

    override fun observeTags(uid: String) = MutableStateFlow(tags.values.toList())
}

private class FakeSharedMemberDao : SharedMemberDao {
    val byNote = linkedMapOf<String, List<SharedMemberEntity>>()

    override fun observeForNote(noteId: String): Flow<List<SharedMemberEntity>> =
        MutableStateFlow(byNote[noteId].orEmpty())

    override suspend fun getForNote(noteId: String): List<SharedMemberEntity> = byNote[noteId].orEmpty()

    override fun observeCoParticipants(myUid: String): Flow<List<ShareContactRow>> = flowOf(emptyList())

    override suspend fun upsertAll(members: List<SharedMemberEntity>) {
        members.groupBy { it.noteId }.forEach { (noteId, rows) ->
            byNote[noteId] = (byNote[noteId].orEmpty() + rows).distinctBy { it.uid }
        }
    }

    override suspend fun deleteForNote(noteId: String) {
        byNote.remove(noteId)
    }
}

private class FakeRemoteSharedNotesDataSource : RemoteSharedNotesDataSource {
    private val notes = linkedMapOf<String, RemoteSharedNote>()
    private val flow = MutableStateFlow(emptyList<RemoteSharedNote>())
    val pushed = linkedMapOf<String, RemoteSharedNote>()

    fun store(note: RemoteSharedNote) {
        notes[note.id] = note
    }

    fun emit(remote: List<RemoteSharedNote>) {
        flow.value = remote
    }

    override suspend fun shareNote(ownerUid: String, note: RemoteSharedNote) {
        notes[note.id] = note
    }

    override suspend fun unshareNote(ownerUid: String, privateNote: RemoteNote) {
        notes.remove(privateNote.id)
    }

    override suspend fun addMember(noteId: String, uid: String, member: RemoteShareMember) = Unit
    override suspend fun updateRole(noteId: String, uid: String, role: String) = Unit
    override suspend fun removeMember(noteId: String, uid: String) = Unit

    override suspend fun leaveNote(noteId: String, myUid: String) {
        val note = notes[noteId] ?: return
        notes[noteId] = note.copy(members = note.members - myUid, memberIds = note.memberIds - myUid)
    }

    override suspend fun deleteNote(noteId: String) {
        // Mirrors firestore.rules: deleting a document that is already gone is denied.
        checkNotNull(notes.remove(noteId)) { "permission denied: $noteId is gone" }
    }

    override suspend fun pushSharedNote(note: RemoteSharedNote) {
        pushed[note.id] = note
        // Mirror the real client: content fields only, membership preserved.
        val existing = notes[note.id]
        notes[note.id] =
            existing?.copy(
                title = note.title,
                content = note.content,
                tags = note.tags,
                pinned = note.pinned,
                archived = note.archived,
                updatedAt = note.updatedAt,
                deletedAt = note.deletedAt,
            ) ?: note
    }

    override suspend fun fetchAll(uid: String): List<RemoteSharedNote> =
        notes.values.filter { uid in it.memberIds }

    override fun observeSharedNotes(uid: String): Flow<List<RemoteSharedNote>> = flow

    override suspend fun updateImageManifest(
        noteId: String,
        imageId: String,
        ref: app.tessera.data.remote.RemoteImageRef?,
    ) = Unit
}

private class SyncFakeNoteImageDao : NoteImageDao {
    val rows = linkedMapOf<String, NoteImageEntity>()

    override suspend fun upsert(image: NoteImageEntity) {
        rows[image.imageId] = image
    }

    override suspend fun byId(imageId: String): NoteImageEntity? = rows[imageId]

    override suspend fun byNote(noteId: String): List<NoteImageEntity> =
        rows.values.filter { it.noteId == noteId }

    override suspend fun byOwnerAndStatus(uid: String, status: ImageStatus): List<NoteImageEntity> =
        rows.values.filter { it.ownerUid == uid && it.status == status }

    override suspend fun byOwner(uid: String): List<NoteImageEntity> =
        rows.values.filter { it.ownerUid == uid }

    override suspend fun all(): List<NoteImageEntity> = rows.values.toList()

    override suspend fun backfillOwner(uid: String) {
        rows.entries.forEach { e ->
            if (e.value.ownerUid == null) e.setValue(e.value.copy(ownerUid = uid))
        }
    }

    override suspend fun transition(uid: String, from: ImageStatus, to: ImageStatus) {
        rows.entries.forEach { e ->
            if (e.value.ownerUid == uid && e.value.status == from) e.setValue(e.value.copy(status = to))
        }
    }

    override suspend fun delete(imageId: String) {
        rows.remove(imageId)
    }
}

/**
 * Real in-memory Room (a fake DAO can't reproduce foreign-key actions): a remote change to an
 * existing folder must keep its `note_folders` rows and its subfolders' `parentId`.
 */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class SyncRepositoryRealRoomFolderTest {
    private lateinit var db: app.tessera.data.local.NotesDatabase

    @org.junit.Before
    fun setUp() {
        db = androidx.room.Room.inMemoryDatabaseBuilder(
            androidx.test.core.app.ApplicationProvider.getApplicationContext(),
            app.tessera.data.local.NotesDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @org.junit.After
    fun tearDown() = db.close()

    @org.junit.Test
    fun `remote change of an existing folder keeps its note assignments and subfolder parent`() =
        runTest {
            val remoteFolders = SyncFakeRemoteFoldersDataSource()
            val repo = SyncRepositoryImpl(
                app.tessera.data.local.RoomTransactor(db),
                db.noteDao(),
                db.tagDao(),
                db.folderDao(),
                FakeSharedMemberDao(),
                db.noteImageDao(),
                FakeRemoteNotesDataSource(),
                remoteFolders,
                FakeRemoteSharedNotesDataSource(),
                SyncFakeRemoteTagsDataSource(),
                NoteMapper(),
                SharedNoteMapper(),
                NoteImageMapper(),
                SyncTestClock(1000L),
                JournalSyncer(
                    PassThroughTransactor,
                    app.tessera.test.fakes.FakeJournalDao(),
                    app.tessera.test.fakes.FakeRemoteJournalDataSource(),
                    SyncTestClock(1000L),
                ),
            )
            val dao = db.folderDao()
            dao.upsert(app.tessera.data.local.entity.FolderEntity(id = "p", name = "Work", createdAt = 1L, syncedAt = 1L))
            dao.upsert(app.tessera.data.local.entity.FolderEntity(id = "c", name = "Sub", parentId = "p", createdAt = 1L, syncedAt = 1L))
            dao.assignNote(app.tessera.data.local.entity.NoteFolderCrossRef(noteId = "n1", folderId = "p"))
            remoteFolders.store(
                app.tessera.data.remote.RemoteFolder(
                    id = "p", name = "Work", createdAt = 1L, updatedAt = 50L, color = "red", icon = "lucide:star",
                ),
            )
            remoteFolders.store(
                app.tessera.data.remote.RemoteFolder(id = "c", name = "Sub", parentId = "p", createdAt = 1L, updatedAt = 1L),
            )

            repo.syncNow(uid)

            assertEquals("p", dao.folderIdForNote("n1"))
            assertEquals("p", dao.getById("c")?.parentId)
            assertEquals("red", dao.getById("p")?.color)
        }

    private val uid = UserId("owner-1")
}

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class JournalSyncThroughWorkManagerTest {
    private val uid = UserId("owner-1")
    private val clock = SyncTestClock(1000L)
    private val journalDao = app.tessera.test.fakes.FakeJournalDao()
    private val remoteJournal = app.tessera.test.fakes.FakeRemoteJournalDataSource()
    private val auth = app.tessera.test.fakes.FakeAuthRepository()
    private lateinit var db: app.tessera.data.local.NotesDatabase
    private lateinit var workManager: androidx.work.WorkManager
    private lateinit var context: android.content.Context
    private lateinit var syncRepository: SyncRepositoryImpl

    @org.junit.Before
    fun setUp() {
        context = androidx.test.core.app.ApplicationProvider.getApplicationContext()
        db = androidx.room.Room.inMemoryDatabaseBuilder(context, app.tessera.data.local.NotesDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        syncRepository = SyncRepositoryImpl(
            PassThroughTransactor,
            SyncFakeNoteDao(),
            SyncFakeTagDao(),
            SyncFakeFolderDao(),
            FakeSharedMemberDao(),
            SyncFakeNoteImageDao(),
            FakeRemoteNotesDataSource(),
            SyncFakeRemoteFoldersDataSource(),
            FakeRemoteSharedNotesDataSource(),
            SyncFakeRemoteTagsDataSource(),
            NoteMapper(),
            SharedNoteMapper(),
            NoteImageMapper(),
            clock,
            JournalSyncer(PassThroughTransactor, journalDao, remoteJournal, clock),
        )
        val factory = object : androidx.work.WorkerFactory() {
            override fun createWorker(
                appContext: android.content.Context,
                workerClassName: String,
                workerParameters: androidx.work.WorkerParameters,
            ): androidx.work.ListenableWorker =
                app.tessera.sync.SyncWorker(appContext, workerParameters, syncRepository)
        }
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            androidx.work.Configuration.Builder()
                .setWorkerFactory(factory)
                .setExecutor(androidx.work.testing.SynchronousExecutor())
                .build(),
        )
        workManager = androidx.work.WorkManager.getInstance(context)
        auth.setUser(uid)
    }

    @org.junit.After
    fun tearDown() = db.close()

    private fun syncState(): androidx.work.WorkInfo.State =
        workManager.getWorkInfosForUniqueWork(app.tessera.sync.SyncWorker.UNIQUE_NAME).get().single().state

    private fun awaitFinished(): androidx.work.WorkInfo.State {
        val deadline = System.currentTimeMillis() + 5_000
        while (syncState() == androidx.work.WorkInfo.State.RUNNING && System.currentTimeMillis() < deadline) Thread.sleep(20)
        return syncState()
    }

    private fun meetConstraints() {
        val id = workManager.getWorkInfosForUniqueWork(app.tessera.sync.SyncWorker.UNIQUE_NAME).get().single().id
        androidx.work.testing.WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(id)
    }

    private fun journalRepository() = JournalRepositoryImpl(
        journalDao,
        auth,
        clock,
        app.tessera.sync.WorkManagerSyncScheduler(workManager, auth),
    )

    @org.junit.Test
    fun `a denied journal sync fails the worker and the indicator turns to Error (R69)`() {
        remoteJournal.failure =
            com.google.firebase.firestore.FirebaseFirestoreException(
                "PERMISSION_DENIED",
                com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED,
            )
        kotlinx.coroutines.runBlocking {
            journalDao.upsert(
                app.tessera.data.local.entity.JournalEntryEntity(
                    id = "j1", ownerId = "owner-1", epochDay = 20_000L, minuteOfDay = 540, text = "text",
                    placedAt = 1L, isNew = false, updatedAt = 1L,
                ),
            )
            app.tessera.sync.WorkManagerSyncScheduler(workManager, auth).requestSync()
            meetConstraints()

            assertEquals(androidx.work.WorkInfo.State.FAILED, awaitFinished())
            val manager = app.tessera.sync.SyncManager(
                workManager,
                auth,
                syncRepository,
                app.tessera.data.repository.AccountRepositoryImpl(db.noteDao(), db.journalDao(), db),
                object : app.tessera.core.connectivity.ConnectivityObserver {
                    override val isOnline: Flow<Boolean> = MutableStateFlow(true)
                },
            )
            assertEquals(app.tessera.sync.SyncIndicator.Error(), manager.syncStatus.first())
            assertTrue(remoteJournal.stored("owner-1").isEmpty())
        }
    }

    @org.junit.Test
    fun `finishing an entry offline reaches the cloud once the constraints are met (R83)`() {
        kotlinx.coroutines.runBlocking {
            val repository = journalRepository()
            val id = repository.create(java.time.LocalDate.of(2026, 12, 14), 575)

            repository.finishEdit(id, "Оффлайн запись")

            assertEquals(androidx.work.WorkInfo.State.ENQUEUED, syncState())
            assertTrue(remoteJournal.stored("owner-1").isEmpty())

            meetConstraints()

            assertEquals(androidx.work.WorkInfo.State.SUCCEEDED, awaitFinished())
            assertEquals(listOf("Оффлайн запись"), remoteJournal.stored("owner-1").values.map { it.text })
        }
    }
}
