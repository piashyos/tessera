package app.tessera.ui.editor

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.delay
import app.tessera.domain.model.CoverPhoto
import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderSaveResult
import app.tessera.domain.model.FolderTreeNode
import app.tessera.domain.model.InviteResult
import app.tessera.domain.model.Note
import app.tessera.domain.model.NoteCover
import app.tessera.domain.model.NoteId
import app.tessera.domain.model.ShareMember
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.ShareState
import app.tessera.domain.model.Tag
import app.tessera.domain.model.UserId
import app.tessera.domain.model.UserProfile
import app.tessera.domain.model.toNoteCover
import app.tessera.domain.repository.AuthRepository
import app.tessera.domain.repository.CoverPhotoRepository
import app.tessera.domain.repository.FolderRepository
import app.tessera.domain.repository.NoteImagesRepository
import app.tessera.domain.repository.NotesRepository
import app.tessera.domain.repository.ShareContactsRepository
import app.tessera.data.repository.FakeShareContactsRepository
import app.tessera.domain.model.ShareContact
import app.tessera.domain.repository.SyncRepository
import app.tessera.domain.usecase.ChangeMemberRoleUseCase
import app.tessera.domain.usecase.DeleteNoteUseCase
import app.tessera.domain.usecase.GetNoteUseCase
import app.tessera.domain.usecase.InsertImageUseCase
import app.tessera.domain.usecase.InviteMemberUseCase
import app.tessera.domain.usecase.LeaveSharedNoteUseCase
import app.tessera.domain.usecase.ObserveMembersUseCase
import app.tessera.domain.usecase.ObserveNotesUseCase
import app.tessera.domain.usecase.PermanentlyDeleteNoteUseCase
import app.tessera.domain.usecase.RemoveMemberUseCase
import app.tessera.domain.usecase.ShareNoteUseCase
import app.tessera.domain.usecase.UnshareNoteUseCase
import app.tessera.domain.usecase.UpdateNoteUseCase
import app.tessera.data.images.ImageDownloader
import app.tessera.data.images.NoteImageDecoder
import app.tessera.data.local.dao.NoteImageDao
import app.tessera.data.local.entity.ImageStatus
import app.tessera.data.local.entity.NoteImageEntity
import app.tessera.test.fakes.FakeCoverPhotoRepository
import app.tessera.ui.editor.components.NoteObjectImageSourceFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
class NoteEditorViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads note from savedStateHandle into state`() = runTest(dispatcher.scheduler) {
        val note = sampleNote("note-1", content = "World", tags = listOf("kotlin"))
        val repo = FakeEditorRepository(notes = listOf(note))
        val vm = repo.createViewModel(noteId = "note-1")

        runCurrent()

        val state = vm.state.value
        assertFalse(state.isLoading, "isLoading should be false after load")
        assertEquals("World", state.content)
        assertEquals(listOf("kotlin"), state.tags)
        assertTrue(state.isPinned == note.isPinned)
    }

    @Test
    fun `no state shows the content before the note is loaded`() = runTest(dispatcher.scheduler) {
        val vm = FakeEditorRepository(notes = listOf(sampleNote("n", content = "x"))).createViewModel("n")
        val seen = mutableListOf<NoteEditorState>()
        assertTrue(vm.state.value.isLoading)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect { seen += it } }
        runCurrent()

        assertTrue(seen.first().isLoading)
        assertTrue(
            seen.none { it.content.isNotEmpty() && it.isLoading },
            "no state shows the content while the note is loading",
        )
        assertFalse(vm.state.value.isLoading)
        assertEquals("x", vm.state.value.content)
        job.cancel()
    }

    private fun waitFor(what: String, cond: () -> Boolean, pump: () -> Unit = {}) {
        val end = System.currentTimeMillis() + 5_000
        while (!cond()) {
            check(System.currentTimeMillis() < end) { "timed out: $what" }
            pump()
            Thread.sleep(10)
        }
    }

    @Test
    fun `open reads the bounds of the note images before the content is shown`() = runTest(dispatcher.scheduler) {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val dao = RecordingImageDao(gate)
        val note = sampleNote("n", content = "a\n\n![](tessera-img://abc?w=50)\n\n![](tessera-img://def)")
        val vm = FakeEditorRepository(notes = listOf(note)).createViewModel("n", imageDao = dao)
        runCurrent()
        waitFor("the prefetch reached the table", { dao.byIdCalls.isNotEmpty() })
        assertEquals(listOf("abc"), dao.byIdCalls.toList(), "the first image is being looked up")
        assertTrue(vm.state.value.isLoading, "no content while the bounds are read")
        assertEquals("", vm.state.value.content)

        gate.complete(Unit)
        waitFor("the note is shown", { !vm.state.value.isLoading }, pump = { runCurrent() })
        assertEquals(listOf("abc", "def"), dao.byIdCalls.toList())
        assertEquals(note.content, vm.state.value.content)
    }

    @Test
    fun `a flush while the bounds are read does not delete the note as a blank one`() = runTest(dispatcher.scheduler) {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val dao = RecordingImageDao(gate)
        val note = sampleNote("n", content = "a\n\n![](tessera-img://abc)")
        val repo = FakeEditorRepository(notes = listOf(note))
        val vm = repo.createViewModel("n", imageDao = dao)
        runCurrent()
        waitFor("the prefetch reached the table", { dao.byIdCalls.isNotEmpty() })

        vm.flush() // Back in the window: the content of the state is still empty, the note must not be taken for a blank one
        runCurrent()
        assertEquals(emptyList<NoteId>(), repo.deleteCalls)
        assertEquals(emptyList<NoteId>(), repo.permanentDeleteEverywhereCalls)

        gate.complete(Unit)
        waitFor("the note is shown", { !vm.state.value.isLoading }, pump = { runCurrent() })
        assertEquals(note.content, vm.state.value.content)
        assertEquals(emptyList<NoteId>(), repo.deleteCalls)
        assertEquals(emptyList<NoteId>(), repo.permanentDeleteEverywhereCalls)
    }

    @Test
    fun `a note without images reads no bounds`() = runTest(dispatcher.scheduler) {
        val dao = RecordingImageDao()
        val plain = FakeEditorRepository(notes = listOf(sampleNote("p", content = "text"))).createViewModel("p", imageDao = dao)
        runCurrent()
        assertFalse(plain.state.value.isLoading)
        assertEquals(emptyList<String>(), dao.byIdCalls.toList())
    }

    @Test
    fun `an edit undone after a flush still writes the last state, not the one the flush wrote`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("n", content = "abc")))
        val created = repo.createViewModel("n")
        val store = androidx.lifecycle.ViewModelStore()
        val vm = androidx.lifecycle.ViewModelProvider(store, object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = created as T
        })[NoteEditorViewModel::class.java]
        runCurrent()
        repo.writeDelayMs = 200

        vm.onContentChange("abcX")
        vm.flush() // writes "abcX" and sleeps in the write
        runCurrent()
        vm.onContentChange("abc") // undone to the text the note was opened with
        store.clear() // back: onCleared saves what is pending
        advanceTimeBy(2_000)
        runCurrent()

        assertEquals(listOf("abcX", "abc"), repo.updateCalls.map { it.content })
    }

    @Test
    fun `writes do not overlap and the later one compares with what the earlier one wrote`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("n", content = "abc")))
        val vm = repo.createViewModel("n")
        runCurrent()
        repo.writeDelayMs = 200

        vm.onContentChange("abcX")
        vm.flush()
        runCurrent()
        vm.onContentChange("abc")
        vm.flush()
        advanceTimeBy(2_000)
        runCurrent()

        assertEquals(listOf("abcX", "abc"), repo.updateCalls.map { it.content })
    }

    @Test
    fun `a delete during a running write waits for it, so the write cannot bring the note back`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("n", content = "abc")))
        val vm = repo.createViewModel("n")
        runCurrent()
        repo.writeDelayMs = 200

        vm.onContentChange("abcX")
        vm.flush()
        runCurrent() // the write is running (it upserts at its end)
        vm.delete()
        advanceTimeBy(2_000)
        runCurrent()

        assertEquals(listOf("update", "delete"), repo.log)
    }

    @Test
    fun `leaving during a running write waits for it as well`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sharedNote("n", ShareRole.EDITOR, owner = "someone-else").copy(content = "abc")))
        val vm = repo.createViewModel("n")
        runCurrent()
        repo.writeDelayMs = 200

        vm.onContentChange("abcX")
        vm.flush()
        runCurrent()
        vm.leave()
        advanceTimeBy(2_000)
        runCurrent()

        assertEquals(listOf("update", "leave"), repo.log)
    }

    @Test
    fun `content change schedules autosave with 500ms debounce`() =
        runTest(dispatcher.scheduler) {
            val note = sampleNote("note-2", content = "Old")
            val repo = FakeEditorRepository(notes = listOf(note))
            val vm = repo.createViewModel(noteId = "note-2")
            runCurrent()

            vm.onContentChange("New Content")

            advanceTimeBy(499)
            assertTrue(repo.updateCalls.isEmpty(), "No updateNote expected before debounce fires")

            advanceTimeBy(1)
            runCurrent()
            assertEquals(1, repo.updateCalls.size, "Exactly one updateNote expected after debounce")
            assertEquals("New Content", repo.updateCalls.first().content)
        }

    @Test
    fun `rapid content changes collapse to single updateNote with latest value`() =
        runTest(dispatcher.scheduler) {
            val note = sampleNote("note-3")
            val repo = FakeEditorRepository(notes = listOf(note))
            val vm = repo.createViewModel(noteId = "note-3")
            runCurrent()

            vm.onContentChange("v1")
            advanceTimeBy(100)
            vm.onContentChange("v2")
            advanceTimeBy(100)
            vm.onContentChange("v3")

            advanceTimeBy(499)
            assertTrue(repo.updateCalls.isEmpty(), "Debounce should still be pending")

            advanceTimeBy(1)
            runCurrent()
            assertEquals(1, repo.updateCalls.size, "Only one updateNote for all rapid changes")
            assertEquals("v3", repo.updateCalls.first().content)
        }

    @Test
    fun `flush cancels debounce and persists immediately`() = runTest(dispatcher.scheduler) {
        val note = sampleNote("note-5", content = "Body")
        val repo = FakeEditorRepository(notes = listOf(note))
        val vm = repo.createViewModel(noteId = "note-5")
        runCurrent()

        vm.onContentChange("Updated content")
        advanceTimeBy(100)
        assertTrue(repo.updateCalls.isEmpty())

        vm.flush()
        runCurrent()

        assertEquals(1, repo.updateCalls.size, "flush should persist immediately")
        assertEquals("Updated content", repo.updateCalls.first().content)

        advanceTimeBy(500)
        runCurrent()
        assertEquals(1, repo.updateCalls.size, "No additional save after flush cancels debounce")
    }

    @Test
    fun `leaving with blank content permanently deletes the note everywhere`() =
        runTest(dispatcher.scheduler) {
            // Emptying an existing note must remove it everywhere (cloud + local), not persist a
            // blank draft. A local-only delete leaves the remote copy, which the next pull
            // resurrects with the old title — the exact bug this guards against.
            val note = sampleNote("note-5b", content = "Also clear")
            val repo = FakeEditorRepository(notes = listOf(note))
            val vm = repo.createViewModel(noteId = "note-5b", currentUser = "me")
            runCurrent()

            vm.onContentChange("")
            vm.flushAndLeave()
            runCurrent()

            assertEquals(
                listOf(NoteId("note-5b")),
                repo.permanentDeleteEverywhereCalls,
                "blank content must route through the permanent delete-everywhere path",
            )
            assertTrue(
                repo.updateCalls.none { it.isBlankDraft() },
                "blank content must NOT be persisted as a draft via updateNote",
            )
        }

    @Test
    fun `leaving a shared note blank does not delete it for its members`() =
        runTest(dispatcher.scheduler) {
            val repo = FakeEditorRepository(notes = listOf(sharedNote("shared-blank", ShareRole.OWNER, owner = "me")))
            val vm = repo.createViewModel(noteId = "shared-blank", currentUser = "me")
            runCurrent()

            vm.onContentChange("")
            vm.flushAndLeave()
            runCurrent()

            assertTrue(repo.permanentDeleteEverywhereCalls.isEmpty())
            assertTrue(repo.updateCalls.isEmpty())
        }

    @Test
    fun `a note shared during the visit and left blank is not deleted for its members`() =
        runTest(dispatcher.scheduler) {
            val repo = FakeEditorRepository(notes = listOf(sampleNote("s", owner = "me")))
            val vm = repo.createViewModel(noteId = "s", currentUser = "me")
            runCurrent()
            vm.makeShared()
            runCurrent()

            vm.onContentChange("")
            vm.flushAndLeave()
            runCurrent()

            assertEquals(emptyList<NoteId>(), repo.permanentDeleteEverywhereCalls)
        }

    @Test
    fun `a note made private during the visit and left blank is deleted`() =
        runTest(dispatcher.scheduler) {
            val repo = FakeEditorRepository(notes = listOf(sharedNote("u", ShareRole.OWNER, owner = "me")))
            repo.membersFlow.value = listOf(member("me", ShareRole.OWNER))
            val vm = repo.createViewModel(noteId = "u", currentUser = "me")
            runCurrent()
            vm.unshare()
            runCurrent()

            vm.onContentChange("")
            vm.flushAndLeave()
            runCurrent()

            assertEquals(listOf(NoteId("u")), repo.permanentDeleteEverywhereCalls)
        }

    // --- The store's tag order (V3), viewers (V4) ---

    @Test
    fun `after an added tag is saved, an edit from outside is shown and Back does not write over it`() =
        runTest(dispatcher.scheduler) {
            val repo = FakeEditorRepository(notes = listOf(sampleNote("t", content = "Body", tags = listOf("work"))))
            val vm = repo.createViewModel(noteId = "t")
            runCurrent()
            vm.onAddTag("ideas")
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(1, repo.updateCalls.size)

            repo.pushRemote(sampleNote("t", content = "Body from another device", tags = listOf("ideas", "work")).copy(updatedAt = 5L))
            runCurrent()
            assertEquals("Body from another device", vm.state.value.content)

            vm.flushAndLeave()
            runCurrent()
            assertEquals(1, repo.updateCalls.size, "nothing of ours was pending: Back writes nothing")
        }

    @Test
    fun `a viewer changes neither the tags nor the pin`() = runTest(dispatcher.scheduler) {
        val note = sharedNote("v", ShareRole.VIEWER, owner = "alice").copy(tags = listOf(Tag("work")))
        val repo = FakeEditorRepository(notes = listOf(note))
        repo.membersFlow.value = listOf(member("alice", ShareRole.OWNER), member("me", ShareRole.VIEWER))
        val vm = repo.createViewModel(noteId = "v", currentUser = "me")
        runCurrent()

        vm.onAddTag("ideas")
        vm.onRemoveTag("work")
        vm.onTogglePin()
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(listOf("work"), vm.state.value.tags)
        assertFalse(vm.state.value.isPinned)
        assertTrue(repo.updateCalls.isEmpty())
    }

    @Test
    fun `the note's cover is loaded into the state`() = runTest(dispatcher.scheduler) {
        val cover = samplePhoto().toNoteCover()
        val vm = FakeEditorRepository(notes = listOf(sampleNote("c", cover = cover))).createViewModel("c")
        runCurrent()

        assertEquals(cover, vm.state.value.cover)
    }

    @Test
    fun `a cover set and then text typed are both stored`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("c", content = "abc")))
        val vm = repo.createViewModel("c")
        runCurrent()

        vm.onSetCover(samplePhoto())
        vm.onContentChange("abcd")
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(1, repo.updateCalls.size)
        assertEquals("abcd", repo.updateCalls.single().content)
        assertEquals(samplePhoto().toNoteCover(), repo.updateCalls.single().cover)
    }

    @Test
    fun `text typed and then a cover set are both stored`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("c", content = "abc")))
        val vm = repo.createViewModel("c")
        runCurrent()

        vm.onContentChange("abcd")
        vm.onSetCover(samplePhoto())
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(1, repo.updateCalls.size)
        assertEquals("abcd", repo.updateCalls.single().content)
        assertEquals(samplePhoto().toNoteCover(), repo.updateCalls.single().cover)
    }

    @Test
    fun `a changed cover alone is written`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("c", content = "abc")))
        val vm = repo.createViewModel("c")
        runCurrent()

        vm.onSetCover(samplePhoto())
        assertEquals(samplePhoto().toNoteCover(), vm.state.value.cover)
        advanceTimeBy(499)
        assertTrue(repo.updateCalls.isEmpty())
        advanceTimeBy(1)
        runCurrent()

        assertEquals(1, repo.updateCalls.size)
        assertEquals("abc", repo.updateCalls.single().content)
        assertEquals(samplePhoto().toNoteCover(), repo.updateCalls.single().cover)
    }

    @Test
    fun `the same cover set again writes nothing`() = runTest(dispatcher.scheduler) {
        val cover = samplePhoto().toNoteCover()
        val repo = FakeEditorRepository(notes = listOf(sampleNote("c", content = "abc", cover = cover)))
        val vm = repo.createViewModel("c")
        runCurrent()

        vm.onSetCover(samplePhoto())
        advanceTimeBy(1_000)
        runCurrent()

        assertTrue(repo.updateCalls.isEmpty())
    }

    @Test
    fun `removing the cover stores a note without one`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("c", content = "abc", cover = samplePhoto().toNoteCover())))
        val vm = repo.createViewModel("c")
        runCurrent()

        vm.onRemoveCover()
        assertEquals(null, vm.state.value.cover)
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(1, repo.updateCalls.size)
        assertEquals(null, repo.updateCalls.single().cover)
    }

    @Test
    fun `setting a cover reports the download, and it outlives the screen`() = runTest(dispatcher.scheduler) {
        val covers = FakeCoverPhotoRepository()
        val repo = FakeEditorRepository(notes = listOf(sampleNote("c", content = "abc")))
        val created = repo.createViewModel("c", coverPhotoRepository = covers)
        val store = androidx.lifecycle.ViewModelStore()
        val vm = androidx.lifecycle.ViewModelProvider(store, object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = modelClass.cast(created)!!
        })[NoteEditorViewModel::class.java]
        runCurrent()

        vm.onSetCover(samplePhoto())
        store.clear()
        runCurrent()

        assertEquals(listOf(samplePhoto()), covers.downloads)
    }

    @Test
    fun `removing the cover reports no download`() = runTest(dispatcher.scheduler) {
        val covers = FakeCoverPhotoRepository()
        val repo = FakeEditorRepository(notes = listOf(sampleNote("c", content = "abc", cover = samplePhoto().toNoteCover())))
        val vm = repo.createViewModel("c", coverPhotoRepository = covers)
        runCurrent()

        vm.onRemoveCover()
        runCurrent()

        assertTrue(covers.downloads.isEmpty())
    }

    @Test
    fun `a cover from the sync reaches an idle editor`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("c", content = "abc")))
        val vm = repo.createViewModel("c")
        runCurrent()

        val theirs = samplePhoto("theirs").toNoteCover()
        repo.pushRemote(sampleNote("c", content = "abc", cover = theirs).copy(updatedAt = 5L))
        runCurrent()

        assertEquals(theirs, vm.state.value.cover)
    }

    @Test
    fun `a cover removed by the sync reaches an idle editor`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("c", content = "abc", cover = samplePhoto().toNoteCover())))
        val vm = repo.createViewModel("c")
        runCurrent()

        repo.pushRemote(sampleNote("c", content = "abc").copy(updatedAt = 5L))
        runCurrent()

        assertEquals(null, vm.state.value.cover)
    }

    @Test
    fun `a local unsaved cover is not overwritten by a snapshot from the sync`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("c", content = "abc")))
        val vm = repo.createViewModel("c")
        runCurrent()

        vm.onSetCover(samplePhoto("mine"))
        repo.pushRemote(sampleNote("c", content = "abc", cover = samplePhoto("theirs").toNoteCover()).copy(updatedAt = 5L))
        runCurrent()

        assertEquals(samplePhoto("mine").toNoteCover(), vm.state.value.cover)
    }

    @Test
    fun `a viewer cannot set or remove the cover`() = runTest(dispatcher.scheduler) {
        val cover = samplePhoto("old").toNoteCover()
        val note = sharedNote("v", ShareRole.VIEWER, owner = "alice").copy(cover = cover)
        val repo = FakeEditorRepository(notes = listOf(note))
        repo.membersFlow.value = listOf(member("alice", ShareRole.OWNER), member("me", ShareRole.VIEWER))
        val covers = FakeCoverPhotoRepository()
        val vm = repo.createViewModel("v", currentUser = "me", coverPhotoRepository = covers)
        runCurrent()

        vm.onSetCover(samplePhoto("new"))
        assertEquals(cover, vm.state.value.cover)
        vm.onRemoveCover()
        assertEquals(cover, vm.state.value.cover)
        advanceTimeBy(1_000)
        runCurrent()

        assertTrue(repo.updateCalls.isEmpty())
        assertTrue(covers.downloads.isEmpty())
    }

    @Test
    fun `a blank note with a cover is still deleted on the way out`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("c", content = "abc")))
        val vm = repo.createViewModel("c", currentUser = "me")
        runCurrent()

        vm.onContentChange("")
        vm.onSetCover(samplePhoto())
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(repo.updateCalls.isEmpty(), "a blank text is not written on the way")
        vm.flushAndLeave()
        runCurrent()

        assertEquals(listOf(NoteId("c")), repo.permanentDeleteEverywhereCalls)
        assertTrue(repo.updateCalls.isEmpty())
    }

    // --- The note leaves the store while open (V6) ---

    @Test
    fun `a note removed from this device while open is not written back`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sharedNote("g", ShareRole.EDITOR, owner = "alice")))
        repo.membersFlow.value = listOf(member("alice", ShareRole.OWNER), member("me", ShareRole.EDITOR))
        val vm = repo.createViewModel(noteId = "g", currentUser = "me")
        runCurrent()

        repo.evict(NoteId("g")) // removed from the note: the sync drops it
        runCurrent()
        vm.onContentChange("typed after the removal")
        advanceTimeBy(1_000)
        runCurrent()
        vm.flushAndLeave()
        runCurrent()

        assertTrue(repo.updateCalls.isEmpty(), "the note is not brought back")
        assertEquals(null, repo.getNote(NoteId("g")))
        assertTrue(vm.state.value.noteGone, "the screen is told")
        assertTrue(vm.state.value.isReadOnly)
    }

    @Test
    fun `a note deleted for everyone while open is not written back`() = runTest(dispatcher.scheduler) {
        val note = sharedNote("d", ShareRole.EDITOR, owner = "alice")
        val repo = FakeEditorRepository(notes = listOf(note))
        repo.membersFlow.value = listOf(member("alice", ShareRole.OWNER), member("me", ShareRole.EDITOR))
        val vm = repo.createViewModel(noteId = "d", currentUser = "me")
        runCurrent()

        repo.pushRemote(note.copy(deletedAt = 5L, updatedAt = 5L)) // the owner's delete reaches this device as a tombstone
        runCurrent()
        vm.onContentChange("typed after the delete")
        advanceTimeBy(1_000)
        runCurrent()

        assertTrue(repo.updateCalls.isEmpty(), "the note is not taken back out of the trash")
        assertTrue(vm.state.value.noteGone)
    }

    @Test
    fun `a note gone by this screen's own delete or leave is not reported as gone`() = runTest(dispatcher.scheduler) {
        val deleted = FakeEditorRepository(notes = listOf(sampleNote("x", content = "Body")))
        val deleting = deleted.createViewModel(noteId = "x")
        runCurrent()
        deleting.delete()
        runCurrent()
        assertFalse(deleting.state.value.noteGone)

        val left = FakeEditorRepository(notes = listOf(sharedNote("y", ShareRole.EDITOR, owner = "alice")))
        left.membersFlow.value = listOf(member("alice", ShareRole.OWNER), member("me", ShareRole.EDITOR))
        val leaving = left.createViewModel(noteId = "y", currentUser = "me")
        runCurrent()
        leaving.leave()
        runCurrent()
        assertFalse(leaving.state.value.noteGone)
        assertTrue(leaving.state.value.left, "the screen closes")

        val emptied = FakeEditorRepository(notes = listOf(sampleNote("z", content = "Body")))
        val emptying = emptied.createViewModel(noteId = "z")
        runCurrent()
        emptying.onContentChange("")
        emptying.flushAndLeave()
        runCurrent()
        emptied.evict(NoteId("z")) // the blank note's delete reaching the store
        runCurrent()
        assertFalse(emptying.state.value.noteGone)
    }

    @Test
    fun `a note opened from the trash is edited as before`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("tr", content = "old").copy(deletedAt = 3L)))
        val vm = repo.createViewModel(noteId = "tr")
        runCurrent()

        vm.onContentChange("new")
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(listOf("new"), repo.updateCalls.map { it.content })
        assertFalse(vm.state.value.noteGone)
    }

    // --- Leaving the shared note (V8) ---

    @Test
    fun `a failed leave reports it and the editor keeps saving`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sharedNote("l", ShareRole.EDITOR, owner = "alice")))
        repo.membersFlow.value = listOf(member("alice", ShareRole.OWNER), member("me", ShareRole.EDITOR))
        repo.leaveResult = Result.failure(IllegalStateException("PERMISSION_DENIED: Missing or insufficient permissions."))
        val vm = repo.createViewModel(noteId = "l", currentUser = "me")
        runCurrent()

        vm.leave()
        runCurrent()
        assertEquals(ShareError.Leave, vm.state.value.shareError)
        assertFalse(vm.state.value.left, "the screen stays")

        vm.onContentChange("still here")
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(listOf("still here"), repo.updateCalls.map { it.content })
    }

    @Test
    fun `while a leave waits for the server the note cannot be edited, and Leave is not sent twice`() =
        runTest(dispatcher.scheduler) {
            val repo = FakeEditorRepository(notes = listOf(sharedNote("w", ShareRole.EDITOR, owner = "alice")))
            repo.membersFlow.value = listOf(member("alice", ShareRole.OWNER), member("me", ShareRole.EDITOR))
            repo.leaveGate = kotlinx.coroutines.CompletableDeferred()
            val vm = repo.createViewModel(noteId = "w", currentUser = "me")
            runCurrent()

            vm.leave()
            runCurrent()
            assertTrue(vm.state.value.isReadOnly, "typing now would be dropped: the editor does not take it")
            assertFalse(vm.state.value.canEditContent)
            vm.leave()
            runCurrent()
            assertEquals(listOf(NoteId("w")), repo.leaveCalls)

            repo.leaveGate!!.complete(Unit)
            runCurrent()
            assertTrue(vm.state.value.left)
        }

    @Test
    fun `a failed leave gives the editing back`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sharedNote("f", ShareRole.EDITOR, owner = "alice")))
        repo.membersFlow.value = listOf(member("alice", ShareRole.OWNER), member("me", ShareRole.EDITOR))
        repo.leaveResult = Result.failure(IllegalStateException("denied"))
        val vm = repo.createViewModel(noteId = "f", currentUser = "me")
        runCurrent()

        vm.leave()
        runCurrent()

        assertFalse(vm.state.value.isReadOnly)
        assertTrue(vm.state.value.canEditContent)
    }

    // --- A newer version that lands while the note loads (V10) ---

    @Test
    fun `a newer version stored while the bounds are read is the one shown`() = runTest(dispatcher.scheduler) {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val dao = RecordingImageDao(gate)
        val note = sampleNote("n", content = "a\n\n![](tessera-img://abc)")
        val repo = FakeEditorRepository(notes = listOf(note))
        val vm = repo.createViewModel("n", imageDao = dao)
        runCurrent()
        waitFor("the prefetch reached the table", { dao.byIdCalls.isNotEmpty() })

        repo.pushRemote(note.copy(content = "b\n\n![](tessera-img://abc)", updatedAt = 5L)) // a sync lands in the window
        runCurrent()
        gate.complete(Unit)
        waitFor("the note is shown", { !vm.state.value.isLoading }, pump = { runCurrent() })

        assertEquals("b\n\n![](tessera-img://abc)", vm.state.value.content)
        assertEquals(5L, vm.state.value.updatedAt)
    }

    // --- A note emptied on the way is deleted only when the screen is left (Т6) ---

    private class Emptied(val repo: FakeEditorRepository, val vm: NoteEditorViewModel, val store: androidx.lifecycle.ViewModelStore)

    private fun kotlinx.coroutines.test.TestScope.emptied(): Emptied {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("t6", content = "old content")))
        val created = repo.createViewModel("t6", currentUser = "me")
        val store = androidx.lifecycle.ViewModelStore()
        val vm = androidx.lifecycle.ViewModelProvider(store, object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = created as T
        })[NoteEditorViewModel::class.java]
        runCurrent()
        vm.onContentChange("") // select all, Delete
        return Emptied(repo, vm, store)
    }

    private fun Emptied.assertUntouched() {
        assertEquals(emptyList<NoteId>(), repo.permanentDeleteEverywhereCalls)
        assertEquals(emptyList<NoteId>(), repo.deleteCalls)
        assertEquals(emptyList<String>(), repo.updateCalls.map { it.content })
    }

    @Test
    fun `emptied then autosave then typed then Back saves the new text and deletes nothing`() = runTest(dispatcher.scheduler) {
        run {
            val e = emptied()
            advanceTimeBy(2_000) // the autosave sees the empty text
            runCurrent()
            e.assertUntouched()

            e.vm.onContentChange("new content")
            advanceTimeBy(2_000) // the ordinary autosave goes over the old baseline
            runCurrent()
            e.vm.flushAndLeave() // Back
            runCurrent()

            assertEquals(listOf("new content"), e.repo.updateCalls.map { it.content })
            assertEquals(emptyList<NoteId>(), e.repo.permanentDeleteEverywhereCalls)
            assertEquals(emptyList<NoteId>(), e.repo.deleteCalls)
        }
    }

    @Test
    fun `emptied then ON_STOP writes and deletes nothing`() = runTest(dispatcher.scheduler) {
        run {
            val e = emptied()
            e.vm.flush() // ON_STOP
            runCurrent()
            e.assertUntouched()
        }
    }

    @Test
    fun `emptied then Back deletes the note`() = runTest(dispatcher.scheduler) {
        run {
            val e = emptied()
            advanceTimeBy(2_000)
            runCurrent()
            e.vm.flushAndLeave()
            runCurrent()
            assertEquals(listOf(NoteId("t6")), e.repo.permanentDeleteEverywhereCalls)
            assertEquals(emptyList<String>(), e.repo.updateCalls.map { it.content })
        }
    }

    @Test
    fun `emptied then cleared without Back deletes the note`() = runTest(dispatcher.scheduler) {
        val cleared = emptied()
        cleared.store.clear()
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf(NoteId("t6")), cleared.repo.permanentDeleteEverywhereCalls)

        // After its autosave already saw the empty text: onCleared still deletes it.
        val settled = emptied()
        advanceTimeBy(2_000)
        runCurrent()
        settled.assertUntouched()
        settled.store.clear()
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf(NoteId("t6")), settled.repo.permanentDeleteEverywhereCalls)
    }

    @Test
    fun `availableTags is all note tags minus loaded note tags`() =
        runTest(dispatcher.scheduler) {
            val loadedNote = sampleNote("note-6", tags = listOf("kotlin", "android"))
            val otherNote1 = sampleNote("other-1", tags = listOf("kotlin", "compose"))
            val otherNote2 = sampleNote("other-2", tags = listOf("hilt", "android"))
            val repo = FakeEditorRepository(notes = listOf(loadedNote, otherNote1, otherNote2))
            val vm = repo.createViewModel(noteId = "note-6")

            runCurrent()

            val available = vm.state.value.availableTags
            assertFalse("kotlin" in available, "kotlin is on loaded note, should not be available")
            assertFalse("android" in available, "android is on loaded note, should not be available")
            assertTrue("compose" in available, "compose should be available")
            assertTrue("hilt" in available, "hilt should be available")
        }

    @Test
    fun `delete cancels pending autosave and deletes the note without updateNote`() =
        runTest(dispatcher.scheduler) {
            val note = sampleNote("note-7", content = "Body")
            val repo = FakeEditorRepository(notes = listOf(note))
            val vm = repo.createViewModel(noteId = "note-7")
            runCurrent()

            vm.onContentChange("edited")
            advanceTimeBy(100)
            assertTrue(repo.updateCalls.isEmpty())

            vm.delete()
            runCurrent()

            assertEquals(listOf(NoteId("note-7")), repo.deleteCalls)

            advanceTimeBy(500)
            runCurrent()
            assertTrue(repo.updateCalls.isEmpty(), "delete must cancel the pending autosave")
        }

    // --- Sharing (Phase 4) ---

    @Test
    fun `members flow derives isShared and myRole for the current user`() =
        runTest(dispatcher.scheduler) {
            val note = sampleNote("s-1")
            val repo = FakeEditorRepository(notes = listOf(note))
            repo.membersFlow.value = listOf(
                member("me", ShareRole.OWNER),
                member("bob", ShareRole.EDITOR),
            )
            val vm = repo.createViewModel(noteId = "s-1", currentUser = "me")
            runCurrent()

            val state = vm.state.value
            assertTrue(state.isShared, "note with members is shared")
            assertEquals(ShareRole.OWNER, state.myRole)
            assertTrue(state.canManageAccess)
            assertFalse(state.canLeave, "owner cannot leave")
            assertFalse(state.isReadOnly)
        }

    @Test
    fun `viewer role makes the editor read-only`() = runTest(dispatcher.scheduler) {
        val note = sampleNote("s-2")
        val repo = FakeEditorRepository(notes = listOf(note))
        repo.membersFlow.value = listOf(
            member("alice", ShareRole.OWNER),
            member("me", ShareRole.VIEWER),
        )
        val vm = repo.createViewModel(noteId = "s-2", currentUser = "me")
        runCurrent()

        val state = vm.state.value
        assertEquals(ShareRole.VIEWER, state.myRole)
        assertTrue(state.isReadOnly, "viewer sees a read-only editor")
        assertFalse(state.canEditContent)
        assertTrue(state.canLeave, "viewer may leave")
        assertFalse(state.canManageAccess)
        assertFalse(state.canDeleteForAll)
    }

    @Test
    fun `private note owned by current user can be made shared`() =
        runTest(dispatcher.scheduler) {
            val note = sampleNote("p-1", owner = "me")
            val repo = FakeEditorRepository(notes = listOf(note))
            val vm = repo.createViewModel(noteId = "p-1", currentUser = "me")
            runCurrent()

            val state = vm.state.value
            assertFalse(state.isShared)
            assertTrue(state.isOwner)
            assertTrue(state.canMakeShared)
        }

    @Test
    fun `null-owner note is owned by the signed-in user and can be made shared`() =
        runTest(dispatcher.scheduler) {
            val note = sampleNote("p-null", owner = null)
            val repo = FakeEditorRepository(notes = listOf(note))
            val vm = repo.createViewModel(noteId = "p-null", currentUser = "me")
            runCurrent()

            val state = vm.state.value
            assertTrue(state.isOwner, "signed-in user owns their null-owner note")
            assertTrue(state.canMakeShared)
        }

    @Test
    fun `null-owner note is not owned when signed out`() =
        runTest(dispatcher.scheduler) {
            val note = sampleNote("p-null-out", owner = null)
            val repo = FakeEditorRepository(notes = listOf(note))
            val vm = repo.createViewModel(noteId = "p-null-out", currentUser = null)
            runCurrent()

            assertFalse(vm.state.value.isOwner)
        }

    @Test
    fun `makeShared failure surfaces shareError and clearShareError resets it`() =
        runTest(dispatcher.scheduler) {
            val note = sampleNote("p-fail", owner = "me")
            val repo = FakeEditorRepository(notes = listOf(note))
            repo.shareResult = Result.failure(IllegalStateException("PERMISSION_DENIED"))
            val vm = repo.createViewModel(noteId = "p-fail", currentUser = "me")
            runCurrent()

            vm.makeShared()
            runCurrent()

            assertEquals(ShareError.Share, vm.state.value.shareError, "the action, not the server's text")
            assertFalse(vm.state.value.membersSheetVisible)

            vm.clearShareError()
            assertEquals(null, vm.state.value.shareError)
        }

    @Test
    fun `makeShared shares the note and opens the members sheet`() =
        runTest(dispatcher.scheduler) {
            val note = sampleNote("p-2", owner = "me")
            val repo = FakeEditorRepository(notes = listOf(note))
            val vm = repo.createViewModel(noteId = "p-2", currentUser = "me")
            runCurrent()

            vm.makeShared()
            runCurrent()

            assertEquals(listOf(NoteId("p-2")), repo.shareCalls)
            assertTrue(vm.state.value.membersSheetVisible)
        }

    @Test
    fun `invite maps Added result to Added state`() = runTest(dispatcher.scheduler) {
        val state = inviteWith(InviteResult.Added)
        assertEquals(InviteUiState.Added, state.inviteState)
    }

    @Test
    fun `invite maps UserNotFound result to UserNotFound state`() =
        runTest(dispatcher.scheduler) {
            val state = inviteWith(InviteResult.UserNotFound)
            assertEquals(InviteUiState.UserNotFound, state.inviteState)
        }

    @Test
    fun `invite maps AlreadyMember result to AlreadyMember state`() =
        runTest(dispatcher.scheduler) {
            val state = inviteWith(InviteResult.AlreadyMember)
            assertEquals(InviteUiState.AlreadyMember, state.inviteState)
        }

    @Test
    fun `invite failure surfaces Error state`() = runTest(dispatcher.scheduler) {
        val note = sharedNote("i-err", ShareRole.OWNER, owner = "me")
        val repo = FakeEditorRepository(notes = listOf(note))
        repo.membersFlow.value = listOf(member("me", ShareRole.OWNER))
        repo.inviteResult = Result.failure(IllegalStateException("offline"))
        val vm = repo.createViewModel(noteId = "i-err", currentUser = "me")
        runCurrent()

        vm.invite("x@y.z", ShareRole.EDITOR)
        runCurrent()

        assertEquals(InviteUiState.Error, vm.state.value.inviteState)
    }

    private fun contact(uid: String) =
        ShareContact(UserId(uid), uid.replaceFirstChar { it.uppercase() }, "$uid@example.com", null, 1L)

    private fun NoteEditorViewModel.candidateUids() = state.value.inviteCandidates.map { it.uid.value }.toSet()

    @Test
    fun `R4 a past contact is an invite candidate and I never am`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sharedNote("c-1", ShareRole.OWNER, owner = "me")))
        repo.membersFlow.value = listOf(member("me", ShareRole.OWNER))
        val contacts = FakeShareContactsRepository(listOf(contact("bob"), contact("me")))
        val vm = repo.createViewModel(noteId = "c-1", currentUser = "me", shareContactsRepository = contacts)
        runCurrent()

        assertEquals(setOf("bob"), vm.candidateUids())
    }

    @Test
    fun `R4 I am not a candidate even when I am not a member of the open note`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sharedNote("c-5", ShareRole.OWNER, owner = "alice")))
        repo.membersFlow.value = listOf(member("alice", ShareRole.OWNER))
        val contacts = FakeShareContactsRepository(listOf(contact("me"), contact("bob")))
        val vm = repo.createViewModel(noteId = "c-5", currentUser = "me", shareContactsRepository = contacts)
        runCurrent()

        assertEquals(setOf("bob"), vm.candidateUids())
    }

    @Test
    fun `R4 a member of the open note of any role is not a candidate`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sharedNote("c-2", ShareRole.OWNER, owner = "me")))
        repo.membersFlow.value = listOf(
            member("me", ShareRole.OWNER),
            member("bob", ShareRole.VIEWER),
            member("cat", ShareRole.MANAGER),
        )
        val contacts = FakeShareContactsRepository(listOf(contact("bob"), contact("cat"), contact("dan")))
        val vm = repo.createViewModel(noteId = "c-2", currentUser = "me", shareContactsRepository = contacts)
        runCurrent()

        assertEquals(setOf("dan"), vm.candidateUids())
    }

    @Test
    fun `R4 a successful invite takes the invited person out of the candidates`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sharedNote("c-3", ShareRole.OWNER, owner = "me")))
        repo.membersFlow.value = listOf(member("me", ShareRole.OWNER))
        repo.invitedOnAdd = member("bob", ShareRole.EDITOR)
        val contacts = FakeShareContactsRepository(listOf(contact("bob"), contact("dan")))
        val vm = repo.createViewModel(noteId = "c-3", currentUser = "me", shareContactsRepository = contacts)
        runCurrent()
        assertEquals(setOf("bob", "dan"), vm.candidateUids())

        vm.invite("bob@example.com", ShareRole.EDITOR)
        runCurrent()

        assertEquals(InviteUiState.Added, vm.state.value.inviteState)
        assertEquals(setOf("dan"), vm.candidateUids())
    }

    @Test
    fun `R4 a member row from the sync takes that person out of the candidates`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sharedNote("c-4", ShareRole.OWNER, owner = "me")))
        repo.membersFlow.value = listOf(member("me", ShareRole.OWNER))
        val contacts = FakeShareContactsRepository(listOf(contact("bob"), contact("dan")))
        val vm = repo.createViewModel(noteId = "c-4", currentUser = "me", shareContactsRepository = contacts)
        runCurrent()
        assertEquals(setOf("bob", "dan"), vm.candidateUids())

        repo.membersFlow.value = listOf(member("me", ShareRole.OWNER), member("bob", ShareRole.EDITOR))
        runCurrent()

        assertEquals(setOf("dan"), vm.candidateUids())
    }

    @Test
    fun `onInviteInputChanged resets a settled invite result to Idle`() =
        runTest(dispatcher.scheduler) {
            val note = sharedNote("i-reset", ShareRole.OWNER, owner = "me")
            val repo = FakeEditorRepository(notes = listOf(note))
            repo.membersFlow.value = listOf(member("me", ShareRole.OWNER))
            repo.inviteResult = Result.success(InviteResult.UserNotFound)
            val vm = repo.createViewModel(noteId = "i-reset", currentUser = "me")
            runCurrent()

            vm.invite("ghost@x.z", ShareRole.EDITOR)
            runCurrent()
            assertEquals(InviteUiState.UserNotFound, vm.state.value.inviteState)

            vm.onInviteInputChanged()
            assertEquals(InviteUiState.Idle, vm.state.value.inviteState)
        }

    @Test
    fun `changeRole and removeMember delegate to the repository`() =
        runTest(dispatcher.scheduler) {
            val note = sharedNote("m-1", ShareRole.OWNER, owner = "me")
            val repo = FakeEditorRepository(notes = listOf(note))
            repo.membersFlow.value = listOf(
                member("me", ShareRole.OWNER),
                member("bob", ShareRole.VIEWER),
            )
            val vm = repo.createViewModel(noteId = "m-1", currentUser = "me")
            runCurrent()

            vm.changeRole(UserId("bob"), ShareRole.EDITOR)
            vm.removeMember(UserId("bob"))
            runCurrent()

            assertEquals(listOf(UserId("bob") to ShareRole.EDITOR), repo.roleCalls)
            assertEquals(listOf(UserId("bob")), repo.removeCalls)
        }

    @Test
    fun `leave delegates to the repository`() = runTest(dispatcher.scheduler) {
        val note = sharedNote("l-1", ShareRole.EDITOR)
        val repo = FakeEditorRepository(notes = listOf(note))
        repo.membersFlow.value = listOf(
            member("alice", ShareRole.OWNER),
            member("me", ShareRole.EDITOR),
        )
        val vm = repo.createViewModel(noteId = "l-1", currentUser = "me")
        runCurrent()

        vm.leave()
        runCurrent()

        assertEquals(listOf(NoteId("l-1")), repo.leaveCalls)
    }

    @Test
    fun `unshare returns the note to private and closes the sheet`() =
        runTest(dispatcher.scheduler) {
            val note = sharedNote("u-1", ShareRole.OWNER, owner = "me")
            val repo = FakeEditorRepository(notes = listOf(note))
            repo.membersFlow.value = listOf(member("me", ShareRole.OWNER))
            val vm = repo.createViewModel(noteId = "u-1", currentUser = "me")
            runCurrent()
            vm.openMembersSheet()

            vm.unshare()
            runCurrent()

            assertEquals(listOf(NoteId("u-1")), repo.unshareCalls)
            val state = vm.state.value
            assertFalse(state.isShared)
            assertFalse(state.membersSheetVisible)
            assertEquals(null, state.myRole)
        }

    @Test
    fun `canUnshare is true only for the owner of a shared note`() =
        runTest(dispatcher.scheduler) {
            // Owner of a shared note → can make it private again.
            val ownerRepo = FakeEditorRepository(notes = listOf(sampleNote("o-1")))
            ownerRepo.membersFlow.value =
                listOf(member("me", ShareRole.OWNER), member("bob", ShareRole.EDITOR))
            val ownerVm = ownerRepo.createViewModel(noteId = "o-1", currentUser = "me")
            runCurrent()
            assertTrue(ownerVm.state.value.canUnshare, "owner can unshare")

            // Editor of a shared note → cannot unshare.
            val editorRepo = FakeEditorRepository(notes = listOf(sampleNote("e-1")))
            editorRepo.membersFlow.value =
                listOf(member("alice", ShareRole.OWNER), member("me", ShareRole.EDITOR))
            val editorVm = editorRepo.createViewModel(noteId = "e-1", currentUser = "me")
            runCurrent()
            assertFalse(editorVm.state.value.canUnshare, "editor cannot unshare")

            // Private note (no members) → not shared → cannot unshare.
            val privateRepo = FakeEditorRepository(notes = listOf(sampleNote("p-1")))
            val privateVm = privateRepo.createViewModel(noteId = "p-1", currentUser = "me")
            runCurrent()
            assertFalse(privateVm.state.value.canUnshare, "private note cannot unshare")
        }

    private fun kotlinx.coroutines.test.TestScope.inviteWith(result: InviteResult): NoteEditorState {
        val note = sharedNote("inv", ShareRole.OWNER, owner = "me")
        val repo = FakeEditorRepository(notes = listOf(note))
        repo.membersFlow.value = listOf(member("me", ShareRole.OWNER))
        repo.inviteResult = Result.success(result)
        val vm = repo.createViewModel(noteId = "inv", currentUser = "me")
        runCurrent()
        vm.invite("someone@example.com", ShareRole.EDITOR)
        runCurrent()
        return vm.state.value
    }
}

