package app.tessera.ui.notes

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performClick
import app.tessera.R
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.Note
import app.tessera.domain.model.NoteId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private enum class SectionKind { Trash, Archive, Shared, Pinned, Folder }

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
abstract class NotesListSectionBackContract(private val classic: Boolean) {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var trapped = 0
    private var drawer: DrawerState? = null
    private var drawerScope: CoroutineScope? = null

    @Before
    fun registerTrap() {
        composeRule.activity.onBackPressedDispatcher.addCallback(
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    trapped++
                }
            },
        )
    }

    private val notANoteCard =
        SemanticsMatcher("is not a note card") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("note_card") != true
        }

    private val notASwipeAction =
        SemanticsMatcher("is not a swipe action") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("swipe_action") != true
        }

    private fun string(id: Int) = composeRule.activity.getString(id)

    private fun sectionState(kind: SectionKind, empty: Boolean): NotesListState =
        when {
            empty -> NotesListState.Empty(
                query = "",
                availableTags = emptyList(),
                selectedTags = emptySet(),
                viewMode = NotesViewMode.List,
                folders = classicFolders(),
                folderTree = classicFolderTree(),
                selectedFolderId = if (kind == SectionKind.Folder) FolderId("work") else null,
                isTrashView = kind == SectionKind.Trash,
                isArchiveView = kind == SectionKind.Archive,
                isSharedView = kind == SectionKind.Shared,
                isPinnedView = kind == SectionKind.Pinned,
                hasSharedNotes = true,
            )
            else -> classicContentState().copy(
                folders = classicFolders(),
                folderTree = classicFolderTree(),
                selectedFolderId = if (kind == SectionKind.Folder) FolderId("work") else null,
                isTrashView = kind == SectionKind.Trash,
                isArchiveView = kind == SectionKind.Archive,
                isSharedView = kind == SectionKind.Shared,
                isPinnedView = kind == SectionKind.Pinned,
                hasSharedNotes = true,
            )
        }

    private fun folderContent(
        searchExpanded: Boolean = false,
        selectionMode: Boolean = false,
    ): NotesListState =
        classicContentState(
            searchExpanded = searchExpanded,
            selectionMode = selectionMode,
            selection = if (selectionMode) setOf(NoteId("note-1")) else emptySet(),
        ).copy(
            folders = classicFolders(),
            folderTree = classicFolderTree(),
            selectedFolderId = FolderId("work"),
            hasSharedNotes = true,
        )

    private fun allNotes(): NotesListState =
        classicContentState().copy(
            folders = classicFolders(),
            folderTree = classicFolderTree(),
            hasSharedNotes = true,
        )

    private fun show(
        state: MutableState<NotesListState>,
        openedNoteId: NoteId? = null,
        drawerInitial: DrawerValue = DrawerValue.Closed,
        onShowAllNotes: () -> Unit = {},
        onCollapseSearch: () -> Unit = {},
        onExitSelectionMode: () -> Unit = {},
        onShowTrash: () -> Unit = {},
        onSelectFolder: (FolderId?) -> Unit = {},
        onSetSearchFolder: (FolderId?) -> Unit = {},
        onDeleteNote: (Note) -> Unit = {},
        onPermanentlyDelete: (Note) -> Unit = {},
        onRestoreNote: (NoteId) -> Unit = {},
        onArchiveNote: (NoteId, Boolean) -> Unit = { _, _ -> },
        onDeleteSelected: () -> List<NoteId> = { emptyList() },
        onPermanentlyDeleteSelected: () -> Unit = {},
    ) {
        composeRule.setContent {
            val drawerState = rememberDrawerState(drawerInitial)
            drawer = drawerState
            drawerScope = rememberCoroutineScope()
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                Surface {
                    NotesListScreen(
                        state = state.value,
                        snackbarHostState = SnackbarHostState(),
                        drawerState = drawerState,
                        openedNoteId = openedNoteId,
                        onQueryChange = {},
                        onTagToggle = {},
                        onToggleViewMode = {},
                        onCreateNote = {},
                        onShowAllNotes = onShowAllNotes,
                        onCollapseSearch = onCollapseSearch,
                        onExitSelectionMode = onExitSelectionMode,
                        onShowTrash = onShowTrash,
                        onSelectFolder = onSelectFolder,
                        onSetSearchFolder = onSetSearchFolder,
                        onDeleteNote = onDeleteNote,
                        onPermanentlyDelete = onPermanentlyDelete,
                        onRestoreNote = onRestoreNote,
                        onArchiveNote = onArchiveNote,
                        onDeleteSelected = onDeleteSelected,
                        onPermanentlyDeleteSelected = onPermanentlyDeleteSelected,
                    )
                }
            }
        }
    }

    private fun back() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    @Test
    fun backInEverySectionGoesToAllNotes() {
        var shown = 0
        val state = mutableStateOf(sectionState(SectionKind.Trash, empty = false))
        show(state, onShowAllNotes = { shown++ })

        var expected = 0
        for (empty in listOf(false, true)) {
            for (kind in SectionKind.entries) {
                state.value = sectionState(kind, empty)
                composeRule.waitForIdle()
                back()
                expected++
                assertEquals("$kind empty=$empty", expected, shown)
            }
        }
        assertEquals(0, trapped)
    }

    @Test
    fun backClosesAPopupOpenedBeforeEnteringTheSectionFirst() {
        var shown = 0
        val state = mutableStateOf(allNotes())
        show(state, onShowAllNotes = { shown++ })

        composeRule.onNodeWithTag(UiTestTags.TagFilterToggle).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText("#android") and notANoteCard).performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(UiTestTags.PopupScrim).assertExists()

        state.value = folderContent()
        composeRule.waitForIdle()
        back()

        composeRule.onNodeWithTag(UiTestTags.PopupScrim).assertDoesNotExist()
        assertEquals(0, shown)
        assertEquals(0, trapped)
    }

    @Test
    fun backInAllNotesLeavesTheScreenToTheSystem() {
        var shown = 0
        show(mutableStateOf(allNotes()), onShowAllNotes = { shown++ })

        back()

        assertEquals(0, shown)
        assertEquals(1, trapped)
    }

    @Test
    fun backWithSearchOpenInAFolderCollapsesSearch() {
        var shown = 0
        var collapsed = 0
        show(
            mutableStateOf(folderContent(searchExpanded = true)),
            onShowAllNotes = { shown++ },
            onCollapseSearch = { collapsed++ },
        )

        back()

        assertEquals(1, collapsed)
        assertEquals(0, shown)
        assertEquals(0, trapped)
    }

    @Test
    fun backWithSelectionInAFolderExitsSelection() {
        var shown = 0
        var exited = 0
        show(
            mutableStateOf(folderContent(selectionMode = true)),
            onShowAllNotes = { shown++ },
            onExitSelectionMode = { exited++ },
        )

        back()

        assertEquals(1, exited)
        assertEquals(0, shown)
        assertEquals(0, trapped)
    }

    @Test
    fun backWithSearchAndSelectionTogetherCollapsesSearch() {
        var shown = 0
        var collapsed = 0
        var exited = 0
        show(
            mutableStateOf(folderContent(searchExpanded = true, selectionMode = true)),
            onShowAllNotes = { shown++ },
            onCollapseSearch = { collapsed++ },
            onExitSelectionMode = { exited++ },
        )

        back()

        assertEquals(1, collapsed)
        assertEquals(0, exited)
        assertEquals(0, shown)
    }

    @Test
    fun backWithTheDrawerOpenInAFolderClosesTheDrawerOnly() {
        var shown = 0
        show(
            mutableStateOf(folderContent()),
            drawerInitial = DrawerValue.Open,
            onShowAllNotes = { shown++ },
        )
        composeRule.waitForIdle()

        back()

        assertEquals(DrawerValue.Closed, drawer!!.currentValue)
        assertEquals(0, shown)
        assertEquals(0, trapped)
    }

    @Test
    fun backWhileTheDrawerIsOpeningClosesTheDrawerOnly() {
        var shown = 0
        composeRule.mainClock.autoAdvance = false
        show(mutableStateOf(folderContent()), onShowAllNotes = { shown++ })
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.runOnUiThread { drawerScope!!.launch { drawer!!.open() } }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(DrawerValue.Closed, drawer!!.currentValue)
        assertEquals(DrawerValue.Open, drawer!!.targetValue)

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(1_000)

        assertEquals(0, shown)
        assertEquals(0, trapped)
        assertEquals(DrawerValue.Closed, drawer!!.targetValue)
    }

    @Test
    fun backInAllNotesWhileTheDrawerIsOpeningClosesTheDrawerOnly() {
        var shown = 0
        composeRule.mainClock.autoAdvance = false
        show(mutableStateOf(allNotes()), onShowAllNotes = { shown++ })
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.runOnUiThread { drawerScope!!.launch { drawer!!.open() } }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(DrawerValue.Closed, drawer!!.currentValue)
        assertEquals(DrawerValue.Open, drawer!!.targetValue)

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(1_000)

        assertEquals(0, shown)
        assertEquals(0, trapped)
        assertEquals(DrawerValue.Closed, drawer!!.targetValue)
    }

    @Test
    fun backInAllNotesAfterTheDrawerClosedLeavesTheApp() {
        var shown = 0
        composeRule.mainClock.autoAdvance = false
        show(mutableStateOf(allNotes()), onShowAllNotes = { shown++ })
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.runOnUiThread { drawerScope!!.launch { drawer!!.open() } }
        composeRule.mainClock.advanceTimeBy(2_000)
        assertEquals(DrawerValue.Open, drawer!!.currentValue)
        composeRule.runOnUiThread { drawerScope!!.launch { drawer!!.close() } }
        composeRule.mainClock.advanceTimeBy(2_000)
        assertEquals(DrawerValue.Closed, drawer!!.currentValue)
        assertEquals(DrawerValue.Closed, drawer!!.targetValue)

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals(1, trapped)
        assertEquals(0, shown)
    }

    @Test
    fun backWithANoteOpenInAFolderIsNotTakenByTheList() {
        var shown = 0
        show(
            mutableStateOf(folderContent()),
            openedNoteId = NoteId("note-1"),
            onShowAllNotes = { shown++ },
        )

        back()

        assertEquals(0, shown)
        assertEquals(1, trapped)
    }

    @Test
    fun drawerTrashWithSearchOpenCollapsesSearchFirst() {
        val events = mutableListOf<String>()
        show(
            mutableStateOf(folderContent(searchExpanded = true)),
            drawerInitial = DrawerValue.Open,
            onCollapseSearch = { events += "collapse" },
            onShowTrash = { events += "trash" },
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithText(string(R.string.drawer_trash)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("collapse", "trash"), events)
    }

    @Test
    fun drawerFolderWithSearchOpenCollapsesSearchFirst() {
        val events = mutableListOf<String>()
        show(
            mutableStateOf(folderContent(searchExpanded = true)),
            drawerInitial = DrawerValue.Open,
            onCollapseSearch = { events += "collapse" },
            onSelectFolder = { events += "folder:${it?.value}" },
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Personal").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("collapse", "folder:personal"), events)
    }

    @Test
    fun drawerTrashWithoutSearchDoesNotCollapseSearch() {
        val events = mutableListOf<String>()
        show(
            mutableStateOf(folderContent()),
            drawerInitial = DrawerValue.Open,
            onCollapseSearch = { events += "collapse" },
            onShowTrash = { events += "trash" },
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithText(string(R.string.drawer_trash)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("trash"), events)
    }

    private fun searchFrom(
        section: ListSection,
        isTrashView: Boolean = false,
        searchFolderId: FolderId? = null,
        searchTags: Set<String> = emptySet(),
        searchExpanded: Boolean = true,
    ): NotesListState =
        classicContentState(searchExpanded = searchExpanded).copy(
            folders = classicFolders(),
            folderTree = classicFolderTree(),
            isTrashView = isTrashView,
            hasSharedNotes = true,
            listSectionOverride = section,
            searchFolderId = searchFolderId,
            searchTags = searchTags,
        )

    private fun pressEvery(noteId: String, key: String) {
        val nodes = composeRule.onAllNodesWithTag(UiTestTags.swipeAction(noteId, key), useUnmergedTree = true)
        val count = nodes.fetchSemanticsNodes().size
        for (i in 0 until count) {
            nodes[i].performSemanticsAction(SemanticsActions.OnClick)
            composeRule.waitForIdle()
        }
        assertEquals(2, count)
    }

    @Test
    fun searchFolderPickerWritesTheSearchFolderOnly() {
        val events = mutableListOf<String>()
        show(
            mutableStateOf(folderContent(searchExpanded = true)),
            onShowAllNotes = { events += "all" },
            onSelectFolder = { events += "select" },
            onSetSearchFolder = { events += "search:${it?.value}" },
        )

        composeRule.onNodeWithText(string(R.string.search_filter_folder)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.folder_picker_none)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("search:null"), events)
    }

    @Test
    fun searchOpenedInAFolderWithoutInputShowsSuggestionsNotResults() {
        show(mutableStateOf(folderContent(searchExpanded = true)))

        composeRule.onNodeWithText(string(R.string.search_popular_tags), ignoreCase = true).assertExists()
    }

    @Test
    fun searchWithAnyFilterInputShowsResults() {
        val state = mutableStateOf<NotesListState>(folderContent(searchExpanded = true))
        show(state)
        composeRule.onNodeWithText(string(R.string.search_popular_tags), ignoreCase = true).assertExists()

        state.value = searchFrom(ListSection(folderId = FolderId("work")), searchTags = setOf("android"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.search_popular_tags), ignoreCase = true).assertDoesNotExist()

        state.value = searchFrom(ListSection(folderId = FolderId("work")), searchFolderId = FolderId("personal"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.search_popular_tags), ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun searchResultsOfLiveNotesPickedFromTheTrashGetTheOrdinaryActions() {
        val deleted = mutableListOf<String>()
        val archived = mutableListOf<String>()
        val forever = mutableListOf<String>()
        show(
            mutableStateOf(
                searchFrom(
                    ListSection(isTrash = true),
                    isTrashView = false,
                    searchFolderId = FolderId("work"),
                ),
            ),
            onDeleteNote = { deleted += it.id.value },
            onPermanentlyDelete = { forever += it.id.value },
            onArchiveNote = { id, flag -> archived += "${id.value}:$flag" },
        )

        pressEvery("note-1", "delete")
        pressEvery("note-1", "archive")

        assertEquals(true, deleted.isNotEmpty())
        assertEquals(true, archived.isNotEmpty())
        assertEquals(emptyList<String>(), forever)
        assertEquals(true, archived.all { it == "note-1:true" })
    }

    @Test
    fun searchResultsInTheTrashGetTheTrashActions() {
        val deleted = mutableListOf<String>()
        val restored = mutableListOf<String>()
        val forever = mutableListOf<String>()
        show(
            mutableStateOf(
                searchFrom(
                    ListSection(isTrash = true),
                    isTrashView = true,
                    searchTags = setOf("android"),
                ),
            ),
            onDeleteNote = { deleted += it.id.value },
            onPermanentlyDelete = { forever += it.id.value },
            onRestoreNote = { restored += it.value },
        )

        pressEvery("note-1", "delete")
        pressEvery("note-1", "restore")

        assertEquals(emptyList<String>(), deleted)
        assertEquals(true, forever.isNotEmpty())
        assertEquals(true, restored.isNotEmpty())
    }

    @Test
    fun selectionDeleteOfLiveNotesInATrashSectionIsNotPermanent() {
        var soft = 0
        var forever = 0
        val state = classicContentState(
            selectionMode = true,
            selection = setOf(NoteId("note-1")),
        ).copy(
            folders = classicFolders(),
            folderTree = classicFolderTree(),
            isTrashView = false,
            hasSharedNotes = true,
            listSectionOverride = ListSection(isTrash = true),
        )
        show(
            mutableStateOf(state),
            onDeleteSelected = { soft++; emptyList() },
            onPermanentlyDeleteSelected = { forever++ },
        )

        composeRule.onNode(
            hasContentDescription(string(R.string.note_action_delete)) and hasClickAction() and notASwipeAction,
        ).performClick()
        composeRule.waitForIdle()

        assertEquals(1, soft)
        assertEquals(0, forever)
    }

    @Test
    fun theHeaderFollowsTheListSectionNotTheSourceOfTheShownNotes() {
        val state = mutableStateOf(allNotes())
        show(state)
        composeRule.waitForIdle()
        val before = composeRule.onAllNodesWithText(string(R.string.drawer_trash)).fetchSemanticsNodes().size

        state.value = searchFrom(ListSection(isTrash = true), isTrashView = false, searchExpanded = false)
        composeRule.waitForIdle()
        val after = composeRule.onAllNodesWithText(string(R.string.drawer_trash)).fetchSemanticsNodes().size

        assertEquals(before + 1, after)
    }

    private fun openSheetOfGroceryList() {
        composeRule.onAllNodes(hasText("Grocery list") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))[0]
            .performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.note_action_delete)).assertExists()
    }

    @Test
    fun theSheetOfALiveNoteKeepsTheOrdinaryActionsWhenTheSourceTurnsIntoTheTrash() {
        val deleted = mutableListOf<String>()
        val forever = mutableListOf<String>()
        val state = mutableStateOf(
            searchFrom(ListSection(isTrash = true), isTrashView = false, searchFolderId = FolderId("work")),
        )
        show(
            state,
            onDeleteNote = { deleted += it.id.value },
            onPermanentlyDelete = { forever += it.id.value },
        )
        openSheetOfGroceryList()

        state.value = (state.value as NotesListState.Content).copy(isTrashView = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.note_action_delete)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("note-2"), deleted)
        assertEquals(emptyList<String>(), forever)
    }

    @Test
    fun theSheetOfATrashedNoteKeepsTheTrashActionsWhenTheSourceTurnsLive() {
        val deleted = mutableListOf<String>()
        val forever = mutableListOf<String>()
        val state = mutableStateOf(
            searchFrom(ListSection(isTrash = true), isTrashView = true, searchExpanded = false),
        )
        show(
            state,
            onDeleteNote = { deleted += it.id.value },
            onPermanentlyDelete = { forever += it.id.value },
        )
        openSheetOfGroceryList()

        state.value = (state.value as NotesListState.Content).copy(isTrashView = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.note_action_delete)).performClick()
        composeRule.waitForIdle()

        assertEquals(emptyList<String>(), deleted)
        assertEquals(listOf("note-2"), forever)
    }

    @Test
    fun theSheetOfATrashedNoteStillRestoresWhenTheSourceTurnsLive() {
        val restored = mutableListOf<String>()
        val state = mutableStateOf(
            searchFrom(ListSection(isTrash = true), isTrashView = true, searchExpanded = false),
        )
        show(state, onRestoreNote = { restored += it.value })
        openSheetOfGroceryList()

        state.value = (state.value as NotesListState.Content).copy(isTrashView = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.note_action_restore)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("note-2"), restored)
    }

    @Test
    fun backWithSearchOpenOverATrashSectionCollapsesSearch() {
        var shown = 0
        var collapsed = 0
        show(
            mutableStateOf(
                searchFrom(ListSection(isTrash = true), isTrashView = false, searchFolderId = FolderId("work")),
            ),
            onShowAllNotes = { shown++ },
            onCollapseSearch = { collapsed++ },
        )

        back()

        assertEquals(1, collapsed)
        assertEquals(0, shown)
    }
}

class NotesListSectionBackTesseraTest : NotesListSectionBackContract(classic = false)

class NotesListSectionBackClassicTest : NotesListSectionBackContract(classic = true)
