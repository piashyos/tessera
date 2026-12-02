package app.tessera.ui.navigation

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.notes.NotesListScreen
import app.tessera.ui.notes.NotesViewMode
import app.tessera.ui.notes.classicContentState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class NotesListHostTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun plain() = ListHostActions(
        openNote = { _, _ -> },
        createNote = {},
        guardNote = { _, action -> action() },
        guardNotes = { _, action -> action() },
        guardLeave = { action -> action() },
    )

    @Test
    fun theListKeepsItsScrollWhenClassicIsToggledEitherWay() {
        var classic by mutableStateOf(false)
        var listState: LazyListState? = null
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                NotesListHost(
                    plainActions = plain(),
                    createDraft = { error("unused") },
                    onOpenEditor = { _, _ -> },
                    listHandlesBack = false,
                    contentShown = true,
                    viewModeName = "List",
                ) { actions, list, grid ->
                    listState = list
                    NotesListScreen(
                        state = classicContentState(extraNotes = 40),
                        snackbarHostState = remember { SnackbarHostState() },
                        onQueryChange = {},
                        onTagToggle = {},
                        onToggleViewMode = {},
                        onCreateNote = {},
                        openedNoteId = actions.openedNoteId,
                        listState = list,
                        gridState = grid,
                    )
                }
            }
        }

        composeRule.onNodeWithTag(UiTestTags.NotesGrid).performScrollToIndex(20)
        composeRule.waitForIdle()
        val scrolled = listState!!.firstVisibleItemIndex
        assertTrue("scrolled: $scrolled", scrolled >= 10)

        classic = true
        composeRule.waitForIdle()
        assertEquals(scrolled.toDouble(), listState!!.firstVisibleItemIndex.toDouble(), 1.0)

        classic = false
        composeRule.waitForIdle()
        assertEquals(scrolled.toDouble(), listState!!.firstVisibleItemIndex.toDouble(), 1.0)
    }

    private fun setHost(
        contentShown: () -> Boolean,
        viewModeName: () -> String?,
        tiles: Boolean,
        onStates: (LazyListState, LazyGridState) -> Unit,
        setContent: ((@Composable () -> Unit) -> Unit)? = null,
    ) {
        val body: @Composable () -> Unit = {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = false) {
                NotesListHost(
                    plainActions = plain(),
                    createDraft = { error("unused") },
                    onOpenEditor = { _, _ -> },
                    listHandlesBack = false,
                    contentShown = contentShown(),
                    viewModeName = viewModeName(),
                ) { actions, list, grid ->
                    onStates(list, grid)
                    NotesListScreen(
                        state = classicContentState(
                            viewMode = if (tiles) NotesViewMode.Tiles else NotesViewMode.List,
                            extraNotes = 40,
                        ),
                        snackbarHostState = remember { SnackbarHostState() },
                        onQueryChange = {},
                        onTagToggle = {},
                        onToggleViewMode = {},
                        onCreateNote = {},
                        openedNoteId = actions.openedNoteId,
                        listState = list,
                        gridState = grid,
                    )
                }
            }
        }
        if (setContent != null) setContent(body) else composeRule.setContent(body)
    }

    @Test
    fun theListKeepsItsPositionWhenOnlyTheViewModeChanges() {
        var mode by mutableStateOf("List")
        var listState: LazyListState? = null
        setHost({ true }, { mode }, tiles = false, onStates = { list, _ -> listState = list })

        composeRule.onNodeWithTag(UiTestTags.NotesGrid).performScrollToIndex(20)
        composeRule.waitForIdle()
        val scrolled = listState!!.firstVisibleItemIndex
        assertTrue(scrolled >= 10)

        mode = "Tiles"
        composeRule.waitForIdle()
        assertEquals(scrolled, listState!!.firstVisibleItemIndex)
    }

    @Test
    fun theListOpensAtTheTopAfterLeavingContent() {
        var content by mutableStateOf(true)
        var listState: LazyListState? = null
        setHost({ content }, { "List" }, tiles = false, onStates = { list, _ -> listState = list })

        composeRule.onNodeWithTag(UiTestTags.NotesGrid).performScrollToIndex(20)
        composeRule.waitForIdle()
        assertTrue(listState!!.firstVisibleItemIndex >= 10)

        content = false
        composeRule.waitForIdle()
        content = true
        composeRule.waitForIdle()
        assertEquals(0, listState!!.firstVisibleItemIndex)
    }

    @Test
    fun enteringTilesOpensTheGridAtTheTop() {
        var mode by mutableStateOf("Tiles")
        var gridState: LazyGridState? = null
        setHost({ true }, { mode }, tiles = true, onStates = { _, grid -> gridState = grid })

        composeRule.onNodeWithTag(UiTestTags.NotesGrid).performScrollToIndex(20)
        composeRule.waitForIdle()
        assertTrue(gridState!!.firstVisibleItemIndex >= 10)

        mode = "List"
        composeRule.waitForIdle()
        mode = "Tiles"
        composeRule.waitForIdle()
        assertEquals(0, gridState!!.firstVisibleItemIndex)
    }

    @Test
    fun theScrollIsRestoredAfterAFrameOfLoading() {
        val restoration = StateRestorationTester(composeRule)
        var content = true
        var tick by mutableStateOf(0)
        var listState: LazyListState? = null
        setHost({ tick.let { content } }, { "List" }, tiles = false, onStates = { list, _ -> listState = list }, setContent = { c -> restoration.setContent(c) })

        composeRule.onNodeWithTag(UiTestTags.NotesGrid).performScrollToIndex(20)
        composeRule.waitForIdle()
        val scrolled = listState!!.firstVisibleItemIndex
        assertTrue(scrolled >= 10)

        content = false
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        content = true
        tick++
        composeRule.waitForIdle()

        assertEquals(scrolled, listState!!.firstVisibleItemIndex)
    }
}