/**
 * Image-insertion tests (Task 10). Split into a Robolectric class because they need a real
 * `android.net.Uri`, which the plain-JVM (returnDefaultValues) test above can't construct. Reuses
 * the file-private [FakeEditorRepository] / [sampleNote] fakes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class NoteEditorImageInsertTest {

    private val dispatcher = StandardTestDispatcher()

    @org.junit.Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @org.junit.After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @org.junit.Test
    fun `insertImage emits the new imageId exactly once after the use case succeeds`() =
        runTest(dispatcher.scheduler) {
            val repo = FakeEditorRepository(notes = listOf(sampleNote("img-ok", content = "Body")))
            repo.insertImageResult = Result.success("img-42")
            val vm = repo.createViewModel(noteId = "img-ok")
            runCurrent()

            val emitted = mutableListOf<String>()
            val job = launch { vm.imageInserts.collect { emitted += it } }
            runCurrent()

            vm.insertImage(Uri.parse("content://pick/1"))
            runCurrent()

            org.junit.Assert.assertEquals(
                "success must splice the imageId exactly once",
                listOf("img-42"),
                emitted,
            )
            job.cancel()
        }

    @org.junit.Test
    fun `insertImage emits nothing when the use case fails`() =
        runTest(dispatcher.scheduler) {
            val repo = FakeEditorRepository(notes = listOf(sampleNote("img-fail", content = "Body")))
            repo.insertImageResult = Result.failure(IllegalStateException("compression failed"))
            val vm = repo.createViewModel(noteId = "img-fail")
            runCurrent()

            val emitted = mutableListOf<String>()
            val job = launch { vm.imageInserts.collect { emitted += it } }
            runCurrent()

            vm.insertImage(Uri.parse("content://pick/2"))
            runCurrent()

            org.junit.Assert.assertTrue("a failed insert must not splice any markup", emitted.isEmpty())
            job.cancel()
        }

    @org.junit.Test
    fun `an image stored while nobody collects waits for the first collector`() =
        runTest(dispatcher.scheduler) {
            val repo = FakeEditorRepository(notes = listOf(sampleNote("img-wait", content = "Body")))
            repo.insertImageResult = Result.success("img-7")
            val vm = repo.createViewModel(noteId = "img-wait")
            runCurrent()

            vm.insertImage(Uri.parse("content://pick/3")) // the picker's result, before the editor is there
            runCurrent()
            val emitted = mutableListOf<String>()
            val job = launch { vm.imageInserts.collect { emitted += it } }
            runCurrent()

            org.junit.Assert.assertEquals(listOf("img-7"), emitted)
            job.cancel()
        }
}

private fun member(uid: String, role: ShareRole): ShareMember =
    ShareMember(
        uid = UserId(uid),
        displayName = uid.replaceFirstChar { it.uppercase() },
        email = "$uid@example.com",
        photoUrl = null,
        role = role,
        joinedAt = 1L,
    )

internal class FakeEditorRepository(
    notes: List<Note> = emptyList(),
) : NotesRepository {

    private val notesFlow = MutableStateFlow(notes)
    /** A change that arrives from outside (sync, a collaborator): the store emits it to every observer. */
    fun pushRemote(note: Note) {
        notesFlow.value = notesFlow.value.map { if (it.id == note.id) note else it }
    }

    /** The sync drops the note from this device (removed from a shared note, its document deleted): row and members go. */
    fun evict(id: NoteId) {
        notesFlow.value = notesFlow.value.filterNot { it.id == id }
        membersFlow.value = emptyList()
    }

    private fun store(id: NoteId, change: (Note) -> Note) {
        notesFlow.value = notesFlow.value.map { if (it.id == id) change(it) else it }
    }

    var writeDelayMs = 0L

    /** What reached the store, in order (a slow write is logged when it ends). */
    val log = mutableListOf<String>()
    val updateCalls = mutableListOf<Note>()
    val deleteCalls = mutableListOf<NoteId>()

    // Records ids removed via the cloud-first "delete everywhere" path (signed-in users go through
    // SyncRepository.permanentlyDelete; signed-out fall back to permanentlyDeleteNote here).
    val permanentDeleteEverywhereCalls = mutableListOf<NoteId>()
    var permanentDeleteGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    // Share collaborators recorded/configured for Phase 4 tests.
    val membersFlow = MutableStateFlow<List<ShareMember>>(emptyList())
    val shareCalls = mutableListOf<NoteId>()
    val unshareCalls = mutableListOf<NoteId>()
    val leaveCalls = mutableListOf<NoteId>()
    val roleCalls = mutableListOf<Pair<UserId, ShareRole>>()
    val removeCalls = mutableListOf<UserId>()
    var inviteResult: Result<InviteResult> = Result.success(InviteResult.Added)
    var invitedOnAdd: ShareMember? = null
    var shareResult: Result<Unit> = Result.success(Unit)
    var leaveResult: Result<Unit> = Result.success(Unit)
    /** Holds the leave as an offline Firestore write does (it waits for the server); null = answers at once. */
    var leaveGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    // Image insertion: the use case's result, fed through a fake NoteImagesRepository below.
    var insertImageResult: Result<String> = Result.success("img-1")

    // As the store's active list: no trash, no archive, no blank drafts.
    override fun observeNotes(): Flow<List<Note>> =
        notesFlow.map { notes -> notes.filter { it.deletedAt == null && !it.isArchived && !it.isBlankDraft() } }
    override fun observeNote(id: NoteId): Flow<Note?> =
        flowOf(notesFlow.value.firstOrNull { it.id == id })

    override fun searchNotes(query: String): Flow<List<Note>> = flowOf(emptyList())
    override suspend fun getNote(id: NoteId): Note? = notesFlow.value.firstOrNull { it.id == id }
    override suspend fun createNote(ownerId: UserId?): Note = sampleNote("created")
    override suspend fun updateNote(note: Note): Note {
        if (writeDelayMs > 0) delay(writeDelayMs) // a slow write: the call is recorded when it has finished
        updateCalls += note
        log += "update"
        // As the repository: tags normalized, the share fields stay as stored.
        val stored = notesFlow.value.firstOrNull { it.id == note.id }
        val tags = note.tags.map { it.name.trim() }.filter { it.isNotEmpty() }.distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER).map(::Tag)
        val persisted = note.copy(tags = tags).let { n ->
            if (stored == null) n else n.copy(ownerId = stored.ownerId, shareState = stored.shareState)
        }
        notesFlow.value =
            if (stored == null) notesFlow.value + persisted else notesFlow.value.map { if (it.id == note.id) persisted else it }
        return persisted
    }
    override suspend fun deleteNote(id: NoteId) {
        deleteCalls += id
        log += "delete"
        store(id) { it.copy(deletedAt = 2L) }
    }
    override suspend fun permanentlyDeleteNote(id: NoteId) {
        permanentDeleteEverywhereCalls += id
    }
    override suspend fun restoreNote(id: NoteId) {}
    override suspend fun togglePin(id: NoteId) {}
    override fun observeArchivedNotes(): Flow<List<Note>> = flowOf(emptyList())
    override fun observeDeletedNotes(): Flow<List<Note>> = flowOf(emptyList())
    override suspend fun setArchived(id: NoteId, archived: Boolean) {}
    override suspend fun shareNote(id: NoteId): Result<Unit> {
        shareCalls += id
        // As the gateway: the stored note becomes shared, its owner the only member.
        shareResult.onSuccess {
            val owner = notesFlow.value.first { it.id == id }.ownerId?.value ?: "me"
            store(id) { it.copy(shareState = ShareState.Shared(members = emptyList(), myRole = ShareRole.OWNER)) }
            membersFlow.value = listOf(member(owner, ShareRole.OWNER))
        }
        return shareResult
    }
    override suspend fun inviteByEmail(
        id: NoteId,
        email: String,
        role: ShareRole,
    ): Result<InviteResult> {
        inviteResult.onSuccess { if (it == InviteResult.Added) invitedOnAdd?.let { added -> membersFlow.value += added } }
        return inviteResult
    }
    override suspend fun changeRole(
        id: NoteId,
        uid: UserId,
        role: ShareRole,
    ): Result<Unit> {
        roleCalls += uid to role
        return Result.success(Unit)
    }
    override suspend fun removeMember(id: NoteId, uid: UserId): Result<Unit> {
        removeCalls += uid
        return Result.success(Unit)
    }
    override suspend fun leaveSharedNote(id: NoteId): Result<Unit> {
        leaveCalls += id
        leaveGate?.await()
        log += "leave"
        leaveResult.onSuccess { evict(id) }
        return leaveResult
    }
    override suspend fun unshareNote(id: NoteId): Result<Unit> {
        unshareCalls += id
        store(id) { it.copy(shareState = ShareState.Private) }
        membersFlow.value = emptyList()
        return Result.success(Unit)
    }
    override fun observeMembers(id: NoteId): Flow<List<ShareMember>> = membersFlow

    fun createViewModel(
        noteId: String,
        currentUser: String? = null,
        imageDao: NoteImageDao = RecordingImageDao(),
        coverPhotoRepository: CoverPhotoRepository = FakeCoverPhotoRepository(),
        shareContactsRepository: ShareContactsRepository = FakeShareContactsRepository(),
    ): NoteEditorViewModel {
        val savedState = SavedStateHandle(mapOf("noteId" to noteId))
        val auth = FakeAuthRepository(currentUser?.let(::UserId))
        val sync = FakeSyncRepository(permanentDeleteEverywhereCalls) { permanentDeleteGate }
        val imagesRepo = object : NoteImagesRepository {
            override suspend fun insertLocalImage(noteId: NoteId, source: Uri): Result<String> =
                insertImageResult
        }
        return NoteEditorViewModel(
            getNoteUseCase = GetNoteUseCase(this),
            updateNoteUseCase = UpdateNoteUseCase(this),
            observeNotesUseCase = ObserveNotesUseCase(this),
            deleteNoteUseCase = DeleteNoteUseCase(this),
            permanentlyDeleteNoteUseCase = PermanentlyDeleteNoteUseCase(this, sync, auth),
            observeMembersUseCase = ObserveMembersUseCase(this),
            shareNoteUseCase = ShareNoteUseCase(this, auth),
            inviteMemberUseCase = InviteMemberUseCase(this),
            changeMemberRoleUseCase = ChangeMemberRoleUseCase(this),
            removeMemberUseCase = RemoveMemberUseCase(this),
            leaveSharedNoteUseCase = LeaveSharedNoteUseCase(this),
            unshareNoteUseCase = UnshareNoteUseCase(this),
            insertImageUseCase = InsertImageUseCase(imagesRepo),
            objectImageSourceFactory = NoteObjectImageSourceFactory(
                NoteImageDecoder(imageDao, java.io.File("build/tmp/vm-test-files"), java.io.File("build/tmp/vm-test-cache"), ImageDownloader { null }),
            ),
            linkCardSourceFactory = app.tessera.ui.editor.components.NoteLinkCardSourceFactory(
                app.tessera.test.fakes.FakeLinkPreviewRepository(), android.content.ContextWrapper(null), // never asked: the card source is built lazily by the screen
                okhttp3.OkHttpClient(),
            ),
            driveAuthManager = object : app.tessera.data.drive.DriveAuthManager {
                override val consentRequests: kotlinx.coroutines.flow.SharedFlow<android.app.PendingIntent> =
                    kotlinx.coroutines.flow.MutableSharedFlow()
                override suspend fun accessToken(): String? = null
                override fun invalidateToken() = Unit
            },
            authRepository = auth,
            folderRepository = FakeFolderRepository(),
            coverPhotoRepository = coverPhotoRepository,
            shareContactsRepository = shareContactsRepository,
            savedStateHandle = savedState,
        )
    }
}

