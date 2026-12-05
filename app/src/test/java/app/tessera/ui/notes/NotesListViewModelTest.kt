package app.tessera.ui.notes

import app.cash.turbine.test
import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderPlacement
import app.tessera.domain.model.FolderSaveResult
import app.tessera.domain.model.FolderTreeNode
import app.tessera.domain.model.Note
import app.tessera.domain.model.NoteId
import app.tessera.domain.model.Tag
import app.tessera.domain.model.TagAppearance
import app.tessera.domain.model.UserId
import app.tessera.domain.model.inDisplayOrder
import app.tessera.domain.repository.FolderRepository
import app.tessera.domain.repository.NotesRepository
import app.tessera.domain.repository.TagRepository
import app.tessera.domain.usecase.CreateNoteUseCase
import app.tessera.domain.usecase.DeleteNoteUseCase
import app.tessera.domain.usecase.ObserveNotesUseCase
import app.tessera.domain.usecase.RestoreNoteUseCase
import app.tessera.domain.usecase.SearchNotesUseCase
import app.tessera.domain.usecase.SetTagAppearanceUseCase
import app.tessera.domain.usecase.TogglePinUseCase
import app.tessera.test.fakes.FakeUserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotesListViewModelTest {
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
    fun `state transitions from loading to content`() =
        runTest(dispatcher.scheduler) {
            val repository = FakeNotesRepository(initialNotes = listOf(sampleNote("note-1")))
            val viewModel = repository.createViewModel()

            viewModel.state.test {
                assertEquals(NotesListState.Loading, awaitItem())

                val content = awaitItem() as NotesListState.Content
                assertEquals("note-1", content.notes.single().id.value)
                assertEquals(0, content.pinnedCount)
                assertEquals("", content.query)
            }
        }

    @Test
    fun `state transitions from loading to empty when repository has no notes`() =
        runTest(dispatcher.scheduler) {
            val repository = FakeNotesRepository(initialNotes = emptyList())
            val viewModel = repository.createViewModel()

            viewModel.state.test {
                assertEquals(NotesListState.Loading, awaitItem())

                val empty = awaitItem() as NotesListState.Empty
                assertEquals("", empty.query)
                assertTrue(empty.availableTags.isEmpty())
            }
        }

    @Test
    fun `query updates immediately while search waits for debounce`() =
        runTest(dispatcher.scheduler) {
            val repository =
                FakeNotesRepository(
                    initialNotes = listOf(sampleNote("local-1", title = "Draft")),
                    searchResults =
                        mapOf(
                            "kotlin" to listOf(sampleNote("search-1", title = "Kotlin tips", tags = listOf("kotlin"))),
                        ),
                )
            val viewModel = repository.createViewModel()

            viewModel.state.test {
                awaitItem()
                awaitItem()

                viewModel.onQueryChange("kotlin")

                val optimistic = awaitItem() as NotesListState.Content
                assertEquals("kotlin", optimistic.query)
                assertEquals("local-1", optimistic.notes.single().id.value)
                assertTrue(repository.searchQueries.isEmpty())

                advanceTimeBy(299)
                assertTrue(repository.searchQueries.isEmpty())

                advanceTimeBy(1)

                val searched = awaitItem() as NotesListState.Content
                assertEquals(listOf("kotlin"), repository.searchQueries)
                assertEquals("search-1", searched.notes.single().id.value)
                assertEquals(listOf("kotlin"), searched.availableTags)
            }
        }

    @Test
    fun `toggling view mode flips between Tiles and List`() =
        runTest(dispatcher.scheduler) {
            val repository = FakeNotesRepository(initialNotes = listOf(sampleNote("n1")))
            val viewModel = repository.createViewModel()

            viewModel.state.test {
                awaitItem() // Loading
                val content = awaitItem() as NotesListState.Content
                assertEquals(NotesViewMode.List, content.viewMode)

                viewModel.onToggleViewMode()
                val next = awaitItem() as NotesListState.Content
                assertEquals(NotesViewMode.Tiles, next.viewMode)
            }
        }

    @Test
    fun `selection mode enters with the long-pressed note then select-all toggles`() =
        runTest(dispatcher.scheduler) {
            val repository =
                FakeNotesRepository(initialNotes = listOf(sampleNote("n1"), sampleNote("n2")))
            val viewModel = repository.createViewModel()

            viewModel.state.test {
                awaitItem() // Loading
                awaitItem() // Content

                viewModel.enterSelectionMode(NoteId("n1"))
                val entered = awaitItem() as NotesListState.Content
                assertTrue(entered.selectionMode)
                assertEquals(setOf(NoteId("n1")), entered.selection)

                viewModel.toggleSelectAll()
                val all = awaitItem() as NotesListState.Content
                assertEquals(setOf(NoteId("n1"), NoteId("n2")), all.selection)

                viewModel.toggleSelectAll()
                val none = awaitItem() as NotesListState.Content
                assertTrue(none.selection.isEmpty())

                viewModel.exitSelectionMode()
                val exited = awaitItem() as NotesListState.Content
                assertTrue(!exited.selectionMode)
            }
        }

    @Test
    fun `deleteSelected returns the selected ids and leaves selection mode`() =
        runTest(dispatcher.scheduler) {
            val repository =
                FakeNotesRepository(initialNotes = listOf(sampleNote("n1"), sampleNote("n2")))
            val viewModel = repository.createViewModel()

            viewModel.state.test {
                awaitItem() // Loading
                awaitItem() // Content

                viewModel.enterSelectionMode(NoteId("n1"))
                awaitItem()
                viewModel.toggleSelectAll()
                awaitItem()

                val deleted = viewModel.deleteSelected()
                assertEquals(setOf(NoteId("n1"), NoteId("n2")), deleted.toSet())

                val exited = awaitItem() as NotesListState.Content
                assertTrue(!exited.selectionMode)
                assertTrue(exited.selection.isEmpty())
            }
        }

    @Test
    fun `shared view shows only shared notes and exposes hasSharedNotes`() =
        runTest(dispatcher.scheduler) {
            val repository =
                FakeNotesRepository(
                    initialNotes = listOf(
                        sampleNote("private-1"),
                        sampleSharedNote("shared-1"),
                    ),
                )
            val viewModel = repository.createViewModel()

            viewModel.state.test {
                awaitItem() // Loading
                val all = awaitItem() as NotesListState.Content
                assertEquals(2, all.notes.size)
                assertTrue(all.hasSharedNotes)
                assertTrue(!all.isSharedView)

                viewModel.showSharedNotes()
                var shared = awaitItem() as NotesListState.Content
                while (!shared.isSharedView) shared = awaitItem() as NotesListState.Content
                assertTrue(shared.isSharedView)
                assertEquals(listOf("shared-1"), shared.notes.map { it.id.value })
            }
        }

    @Test
    fun `shareNote success emits a snackbar event`() =
        runTest(dispatcher.scheduler) {
            val repository = FakeNotesRepository(initialNotes = listOf(sampleNote("n1")))
            val viewModel = repository.createViewModel(currentUser = UserId("me"))

            viewModel.events.test {
                viewModel.shareNote(NoteId("n1"))
                val event = awaitItem() as NotesListEvent.ShowSnackbar
                assertEquals(app.tessera.R.string.notes_share_done, event.messageRes)
            }
        }

    @Test
    fun `shareNote failure emits a snackbar event`() =
        runTest(dispatcher.scheduler) {
            val repository =
                FakeNotesRepository(
                    initialNotes = listOf(sampleNote("n1")),
                    shareResult = Result.failure(IllegalStateException("nope")),
                )
            val viewModel = repository.createViewModel(currentUser = UserId("me"))

            viewModel.events.test {
                viewModel.shareNote(NoteId("n1"))
                val event = awaitItem() as NotesListEvent.ShowSnackbar
                assertEquals(app.tessera.R.string.share_failed_title, event.messageRes)
            }
        }

    @Test
    fun `createNoteDraft stamps the signed-in user as owner`() =
        runTest(dispatcher.scheduler) {
            val repository = FakeNotesRepository(initialNotes = emptyList())
            val viewModel = repository.createViewModel(currentUser = UserId("me"))

            viewModel.createNoteDraft()

            assertEquals(UserId("me"), repository.lastCreateOwnerId)
        }

    @Test
    fun `createNoteDraft leaves owner null when signed out`() =
        runTest(dispatcher.scheduler) {
            val repository = FakeNotesRepository(initialNotes = emptyList())
            val viewModel = repository.createViewModel()

            viewModel.createNoteDraft()

            assertNull(repository.lastCreateOwnerId)
        }

    @Test
    fun `noteTints is empty inside one folder and filled in a search started from it`() =
        runTest(dispatcher.scheduler) {
            val work = Folder(FolderId("work"), "Work", null, 1L, color = "blue")
            val inWork = sampleNote("n1")
            val repository =
                FakeNotesRepository(
                    initialNotes = listOf(inWork, sampleNote("n2"), sampleNote("n4")),
                    searchResults = mapOf("kot" to listOf(inWork, sampleNote("n3"))),
                )
            val folderRepo = FolderRepoStub(
                folders = listOf(work),
                assignments = mapOf(NoteId("n1") to work.id),
                notesInFolder = mapOf(work.id to listOf(inWork)),
            )
            val viewModel = repository.createViewModel(folderRepo = folderRepo)
            val collector = backgroundScope.launch { viewModel.state.collect {} }

            // "All": every card takes its folder colour.
            val all = viewModel.state.first { it is NotesListState.Content && it.notes.size == 3 } as NotesListState.Content
            assertEquals(mapOf(NoteId("n1") to "blue"), all.noteTints)

            // The list of one folder: nothing is tinted.
            viewModel.selectFolder(work.id)
            val inFolder = viewModel.state.first {
                it is NotesListState.Content && it.selectedFolderId == work.id && it.notes.size == 1
            } as NotesListState.Content
            assertTrue(inFolder.noteTints.isEmpty())

            // A search from inside that folder reads every folder, so it is tinted again.
            viewModel.onQueryChange("kot")
            val searched = viewModel.state.first {
                it is NotesListState.Content && it.selectedFolderId == work.id && it.notes.any { n -> n.id.value == "n3" }
            } as NotesListState.Content
            assertEquals(mapOf(NoteId("n1") to "blue"), searched.noteTints)
            collector.cancel()
        }

    @Test
    fun `a taken folder name reaches the caller instead of being swallowed`() =
        runTest(dispatcher.scheduler) {
            val folderRepo = FolderRepoStub(
                folders = listOf(Folder(FolderId("p"), "Parent", null, 1L)),
                saveResult = FolderSaveResult.NameTaken,
            )
            val viewModel = FakeNotesRepository(initialNotes = emptyList()).createViewModel(folderRepo = folderRepo)

            assertEquals(FolderSaveResult.NameTaken, viewModel.createFolder("Work", "blue", null))
            assertEquals(FolderSaveResult.NameTaken, viewModel.createSubfolder(FolderId("p"), "Work", null, "lucide:star"))
            assertEquals(FolderSaveResult.NameTaken, viewModel.updateFolder(FolderId("f"), "Work", "red", null))
        }

    private fun rootFolder(id: String, position: Double) = Folder(FolderId(id), id, null, 0L, position = position)

    private fun rootPlacement(id: String, index: Int) = FolderPlacement(FolderId(id), null, index)

    private fun NotesListViewModel.treeIds() = state.value.folderTree.map { it.folder.id.value }

    private fun TestScope.reorderViewModel(repo: ReorderFolderRepo): NotesListViewModel {
        val viewModel = FakeNotesRepository(initialNotes = emptyList()).createViewModel(folderRepo = repo)
        backgroundScope.launch { viewModel.state.collect {} }
        return viewModel
    }

    private fun threeRoots() = ReorderFolderRepo(listOf(rootFolder("a", 0.0), rootFolder("b", 1.0), rootFolder("c", 2.0)))

    @Test
    fun `reorderFolder shows the new order at once and grows the tick`() =
        runTest(dispatcher.scheduler) {
            val repo = threeRoots().apply { gate = CompletableDeferred() }
            val viewModel = reorderViewModel(repo)
            advanceUntilIdle()
            assertEquals(listOf("a", "b", "c"), viewModel.treeIds())
            assertEquals(0, viewModel.state.value.reorderTick)

            viewModel.reorderFolder(rootPlacement("c", 0))
            advanceUntilIdle()

            assertEquals(listOf("c", "a", "b"), viewModel.treeIds())
            assertEquals(1, viewModel.state.value.reorderTick)
            assertTrue(repo.placed.isEmpty())

            repo.gate!!.complete(Unit)
            advanceUntilIdle()

            assertEquals(listOf(FolderId("c")), repo.placed)
            assertEquals(listOf("c", "a", "b"), viewModel.treeIds())
            assertEquals(1, viewModel.state.value.reorderTick)
        }

    @Test
    fun `two throws in a row are written one by one and both leave the queue`() =
        runTest(dispatcher.scheduler) {
            val repo = threeRoots().apply { gate = CompletableDeferred() }
            val viewModel = reorderViewModel(repo)
            advanceUntilIdle()

            viewModel.reorderFolder(rootPlacement("c", 0))
            viewModel.reorderFolder(rootPlacement("b", 0))
            advanceUntilIdle()

            assertEquals(listOf("b", "c", "a"), viewModel.treeIds())
            assertEquals(2, viewModel.state.value.reorderTick)

            repo.gate!!.complete(Unit)
            advanceUntilIdle()

            assertEquals(listOf(FolderId("c"), FolderId("b")), repo.placed)
            assertEquals(listOf("b", "c", "a"), viewModel.treeIds())

            repo.db.update { list -> list.map { if (it.id.value == "a") it.copy(position = -10.0) else it } }
            repo.invalidate()
            advanceUntilIdle()

            assertEquals(listOf("a", "b", "c"), viewModel.treeIds())
            assertEquals(2, viewModel.state.value.reorderTick)
        }

    @Test
    fun `a throw that changes nothing leaves the queue at once`() =
        runTest(dispatcher.scheduler) {
            val repo = threeRoots()
            val viewModel = reorderViewModel(repo)
            advanceUntilIdle()

            viewModel.reorderFolder(rootPlacement("a", 0))
            advanceUntilIdle()

            assertTrue(repo.placed.isEmpty())
            assertEquals(1, viewModel.state.value.reorderTick)
            repo.db.update { list -> list.map { if (it.id.value == "a") it.copy(position = 10.0) else it } }
            repo.invalidate()
            advanceUntilIdle()

            assertEquals(listOf("b", "c", "a"), viewModel.treeIds())
        }

    @Test
    fun `a fresh tree without the placement after the write releases it at once`() =
        runTest(dispatcher.scheduler) {
            val repo = threeRoots().apply {
                applyPlaced = false
                publishOnPlace = false
            }
            val viewModel = reorderViewModel(repo)
            advanceUntilIdle()

            viewModel.reorderFolder(rootPlacement("c", 0))
            advanceUntilIdle()

            assertEquals(listOf(FolderId("c")), repo.placed)
            assertEquals(listOf("a", "b", "c"), viewModel.treeIds())
            assertEquals(1, viewModel.state.value.reorderTick)
        }

    @Test
    fun `the placement stays until the base emits it, a stale emission does not release it`() =
        runTest(dispatcher.scheduler) {
            val repo = threeRoots().apply { publishOnPlace = false }
            val before = repo.db.value
            val viewModel = reorderViewModel(repo)
            advanceUntilIdle()

            viewModel.reorderFolder(rootPlacement("c", 0))
            advanceUntilIdle()

            assertEquals(listOf("c", "a", "b"), viewModel.treeIds())

            repo.shown = before
            repo.invalidate()
            advanceUntilIdle()

            assertEquals(listOf("c", "a", "b"), viewModel.treeIds())

            repo.shown = null
            repo.invalidate()
            advanceUntilIdle()
            repo.db.update { list -> list.map { if (it.id.value == "a") it.copy(position = 10.0) else it } }
            repo.invalidate()
            advanceUntilIdle()

            assertEquals(listOf("c", "b", "a"), viewModel.treeIds())
        }

    @Test
    fun `an emission with a changed structure releases the placement even when it is not applied`() =
        runTest(dispatcher.scheduler) {
            val repo = threeRoots().apply { publishOnPlace = false }
            val viewModel = reorderViewModel(repo)
            advanceUntilIdle()

            viewModel.reorderFolder(rootPlacement("c", 0))
            advanceUntilIdle()
            assertEquals(listOf("c", "a", "b"), viewModel.treeIds())

            repo.db.value = listOf(rootFolder("a", -5.0), rootFolder("b", 1.0), rootFolder("c", -1.0))
            repo.invalidate()
            advanceUntilIdle()

            assertEquals(listOf("a", "c", "b"), viewModel.treeIds())
        }

    @Test
    fun `dropping the current throw keeps the written ones that still wait for the base`() =
        runTest(dispatcher.scheduler) {
            val repo = threeRoots().apply {
                publishOnPlace = false
                applyOnCall = setOf(1)
            }
            val viewModel = reorderViewModel(repo)
            advanceUntilIdle()

            viewModel.reorderFolder(rootPlacement("c", 0))
            viewModel.reorderFolder(rootPlacement("b", 0))
            advanceUntilIdle()

            assertEquals(listOf(FolderId("c"), FolderId("b")), repo.placed)
            assertEquals(listOf("c", "a", "b"), viewModel.treeIds())
        }

    @Test
    fun `a base emitted before the placement was queued still releases it`() =
        runTest(dispatcher.scheduler) {
            val repo = threeRoots().apply { delayReads = true }
            val original = repo.db.value
            val viewModel = reorderViewModel(repo)
            advanceUntilIdle()

            viewModel.reorderFolder(rootPlacement("c", 0))
            advanceUntilIdle()
            assertEquals(listOf("c", "a", "b"), viewModel.treeIds())

            repo.db.value = original
            repo.invalidate()
            advanceUntilIdle()

            assertEquals(listOf("a", "b", "c"), viewModel.treeIds())
        }

    @Test
    fun `a failed write rolls the row back`() =
        runTest(dispatcher.scheduler) {
            val repo = threeRoots().apply { failOnCall = 1 }
            val viewModel = reorderViewModel(repo)
            advanceUntilIdle()

            viewModel.reorderFolder(rootPlacement("c", 0))
            advanceUntilIdle()

            assertEquals(listOf("a", "b", "c"), viewModel.treeIds())
            assertEquals(1, viewModel.state.value.reorderTick)
        }

    @Test
    fun `a failed write drops itself and everything after, keeps the earlier writes and the unexecuted throws never run`() =
        runTest(dispatcher.scheduler) {
            val repo = ReorderFolderRepo(
                listOf(rootFolder("a", 0.0), rootFolder("b", 1.0), rootFolder("c", 2.0), rootFolder("d", 3.0)),
            ).apply {
                publishOnPlace = false
                failOnCall = 2
            }
            val viewModel = reorderViewModel(repo)
            advanceUntilIdle()

            viewModel.reorderFolder(rootPlacement("d", 0))
            viewModel.reorderFolder(rootPlacement("c", 0))
            viewModel.reorderFolder(rootPlacement("b", 0))

            advanceUntilIdle()

            assertEquals(listOf(FolderId("d")), repo.placed)
            assertEquals(2, repo.calls)
            assertEquals(listOf("d", "a", "b", "c"), viewModel.treeIds())
            assertEquals(3, viewModel.state.value.reorderTick)

            repo.invalidate()
            advanceUntilIdle()

            assertEquals(listOf("d", "a", "b", "c"), viewModel.treeIds())
            repo.db.update { list -> list.map { if (it.id.value == "d") it.copy(position = 10.0) else it } }
            repo.invalidate()
            advanceUntilIdle()
            assertEquals(listOf("a", "b", "c", "d"), viewModel.treeIds())
        }

    @Test
    fun `clearing query returns to observe flow without debounce`() =
        runTest(dispatcher.scheduler) {
            val repository =
                FakeNotesRepository(
                    initialNotes = listOf(sampleNote("local-1", title = "Local")),
                    searchResults = mapOf("jetpack" to listOf(sampleNote("search-1", title = "Jetpack"))),
                )
            val viewModel = repository.createViewModel()

            viewModel.state.test {
                awaitItem()
                awaitItem()

                viewModel.onQueryChange("jetpack")
                awaitItem()
                advanceTimeBy(300)
                awaitItem()

                viewModel.onQueryChange("")

                val firstCleared = awaitItem() as NotesListState.Content
                val cleared =
                    if (firstCleared.notes.single().id.value == "local-1") {
                        firstCleared
                    } else {
                        awaitItem() as NotesListState.Content
                    }
                assertEquals("", cleared.query)
                assertEquals("local-1", cleared.notes.single().id.value)
                assertTrue(repository.observeSubscriptions >= 2)
            }
        }

    private val folderA = Folder(FolderId("a"), "A", null, 1L)
    private val folderB = Folder(FolderId("b"), "B", null, 2L)

    private class SearchScope(
        val viewModel: NotesListViewModel,
        val scope: TestScope,
        val repository: FakeNotesRepository,
    ) {
        fun settled(): NotesListState {
            scope.advanceUntilIdle()
            return viewModel.state.value
        }
    }

    private fun TestScope.searchScope(
        folderBFlow: Flow<List<Note>>? = null,
        deletedGate: Flow<List<Note>>? = null,
        deleted: List<Note> = emptyList(),
    ): SearchScope {
        val repository =
            FakeNotesRepository(
                initialNotes = listOf(
                    sampleNote("n1"),
                    sampleNote("n2", tags = listOf("y")),
                    sampleNote("n3", tags = listOf("x")),
                ),
            )
        repository.deletedFlow.value = deleted
        repository.deletedOverride = deletedGate
        val folderRepo =
            FolderRepoStub(
                folders = listOf(folderA, folderB),
                notesInFolder = mapOf(
                    folderA.id to listOf(sampleNote("n1"), sampleNote("n3", tags = listOf("x"))),
                    folderB.id to listOf(sampleNote("n2", tags = listOf("y"))),
                ),
                notesInFolderFlows = if (folderBFlow == null) emptyMap() else mapOf(folderB.id to folderBFlow),
            )
        val viewModel = repository.createViewModel(folderRepo = folderRepo)
        backgroundScope.launch { viewModel.state.collect {} }
        return SearchScope(viewModel, this, repository).also { it.settled() }
    }

    private fun NotesListState.tags(): Set<String> =
        when (this) {
            is NotesListState.Content -> selectedTags
            is NotesListState.Empty -> selectedTags
            else -> emptySet()
        }

    private fun NotesListState.isSelecting(): Boolean = (this as? NotesListState.Content)?.selectionMode == true

    private fun NotesListState.isAllNotes(): Boolean =
        selectedFolderId == null && !isTrashView && !isArchiveView && !isSharedView && !isPinnedView

    @Test
    fun `S7 search from all notes leaves no tag, period or folder behind after collapse`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel

            vm.expandSearch()
            vm.setSingleTagFilter("x")
            vm.setDatePeriod(DatePeriod.Week)
            vm.setSearchFolder(folderB.id)
            assertEquals(folderB.id, fixture.settled().searchFolderId)

            vm.collapseSearch()
            val after = fixture.settled() as NotesListState.Content

            assertTrue(after.isAllNotes())
            assertTrue(after.tags().isEmpty())
            assertTrue(after.searchTags.isEmpty())
            assertNull(after.searchFolderId)
            assertEquals(DatePeriod.All, after.datePeriod)
            assertEquals(3, after.notes.size)
            assertTrue(!after.searchExpanded)
        }

    @Test
    fun `S1 search from a folder never moves the list section`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel
            vm.selectFolder(folderA.id)
            fixture.settled()

            vm.expandSearch()
            vm.setSearchFolder(folderB.id)
            val inSearch = fixture.settled()
            assertEquals(folderA.id, inSearch.selectedFolderId)
            assertEquals(folderB.id, inSearch.searchFolderId)

            vm.collapseSearch()

            assertEquals(folderA.id, fixture.settled().selectedFolderId)
        }

    @Test
    fun `S4 search from the trash with a folder picked shows live notes and the list section stays trash`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope(deleted = listOf(deletedNote))
            val vm = fixture.viewModel
            vm.showTrashNotes()
            fixture.settled()

            vm.expandSearch()
            vm.setSearchFolder(folderB.id)
            val inSearch = fixture.settled()
            assertEquals(folderB.id, inSearch.searchFolderId)
            assertTrue(!inSearch.isTrashView)
            assertTrue(inSearch.listSection.isTrash)

            vm.collapseSearch()
            val after = fixture.settled()

            assertTrue(after.isTrashView)
            assertNull(after.selectedFolderId)
        }

    @Test
    fun `S1 tags picked by the chips and tags picked in search are separate`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel
            vm.onTagToggle("x")
            fixture.settled()

            vm.expandSearch()
            vm.setSingleTagFilter("y")
            val inSearch = fixture.settled()
            assertEquals(setOf("x"), inSearch.tags())
            assertEquals(setOf("y"), inSearch.searchTags)

            vm.collapseSearch()
            val after = fixture.settled()

            assertEquals(setOf("x"), after.tags())
            assertTrue(after.searchTags.isEmpty())
        }

    @Test
    fun `collapse leaves selection mode`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel
            vm.expandSearch()
            vm.enterSelectionMode(NoteId("n3"))
            assertTrue(fixture.settled().isSelecting())

            vm.collapseSearch()
            val after = fixture.settled() as NotesListState.Content

            assertTrue(!after.isSelecting())
            assertTrue(after.selection.isEmpty())
        }

    @Test
    fun `S7 and S9 collapse keeps chip tags and section, a section change clears them`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel
            vm.expandSearch()
            vm.collapseSearch()
            vm.onTagToggle("x")
            vm.selectFolder(folderA.id)
            vm.onTagToggle("x")
            vm.enterSelectionMode(NoteId("n1"))
            fixture.settled()

            vm.collapseSearch()
            val collapsed = fixture.settled()
            assertEquals(setOf("x"), collapsed.tags())
            assertEquals(folderA.id, collapsed.selectedFolderId)
            assertTrue(!collapsed.isSelecting())

            vm.showTrashNotes()
            val trash = fixture.settled()
            assertTrue(trash.tags().isEmpty())
            assertTrue(trash.isTrashView)
        }

    private fun NotesListState.noteIds(): List<String> =
        (this as? NotesListState.Content)?.notes?.map { it.id.value }.orEmpty()

    private val deletedNote = sampleNote("d1")

    @Test
    fun `search input is any of query, folder, tags or period`() {
        assertTrue(searchHasInput("a", null, emptySet(), DatePeriod.All))
        assertTrue(searchHasInput("", folderB.id, emptySet(), DatePeriod.All))
        assertTrue(searchHasInput("", null, setOf("x"), DatePeriod.All))
        assertTrue(searchHasInput("", null, emptySet(), DatePeriod.Week))
        assertTrue(!searchHasInput("", null, emptySet(), DatePeriod.All))
        assertTrue(!searchHasInput("   ", null, emptySet(), DatePeriod.All))
    }

    @Test
    fun `S2 search opens clean from a folder with a list chip`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel
            vm.selectFolder(folderA.id)
            vm.onTagToggle("x")
            assertEquals(listOf("n3"), fixture.settled().noteIds())

            vm.expandSearch()
            val inSearch = fixture.settled() as NotesListState.Content

            assertTrue(inSearch.searchExpanded)
            assertNull(inSearch.searchFolderId)
            assertTrue(inSearch.searchTags.isEmpty())
            assertEquals(DatePeriod.All, inSearch.datePeriod)
            assertEquals(folderA.id, inSearch.selectedFolderId)
            assertEquals(setOf("x"), inSearch.selectedTags)
            assertEquals(listOf("n1", "n2", "n3"), inSearch.noteIds().sorted())
            assertEquals(listOf("x", "y"), inSearch.availableTags)
        }

    @Test
    fun `S4 search tag and folder filter the results and leave the list alone`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel
            vm.expandSearch()

            vm.setSingleTagFilter("x")
            val tagged = fixture.settled()
            assertEquals(listOf("n3"), tagged.noteIds())
            assertEquals(setOf("x"), tagged.searchTags)
            assertTrue(tagged.tags().isEmpty())

            vm.setSearchFolder(folderA.id)
            val inFolder = fixture.settled()
            assertEquals(folderA.id, inFolder.searchFolderId)
            assertNull(inFolder.selectedFolderId)
            assertEquals(listOf("n3"), inFolder.noteIds())

            vm.setSingleTagFilter(null)
            assertEquals(listOf("n1", "n3"), fixture.settled().noteIds().sorted())
        }

    @Test
    fun `S4 search from the trash keeps the trash source until a folder is picked`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope(deleted = listOf(deletedNote))
            val vm = fixture.viewModel
            vm.showTrashNotes()
            vm.expandSearch()
            val trash = fixture.settled()
            assertTrue(trash.isTrashView)
            assertEquals(listOf("d1"), trash.noteIds())

            vm.setSearchFolder(folderB.id)
            val inFolder = fixture.settled()
            assertTrue(!inFolder.isTrashView)
            assertEquals(listOf("n2"), inFolder.noteIds())
            assertTrue(inFolder.listSection.isTrash)
            assertNull(inFolder.selectedFolderId)

            vm.setSearchFolder(null)
            val back = fixture.settled()
            assertTrue(back.isTrashView)
            assertEquals(listOf("d1"), back.noteIds())
        }

    @Test
    fun `S5 trash flags follow the notes they came with on entry and on exit`() =
        runTest(dispatcher.scheduler) {
            val folderBGate = MutableSharedFlow<List<Note>>()
            val deletedGate = MutableSharedFlow<List<Note>>()
            val fixture = searchScope(folderBFlow = folderBGate, deletedGate = deletedGate)
            val vm = fixture.viewModel
            vm.showTrashNotes()
            fixture.settled()
            deletedGate.emit(listOf(deletedNote))
            assertEquals(listOf("d1"), fixture.settled().noteIds())
            assertTrue(fixture.settled().isTrashView)

            vm.expandSearch()
            vm.setSearchFolder(folderB.id)
            val waitingEntry = fixture.settled()
            assertTrue(waitingEntry.isTrashView)
            assertEquals(listOf("d1"), waitingEntry.noteIds())

            folderBGate.emit(listOf(sampleNote("n2", tags = listOf("y"))))
            val inFolder = fixture.settled()
            assertTrue(!inFolder.isTrashView)
            assertEquals(listOf("n2"), inFolder.noteIds())

            vm.collapseSearch()
            val waitingExit = fixture.settled()
            assertTrue(!waitingExit.isTrashView)
            assertEquals(listOf("n2"), waitingExit.noteIds())
            assertTrue(waitingExit.listSection.isTrash)

            deletedGate.emit(listOf(deletedNote))
            val trash = fixture.settled()
            assertTrue(trash.isTrashView)
            assertEquals(listOf("d1"), trash.noteIds())
        }

    @Test
    fun `S6 setSearchFolder clears the selection`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope(deleted = listOf(deletedNote))
            val vm = fixture.viewModel
            vm.showTrashNotes()
            vm.expandSearch()
            vm.setSearchFolder(folderB.id)
            vm.enterSelectionMode(NoteId("n2"))
            assertTrue(fixture.settled().isSelecting())

            vm.setSearchFolder(null)
            val trash = fixture.settled() as NotesListState.Content

            assertTrue(trash.isTrashView)
            assertTrue(!trash.isSelecting())
            assertTrue(trash.selection.isEmpty())
        }

    @Test
    fun `S7 collapse restores nothing because the list was never touched and clears the search`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel
            vm.selectFolder(folderA.id)
            vm.onTagToggle("x")
            fixture.settled()

            vm.expandSearch()
            vm.setSearchFolder(folderB.id)
            vm.setSingleTagFilter("y")
            vm.setDatePeriod(DatePeriod.Week)
            vm.enterSelectionMode(NoteId("n2"))
            val inSearch = fixture.settled()
            assertEquals(folderB.id, inSearch.searchFolderId)
            assertEquals(setOf("y"), inSearch.searchTags)
            vm.collapseSearch()
            val after = fixture.settled() as NotesListState.Content

            assertTrue(!after.searchExpanded)
            assertEquals(folderA.id, after.selectedFolderId)
            assertEquals(setOf("x"), after.selectedTags)
            assertNull(after.searchFolderId)
            assertTrue(after.searchTags.isEmpty())
            assertEquals(DatePeriod.All, after.datePeriod)
            assertTrue(!after.isSelecting())
        }

    @Test
    fun `S7 section changes neither close the search nor touch its fields`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel
            vm.expandSearch()
            vm.setSearchFolder(folderB.id)
            vm.setSingleTagFilter("y")
            fixture.settled()

            for (change in listOf<() -> Unit>(
                { vm.showTrashNotes() },
                { vm.showArchivedNotes() },
                { vm.showSharedNotes() },
                { vm.showPinnedNotes() },
                { vm.selectFolder(folderA.id) },
                { vm.showAllNotes() },
            )) {
                change()
                val s = fixture.settled()
                assertTrue(s.searchExpanded)
                assertEquals(folderB.id, s.searchFolderId)
                assertEquals(setOf("y"), s.searchTags)
            }
        }

    @Test
    fun `S9 changing the section clears list tags and selection`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope(deleted = listOf(deletedNote))
            val vm = fixture.viewModel
            val changes = listOf<Pair<String, () -> Unit>>(
                "folder" to { vm.selectFolder(folderA.id) },
                "trash" to { vm.showTrashNotes() },
                "archive" to { vm.showArchivedNotes() },
                "shared" to { vm.showSharedNotes() },
                "pinned" to { vm.showPinnedNotes() },
            )
            for ((name, change) in changes) {
                vm.showAllNotes()
                fixture.settled()
                vm.onTagToggle("x")
                vm.enterSelectionMode(NoteId("n3"))
                assertTrue(fixture.settled().isSelecting(), name)

                change()
                val s = fixture.settled()
                assertTrue(s.tags().isEmpty(), name)
                assertTrue(!s.isSelecting(), name)
            }

            vm.showTrashNotes()
            fixture.settled()
            vm.onTagToggle("x")
            vm.selectFolder(folderA.id)
            assertTrue(fixture.settled().tags().isEmpty())
        }

    @Test
    fun `O24 permanent delete skips a live note that is not shown in the trash`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope(deleted = listOf(deletedNote))
            val vm = fixture.viewModel
            vm.showTrashNotes()
            fixture.settled()

            vm.enterSelectionMode(NoteId("n1"))
            fixture.settled()
            vm.permanentlyDeleteSelected()
            fixture.settled()

            assertEquals(emptyList<NoteId>(), fixture.repository.permanentlyDeletedIds)
            assertTrue(!fixture.settled().isSelecting())
        }

    @Test
    fun `O24 permanent delete of a mixed selection removes only the shown deleted note`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope(deleted = listOf(deletedNote))
            val vm = fixture.viewModel
            vm.showTrashNotes()
            fixture.settled()

            vm.enterSelectionMode(deletedNote.id)
            vm.onSelectionToggle(NoteId("n1"))
            fixture.settled()
            vm.permanentlyDeleteSelected()
            fixture.settled()

            assertEquals(listOf(deletedNote.id), fixture.repository.permanentlyDeletedIds)
        }

    @Test
    fun `O24 permanent delete of every shown deleted note removes them all`() =
        runTest(dispatcher.scheduler) {
            val second = sampleNote("d2")
            val fixture = searchScope(deleted = listOf(deletedNote, second))
            val vm = fixture.viewModel
            vm.showTrashNotes()
            fixture.settled()

            vm.enterSelectionMode(deletedNote.id)
            vm.onSelectionToggle(second.id)
            fixture.settled()
            vm.permanentlyDeleteSelected()
            fixture.settled()

            assertEquals(setOf(deletedNote.id, second.id), fixture.repository.permanentlyDeletedIds.toSet())
            assertEquals(2, fixture.repository.permanentlyDeletedIds.size)
        }

    @Test
    fun `S9 the same section keeps list tags and selection`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel
            vm.onTagToggle("x")
            vm.enterSelectionMode(NoteId("n3"))
            fixture.settled()

            vm.showAllNotes()
            vm.selectFolder(null)
            val root = fixture.settled()
            assertEquals(setOf("x"), root.tags())
            assertTrue(root.isSelecting())

            vm.selectFolder(folderA.id)
            vm.onTagToggle("x")
            vm.selectFolder(folderA.id)
            assertEquals(setOf("x"), fixture.settled().tags())
        }

    @Test
    fun `S9 double all-notes call from a folder with a tag clears it and from all notes keeps it`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel
            vm.selectFolder(folderA.id)
            vm.onTagToggle("x")
            fixture.settled()

            vm.showAllNotes()
            vm.selectFolder(null)
            assertTrue(fixture.settled().tags().isEmpty())

            vm.onTagToggle("x")
            fixture.settled()
            vm.showAllNotes()
            vm.selectFolder(null)
            assertEquals(setOf("x"), fixture.settled().tags())
        }

    @Test
    fun `S9 deleting the current folder goes to all notes without tags and the search fields stay`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel
            vm.selectFolder(folderA.id)
            vm.onTagToggle("x")
            fixture.settled()
            vm.expandSearch()
            vm.setSearchFolder(folderB.id)
            vm.setSingleTagFilter("y")
            fixture.settled()

            vm.deleteFolder(folderA.id)
            val after = fixture.settled()

            assertTrue(after.listSection.isRoot)
            assertTrue(after.tags().isEmpty())
            assertEquals(folderB.id, after.searchFolderId)
            assertEquals(setOf("y"), after.searchTags)
        }

    @Test
    fun `S9 deleting the search folder resets it`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel
            vm.expandSearch()
            vm.setSearchFolder(folderB.id)
            assertEquals(folderB.id, fixture.settled().searchFolderId)

            vm.deleteFolder(folderB.id)
            val after = fixture.settled()

            assertNull(after.searchFolderId)
            assertTrue(after.searchExpanded)
        }

    @Test
    fun `S11 after collapse all notes and a folder carry no search filters`() =
        runTest(dispatcher.scheduler) {
            val fixture = searchScope()
            val vm = fixture.viewModel
            vm.expandSearch()
            vm.setSingleTagFilter("y")
            vm.setSearchFolder(folderB.id)
            vm.setDatePeriod(DatePeriod.Today)
            assertEquals(folderB.id, fixture.settled().searchFolderId)
            vm.collapseSearch()

            vm.showAllNotes()
            val all = fixture.settled() as NotesListState.Content
            assertTrue(all.tags().isEmpty())
            assertEquals(DatePeriod.All, all.datePeriod)
            assertEquals(3, all.notes.size)

            vm.selectFolder(folderA.id)
            val inFolder = fixture.settled()
            assertNull(inFolder.searchFolderId)
            assertTrue(inFolder.searchTags.isEmpty())
            assertEquals(folderA.id, inFolder.selectedFolderId)
        }
}

