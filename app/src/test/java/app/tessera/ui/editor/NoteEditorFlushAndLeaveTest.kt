package app.tessera.ui.editor

import app.tessera.domain.model.NoteId
import app.tessera.ui.navigation.LeaveWaitMs
import app.tessera.ui.navigation.flushAndLeaveBounded
import app.tessera.ui.navigation.flushBounded
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NoteEditorFlushAndLeaveTest {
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
    fun `flushAndLeave returns the job of the last write`() = runTest(dispatcher.scheduler) {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("n", content = "old")))
        val vm = repo.createViewModel(noteId = "n")
        runCurrent()

        vm.onContentChange("new")
        val job = vm.flushAndLeave()
        assertFalse(job.isCompleted)
        job.join()

        assertEquals("new", repo.updateCalls.last().content)
    }

    @Test
    fun `an archive made after the joined write is not rolled back`() = runTest(dispatcher.scheduler) {
        val note = sampleNote("n", content = "old")
        val repo = FakeEditorRepository(notes = listOf(note))
        val vm = repo.createViewModel(noteId = "n")
        runCurrent()

        vm.onContentChange("new")
        vm.flushAndLeave().join()
        val writes = repo.updateCalls.size
        repo.pushRemote(repo.getNote(note.id)!!.copy(isArchived = true))
        advanceTimeBy(5_000)
        advanceUntilIdle()

        assertEquals(writes, repo.updateCalls.size)
        assertTrue(repo.getNote(note.id)!!.isArchived)
        assertEquals("new", repo.getNote(note.id)!!.content)
    }

    @Test
    fun `a restore from the trash made after the joined write is not rolled back`() = runTest(dispatcher.scheduler) {
        val note = sampleNote("n", content = "old").copy(deletedAt = 5L)
        val repo = FakeEditorRepository(notes = listOf(note))
        val vm = repo.createViewModel(noteId = "n")
        runCurrent()

        vm.onContentChange("new")
        vm.flushAndLeave().join()
        repo.pushRemote(repo.getNote(note.id)!!.copy(deletedAt = null))
        advanceTimeBy(5_000)
        advanceUntilIdle()

        val stored = repo.getNote(note.id)!!
        assertEquals(null, stored.deletedAt)
        assertEquals("new", stored.content)
    }

    @Test
    fun `a delete made after the joined write is not rolled back`() = runTest(dispatcher.scheduler) {
        val note = sampleNote("n", content = "old")
        val repo = FakeEditorRepository(notes = listOf(note))
        val vm = repo.createViewModel(noteId = "n")
        runCurrent()

        vm.onContentChange("new")
        vm.flushAndLeave().join()
        val writes = repo.updateCalls.size
        repo.pushRemote(repo.getNote(note.id)!!.copy(deletedAt = 9L))
        advanceTimeBy(5_000)
        advanceUntilIdle()

        assertEquals(writes, repo.updateCalls.size)
        assertNotNull(repo.getNote(note.id)!!.deletedAt)
        assertEquals(NoteId("n"), repo.getNote(note.id)!!.id)
    }

    @Test
    fun `the bounded flush returns within the wait even when the delete of an emptied note never ends`() =
        runTest(dispatcher.scheduler) {
            val repo = FakeEditorRepository(notes = listOf(sampleNote("n", content = "old")))
            repo.permanentDeleteGate = kotlinx.coroutines.CompletableDeferred()
            val vm = repo.createViewModel(noteId = "n", currentUser = "me")
            runCurrent()

            vm.onContentChange("")
            val done = async { vm.flushAndLeaveBounded() }
            advanceTimeBy(LeaveWaitMs - 1)
            runCurrent()
            assertFalse(done.isCompleted)
            advanceTimeBy(2)
            runCurrent()

            assertTrue(done.isCompleted)
            repo.permanentDeleteGate!!.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf(NoteId("n")), repo.permanentDeleteEverywhereCalls)
        }

    @Test
    fun `a flushed edit is saved and a pin that arrives after it is not rolled back`() = runTest(dispatcher.scheduler) {
        val note = sampleNote("n", content = "old")
        val repo = FakeEditorRepository(notes = listOf(note))
        val vm = repo.createViewModel(noteId = "n")
        runCurrent()

        vm.onContentChange("typed")
        vm.flushBounded()
        val writes = repo.updateCalls.size
        assertEquals("typed", repo.getNote(note.id)!!.content)
        repo.pushRemote(repo.getNote(note.id)!!.copy(isPinned = true, updatedAt = 99L))
        advanceTimeBy(5_000)
        advanceUntilIdle()

        assertEquals(writes, repo.updateCalls.size)
        assertTrue(repo.getNote(note.id)!!.isPinned)
        assertTrue(vm.state.value.isPinned)
        assertEquals("typed", repo.getNote(note.id)!!.content)
    }

    @Test
    fun `an archive after the joined write survives the same text handed over again and the clearing`() =
        runTest(dispatcher.scheduler) {
            val note = sampleNote("n", content = "old")
            val repo = FakeEditorRepository(notes = listOf(note))
            val vm = repo.createViewModel(noteId = "n")
            runCurrent()

            vm.onContentChange("new")
            vm.flushAndLeave().join()
            val writes = repo.updateCalls.size
            repo.pushRemote(repo.getNote(note.id)!!.copy(isArchived = true))
            vm.onContentChange("new")
            vm.javaClass.getDeclaredMethod("onCleared").apply { isAccessible = true }.invoke(vm)
            advanceTimeBy(5_000)
            advanceUntilIdle()

            assertEquals(writes, repo.updateCalls.size)
            assertTrue(repo.getNote(note.id)!!.isArchived)
        }
}