/** The Room table of images: records which ids were looked up, and can hold a lookup until [gate] opens. */
internal class RecordingImageDao(private val gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null) : NoteImageDao {
    val byIdCalls = java.util.concurrent.CopyOnWriteArrayList<String>()
    override suspend fun byId(imageId: String): NoteImageEntity? { byIdCalls += imageId; gate?.await(); return null }
    override suspend fun upsert(image: NoteImageEntity) = Unit
    override suspend fun byNote(noteId: String): List<NoteImageEntity> = emptyList()
    override suspend fun byOwnerAndStatus(uid: String, status: ImageStatus): List<NoteImageEntity> = emptyList()
    override suspend fun byOwner(uid: String): List<NoteImageEntity> = emptyList()
    override suspend fun all(): List<NoteImageEntity> = emptyList()
    override suspend fun backfillOwner(uid: String) = Unit
    override suspend fun transition(uid: String, from: ImageStatus, to: ImageStatus) = Unit
    override suspend fun delete(imageId: String) = Unit
}

private class FakeSyncRepository(
    private val permanentDeleteEverywhereCalls: MutableList<NoteId>,
    private val gate: () -> kotlinx.coroutines.CompletableDeferred<Unit>? = { null },
) : SyncRepository {
    override suspend fun syncNow(uid: UserId): Result<Unit> = Result.success(Unit)
    override suspend fun pushLocalChanges(uid: UserId): Result<Unit> = Result.success(Unit)
    override suspend fun purgeTombstones(uid: UserId): Result<Unit> = Result.success(Unit)
    override suspend fun purgeLocalTombstones(): Result<Unit> = Result.success(Unit)
    override suspend fun permanentlyDelete(uid: UserId, ids: List<NoteId>): Result<Unit> {
        permanentDeleteEverywhereCalls += ids
        gate()?.await()
        return Result.success(Unit)
    }
    override fun observeRemote(uid: UserId): Flow<Unit> = flowOf(Unit)
}