private class FakeNotesRepository(
    initialNotes: List<Note>,
    private val searchResults: Map<String, List<Note>> = emptyMap(),
    private val shareResult: Result<Unit> = Result.success(Unit),
) : NotesRepository {
    private val notesFlow = MutableStateFlow(initialNotes)
    val archivedFlow = MutableStateFlow<List<Note>>(emptyList())
    val archivedCalls = mutableListOf<Pair<NoteId, Boolean>>()

    val searchQueries = mutableListOf<String>()
    var observeSubscriptions = 0

    override fun observeNotes(): Flow<List<Note>> {
        observeSubscriptions += 1
        return notesFlow
    }

    override fun observeNote(id: NoteId): Flow<Note?> = flowOf(notesFlow.value.firstOrNull { it.id == id })

    override fun searchNotes(query: String): Flow<List<Note>> {
        searchQueries += query
        return flowOf(searchResults[query].orEmpty())
    }

    override suspend fun getNote(id: NoteId): Note? = notesFlow.value.firstOrNull { it.id == id }

    var lastCreateOwnerId: UserId? = null
    override suspend fun createNote(ownerId: UserId?): Note {
        lastCreateOwnerId = ownerId
        return sampleNote("created")
    }

    override suspend fun updateNote(note: Note): Note = note

    override suspend fun deleteNote(id: NoteId) {}

    val permanentlyDeletedIds = mutableListOf<NoteId>()
    override suspend fun permanentlyDeleteNote(id: NoteId) {
        permanentlyDeletedIds += id
    }

    override suspend fun restoreNote(id: NoteId) {}

    override suspend fun togglePin(id: NoteId) {}

    override fun observeArchivedNotes(): Flow<List<Note>> = archivedFlow

    val deletedFlow = MutableStateFlow<List<Note>>(emptyList())
    var deletedOverride: Flow<List<Note>>? = null
    override fun observeDeletedNotes(): Flow<List<Note>> = deletedOverride ?: deletedFlow

    override suspend fun setArchived(id: NoteId, archived: Boolean) {
        archivedCalls += id to archived
    }

    override suspend fun shareNote(id: NoteId): Result<Unit> = shareResult
    override suspend fun inviteByEmail(
        id: NoteId,
        email: String,
        role: app.tessera.domain.model.ShareRole,
    ): Result<app.tessera.domain.model.InviteResult> =
        Result.success(app.tessera.domain.model.InviteResult.Added)
    override suspend fun changeRole(
        id: NoteId,
        uid: app.tessera.domain.model.UserId,
        role: app.tessera.domain.model.ShareRole,
    ): Result<Unit> = Result.success(Unit)
    override suspend fun removeMember(id: NoteId, uid: app.tessera.domain.model.UserId): Result<Unit> =
        Result.success(Unit)
    override suspend fun leaveSharedNote(id: NoteId): Result<Unit> = Result.success(Unit)
    override suspend fun unshareNote(id: NoteId): Result<Unit> = Result.success(Unit)
    override fun observeMembers(id: NoteId): Flow<List<app.tessera.domain.model.ShareMember>> =
        kotlinx.coroutines.flow.flowOf(emptyList())

    fun createViewModel(
        currentUser: UserId? = null,
        folderRepo: FolderRepository = app.tessera.test.fakes.FakeFolderRepository(),
    ): NotesListViewModel {
        val authRepository = FakeAuthRepository().apply { this.currentUser.value = currentUser }
        return NotesListViewModel(
            observeNotesUseCase = ObserveNotesUseCase(this),
            searchNotesUseCase = SearchNotesUseCase(this),
            createNoteUseCase = CreateNoteUseCase(this),
            deleteNoteUseCase = DeleteNoteUseCase(this),
            permanentlyDeleteNoteUseCase = app.tessera.domain.usecase.PermanentlyDeleteNoteUseCase(
                this,
                FakeSyncRepository(),
                FakeAuthRepository(),
            ),
            restoreNoteUseCase = RestoreNoteUseCase(this),
            togglePinUseCase = TogglePinUseCase(this),
            getNoteUseCase = app.tessera.domain.usecase.GetNoteUseCase(this),
            updateNoteUseCase = app.tessera.domain.usecase.UpdateNoteUseCase(this),
            duplicateNoteUseCase = app.tessera.domain.usecase.DuplicateNoteUseCase(this),
            archiveNoteUseCase = app.tessera.domain.usecase.ArchiveNoteUseCase(this),
            observeArchivedNotesUseCase = app.tessera.domain.usecase.ObserveArchivedNotesUseCase(this),
            observeDeletedNotesUseCase = app.tessera.domain.usecase.ObserveDeletedNotesUseCase(this),
            observeFoldersUseCase = app.tessera.domain.usecase.ObserveFoldersUseCase(folderRepo),
            observeFolderTreeUseCase = app.tessera.domain.usecase.ObserveFolderTreeUseCase(folderRepo),
            observeFolderAssignmentsUseCase = app.tessera.domain.usecase.ObserveFolderAssignmentsUseCase(folderRepo),
            observeNotesInFolderUseCase = app.tessera.domain.usecase.ObserveNotesInFolderUseCase(folderRepo),
            createFolderUseCase = app.tessera.domain.usecase.CreateFolderUseCase(folderRepo),
            createSubfolderUseCase = app.tessera.domain.usecase.CreateSubfolderUseCase(folderRepo),
            updateFolderUseCase = app.tessera.domain.usecase.UpdateFolderUseCase(folderRepo),
            setTagAppearanceUseCase = SetTagAppearanceUseCase(NoOpTagRepository),
            reorderFolderUseCase = app.tessera.domain.usecase.ReorderFolderUseCase(folderRepo),
            deleteFolderUseCase = app.tessera.domain.usecase.DeleteFolderUseCase(folderRepo),
            moveNoteToFolderUseCase = app.tessera.domain.usecase.MoveNoteToFolderUseCase(folderRepo),
            shareNoteUseCase = app.tessera.domain.usecase.ShareNoteUseCase(this, authRepository),
            userPreferences = FakeUserPreferences(),
            authRepository = authRepository,
        )
    }
}

