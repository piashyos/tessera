package app.tessera.ui.notes

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tessera.R
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.NoteId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicNotesListTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int, vararg args: Any) = composeRule.activity.getString(id, *args)

    private fun show(
        classic: Boolean,
        state: NotesListState,
        onExpandSearch: () -> Unit = {},
        onToggleSelectAll: () -> Unit = {},
        onExitSelectionMode: () -> Unit = {},
        onRestoreNotes: (List<NoteId>) -> Unit = {},
        snackbarHostState: SnackbarHostState = SnackbarHostState(),
    ) = showState(classic, mutableStateOf(state), onExpandSearch, onToggleSelectAll, onExitSelectionMode, onRestoreNotes, snackbarHostState)

    private fun showState(
        classic: Boolean,
        state: MutableState<NotesListState>,
        onExpandSearch: () -> Unit = {},
        onToggleSelectAll: () -> Unit = {},
        onExitSelectionMode: () -> Unit = {},
        onRestoreNotes: (List<NoteId>) -> Unit = {},
        snackbarHostState: SnackbarHostState = SnackbarHostState(),
    ) {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                Surface {
                    NotesListScreen(
                        state = state.value,
                        snackbarHostState = snackbarHostState,
                        onQueryChange = {},
                        onTagToggle = {},
                        onToggleViewMode = {},
                        onCreateNote = {},
                        onExpandSearch = onExpandSearch,
                        onToggleSelectAll = onToggleSelectAll,
                        onExitSelectionMode = onExitSelectionMode,
                        onRestoreNotes = onRestoreNotes,
                    )
                }
            }
        }
    }

    @Test
    fun classicShowsFabAndNoSearchPill() {
        show(classic = true, state = classicContentState())

        composeRule.onNodeWithTag(UiTestTags.CreateNoteFab).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.notes_create_note_extended), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(string(R.string.search_hint)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.search_hint)).assertIsDisplayed()
    }

    @Test
    fun notClassicKeepsSearchPill() {
        show(classic = false, state = classicContentState())

        composeRule.onNodeWithText(string(R.string.search_hint)).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.CreateNoteFab, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(string(R.string.notes_create_note_extended), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun classicSearchActionOpensSearch() {
        var expanded = 0
        show(classic = true, state = classicContentState(), onExpandSearch = { expanded++ })

        composeRule.onNodeWithContentDescription(string(R.string.search_hint)).performClick()

        assertEquals(1, expanded)
    }

    @Test
    fun classicSelectionShowsContextualBarWithActionsAndNoFab() {
        var selectAll = 0
        var exited = 0
        show(
            classic = true,
            state = classicContentState(
                viewMode = NotesViewMode.Tiles,
                selectionMode = true,
                selection = setOf(NoteId("note-1")),
            ),
            onToggleSelectAll = { selectAll++ },
            onExitSelectionMode = { exited++ },
        )

        composeRule.onNodeWithText(string(R.string.notes_selection_count, 1)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.note_action_move)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.note_action_delete)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.notes_select_all)).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.notes_exit_selection)).performClick()
        composeRule.onNodeWithTag(UiTestTags.CreateNoteFab).assertDoesNotExist()
        assertEquals(1, selectAll)
        assertEquals(1, exited)
    }

    @Test
    fun classicTrashSelectionOffersRestoreAndDeleteForever() {
        show(
            classic = true,
            state = classicContentState(
                viewMode = NotesViewMode.Tiles,
                selectionMode = true,
                selection = setOf(NoteId("note-1")),
                isTrashView = true,
            ),
        )

        composeRule.onNodeWithContentDescription(string(R.string.note_action_restore)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.note_action_delete_forever)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.note_action_move)).assertDoesNotExist()
    }

    @Test
    fun notClassicSelectionKeepsFloatingToolbarAndNoFab() {
        show(
            classic = false,
            state = classicContentState(
                viewMode = NotesViewMode.Tiles,
                selectionMode = true,
                selection = setOf(NoteId("note-1")),
            ),
        )

        composeRule.onNodeWithContentDescription(string(R.string.note_action_move)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.note_action_delete)).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.CreateNoteFab).assertDoesNotExist()
    }

    @Test
    fun classicSelectionBarIsVisibleAfterTheListWasScrolled() {
        val state = mutableStateOf<NotesListState>(classicContentState(extraNotes = 30))
        showState(classic = true, state = state)

        composeRule.onNodeWithTag(UiTestTags.NotesGrid).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        state.value = classicContentState(extraNotes = 30, selectionMode = true, selection = setOf(NoteId("note-1")))
        composeRule.waitForIdle()

        composeRule.onNodeWithText(string(R.string.notes_selection_count, 1)).assertIsDisplayed()
    }

    @Test
    fun classicTrashRestoreRestoresTheSelectionExitsAndShowsTheSnackbar() {
        val restored = mutableListOf<List<NoteId>>()
        var exited = 0
        val host = SnackbarHostState()
        show(
            classic = true,
            state = classicContentState(
                viewMode = NotesViewMode.Tiles,
                selectionMode = true,
                selection = setOf(NoteId("note-1")),
                isTrashView = true,
            ),
            onExitSelectionMode = { exited++ },
            onRestoreNotes = { restored += it },
            snackbarHostState = host,
        )

        composeRule.onNodeWithContentDescription(string(R.string.note_action_restore)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(listOf(NoteId("note-1"))), restored)
        assertEquals(1, exited)
        assertEquals(string(R.string.note_restored), host.currentSnackbarData?.visuals?.message)
    }

    @Test
    fun classicHidesTheFabWhileSearchIsOpen() {
        show(classic = true, state = classicContentState(searchExpanded = true))

        composeRule.onNodeWithTag(UiTestTags.CreateNoteFab, useUnmergedTree = true).assertDoesNotExist()
    }
}