private class FakeFolderRepository : FolderRepository {
    override fun observeFolders(): Flow<List<Folder>> = flowOf(emptyList())
    override fun observeFolderTree(): Flow<List<FolderTreeNode>> = flowOf(emptyList())
    override fun observeFolderForNote(noteId: NoteId): Flow<FolderId?> = flowOf(null)
    override fun observeNotesInFolder(folderId: FolderId): Flow<List<Note>> = flowOf(emptyList())
    override fun observeFolderAssignments(): Flow<Map<NoteId, FolderId>> = flowOf(emptyMap())
    override suspend fun createFolder(name: String, color: String?, icon: String?): FolderSaveResult =
        FolderSaveResult.Saved(Folder(FolderId("f"), name, null, 0L, color, icon))
    override suspend fun createSubfolder(parentId: FolderId, name: String, color: String?, icon: String?): FolderSaveResult =
        FolderSaveResult.Saved(Folder(FolderId("f"), name, parentId, 0L, color, icon))
    override suspend fun updateFolder(id: FolderId, name: String, color: String?, icon: String?): FolderSaveResult =
        FolderSaveResult.Saved(Folder(id, name, null, 0L, color, icon))
    override suspend fun deleteFolder(id: FolderId) {}
    override suspend fun assignNote(noteId: NoteId, folderId: FolderId?) {}
    override suspend fun placeFolder(id: FolderId, parentId: FolderId?, positions: Map<FolderId, Double>) {}
}