/** A folder repository with canned folders, assignments, folder lists and one save result. */
private class FolderRepoStub(
    private val folders: List<Folder> = emptyList(),
    private val assignments: Map<NoteId, FolderId> = emptyMap(),
    private val notesInFolder: Map<FolderId, List<Note>> = emptyMap(),
    private val notesInFolderFlows: Map<FolderId, Flow<List<Note>>> = emptyMap(),
    private val saveResult: FolderSaveResult? = null,
) : FolderRepository {
    override fun observeFolders(): Flow<List<Folder>> = flowOf(folders)
    override fun observeFolderTree(): Flow<List<FolderTreeNode>> =
        flowOf(folders.filter { it.parentId == null }.map { root -> FolderTreeNode(root, folders.filter { it.parentId == root.id }) })
    override fun observeFolderForNote(noteId: NoteId): Flow<FolderId?> = flowOf(assignments[noteId])
    override fun observeNotesInFolder(folderId: FolderId): Flow<List<Note>> =
        notesInFolderFlows[folderId] ?: flowOf(notesInFolder[folderId].orEmpty())
    override fun observeFolderAssignments(): Flow<Map<NoteId, FolderId>> = flowOf(assignments)
    override suspend fun createFolder(name: String, color: String?, icon: String?): FolderSaveResult =
        saveResult ?: FolderSaveResult.Saved(Folder(FolderId("new"), name, null, 0L, color, icon))
    override suspend fun createSubfolder(parentId: FolderId, name: String, color: String?, icon: String?): FolderSaveResult =
        saveResult ?: FolderSaveResult.Saved(Folder(FolderId("new"), name, parentId, 0L, color, icon))
    override suspend fun updateFolder(id: FolderId, name: String, color: String?, icon: String?): FolderSaveResult =
        saveResult ?: FolderSaveResult.Saved(Folder(id, name, null, 0L, color, icon))
    override suspend fun deleteFolder(id: FolderId) = Unit
    override suspend fun assignNote(noteId: NoteId, folderId: FolderId?) = Unit
    override suspend fun placeFolder(id: FolderId, parentId: FolderId?, positions: Map<FolderId, Double>) = Unit
}

private class ReorderFolderRepo(initial: List<Folder>) : FolderRepository {
    val db = MutableStateFlow(initial)
    val placed = mutableListOf<FolderId>()
    var gate: CompletableDeferred<Unit>? = null
    var failOnCall: Int? = null
    var applyPlaced = true
    var applyOnCall: Set<Int>? = null
    var delayReads = false
    var publishOnPlace = true
    var shown: List<Folder>? = null
    var calls = 0
        private set
    private val invalidations = MutableSharedFlow<Unit>(extraBufferCapacity = 64)

    fun invalidate() {
        invalidations.tryEmit(Unit)
    }

    private fun List<Folder>.toTree(): List<FolderTreeNode> {
        val ordered = inDisplayOrder()
        return ordered.filter { it.parentId == null }.map { root -> FolderTreeNode(root, ordered.filter { it.parentId == root.id }) }
    }

    override fun observeFolders(): Flow<List<Folder>> = db
    override fun observeFolderTree(): Flow<List<FolderTreeNode>> = flow {
        if (delayReads) delay(1)
        emit(db.value.toTree())
        invalidations.collect { emit((shown ?: db.value).toTree()) }
    }
    override fun observeFolderForNote(noteId: NoteId): Flow<FolderId?> = flowOf(null)
    override fun observeNotesInFolder(folderId: FolderId): Flow<List<Note>> = flowOf(emptyList())
    override fun observeFolderAssignments(): Flow<Map<NoteId, FolderId>> = flowOf(emptyMap())
    override suspend fun createFolder(name: String, color: String?, icon: String?): FolderSaveResult = error("not stubbed")
    override suspend fun createSubfolder(parentId: FolderId, name: String, color: String?, icon: String?): FolderSaveResult =
        error("not stubbed")
    override suspend fun updateFolder(id: FolderId, name: String, color: String?, icon: String?): FolderSaveResult =
        error("not stubbed")
    override suspend fun deleteFolder(id: FolderId) = Unit
    override suspend fun assignNote(noteId: NoteId, folderId: FolderId?) = Unit
    override suspend fun placeFolder(id: FolderId, parentId: FolderId?, positions: Map<FolderId, Double>) {
        calls += 1
        gate?.await()
        if (calls == failOnCall) error("write failed")
        placed += id
        if (applyPlaced && applyOnCall?.contains(calls) != false) {
            db.update { list ->
                list.map { folder ->
                    when {
                        folder.id == id -> folder.copy(parentId = parentId, position = positions[id])
                        positions[folder.id] != null -> folder.copy(position = positions[folder.id])
                        else -> folder
                    }
                }
            }
        }
        if (publishOnPlace) invalidate()
    }
}