private class FakeAuthRepository(user: UserId?) : AuthRepository {
    override val currentUser: StateFlow<UserId?> = MutableStateFlow(user)
    override val currentProfile: StateFlow<UserProfile?> = MutableStateFlow(null)
    override suspend fun signIn(): Result<UserId> = Result.failure(UnsupportedOperationException())
    override suspend fun signOut() {}
}

internal fun sampleNote(
    id: String,
    content: String = "Body",
    pinned: Boolean = false,
    tags: List<String> = emptyList(),
    owner: String? = null,
    shareState: ShareState = ShareState.Private,
    cover: NoteCover? = null,
): Note =
    Note(
        id = NoteId(id),
        title = "",
        content = content,
        tags = tags.map(::Tag),
        isPinned = pinned,
        createdAt = 1L,
        updatedAt = 1L,
        deletedAt = null,
        syncedAt = null,
        ownerId = owner?.let(::UserId),
        shareState = shareState,
        cover = cover,
    )

internal fun samplePhoto(id: String = "p1", author: String = "Ann"): CoverPhoto =
    CoverPhoto(
        id = id,
        thumbUrl = "https://images.unsplash.com/$id-small",
        imageUrl = "https://images.unsplash.com/$id",
        color = "#336699",
        authorName = author,
        authorUrl = "https://unsplash.com/@$author",
        downloadLocation = "https://api.unsplash.com/photos/$id/download",
    )

/** A shared note whose `shareState` carries the current user's role, mirroring what `getNote` returns. */
private fun sharedNote(id: String, myRole: ShareRole, owner: String? = null): Note =
    sampleNote(
        id = id,
        owner = owner,
        shareState = ShareState.Shared(members = emptyList(), myRole = myRole),
    )