private object NoOpTagRepository : TagRepository {
    override fun observeAppearances(): Flow<Map<String, TagAppearance>> = flowOf(emptyMap())
    override suspend fun setAppearance(name: String, color: String?, icon: String?) = Unit
}

private class FakeSyncRepository : app.tessera.domain.repository.SyncRepository {
    override suspend fun syncNow(uid: UserId): Result<Unit> = Result.success(Unit)
    override suspend fun pushLocalChanges(uid: UserId): Result<Unit> = Result.success(Unit)
    override suspend fun purgeTombstones(uid: UserId): Result<Unit> = Result.success(Unit)
    override suspend fun purgeLocalTombstones(): Result<Unit> = Result.success(Unit)
    override suspend fun permanentlyDelete(uid: UserId, ids: List<NoteId>): Result<Unit> = Result.success(Unit)
    override fun observeRemote(uid: UserId): Flow<Unit> = flowOf(Unit)
}

private class FakeAuthRepository : app.tessera.domain.repository.AuthRepository {
    override val currentUser = MutableStateFlow<UserId?>(null)
    override val currentProfile = MutableStateFlow<app.tessera.domain.model.UserProfile?>(null)
    override suspend fun signIn(): Result<UserId> = Result.failure(UnsupportedOperationException())
    override suspend fun signOut() {}
}

private fun sampleNote(
    id: String,
    title: String = "Sample",
    content: String = "Body",
    pinned: Boolean = false,
    tags: List<String> = emptyList(),
): Note =
    Note(
        id = NoteId(id),
        title = title,
        content = content,
        tags = tags.map(::Tag),
        isPinned = pinned,
        createdAt = 1L,
        updatedAt = 1L,
        deletedAt = null,
        syncedAt = null,
        ownerId = null,
    )

private fun sampleSharedNote(id: String): Note =
    sampleNote(id).copy(
        shareState = app.tessera.domain.model.ShareState.Shared(
            members = listOf(
                app.tessera.domain.model.ShareMember(
                    uid = UserId("owner"),
                    displayName = "Owner",
                    email = "owner@example.com",
                    photoUrl = null,
                    role = app.tessera.domain.model.ShareRole.OWNER,
                    joinedAt = 1L,
                ),
            ),
            myRole = app.tessera.domain.model.ShareRole.OWNER,
        ),
    )
