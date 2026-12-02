package app.tessera.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.NoteId
import app.tessera.ui.editor.NoteEditorScreen
import app.tessera.ui.editor.NoteEditorState
import app.tessera.ui.notes.NotesListScreen
import app.tessera.ui.notes.classicContentState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp")
class ClassicListDetailScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var host: ListHostActions? = null

    private fun show(darkTheme: Boolean) {
        composeRule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = true) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    ClassicListDetail(
                        createDraft = { NoteId("draft") },
                        onOpenEditor = { _, _ -> },
                        directive = PaneScaffoldDirective.Default.copy(maxHorizontalPartitions = 2),
                        editorEntry = { _, _, _, _, _, _ ->
                            NoteEditorScreen(
                                state = NoteEditorState(
                                    folderBreadcrumb = listOf("Work", "Projects"),
                                    content = "# Material You redesign\n\nPinned cards, search overlay, and folder drawer now drive the list.",
                                    tags = listOf("android"),
                                    isPinned = true,
                                    availableTags = emptyList(),
                                    isLoading = false,
                                ),
                                onContentChange = {},
                                onAddTag = {},
                                onRemoveTag = {},
                                onTogglePin = {},
                                onBack = {},
                                onDelete = {},
                            )
                        },
                    ) { actions ->
                        host = actions
                        NotesListScreen(
                            state = classicContentState(),
                            snackbarHostState = remember { SnackbarHostState() },
                            onQueryChange = {},
                            onTagToggle = {},
                            onToggleViewMode = {},
                            onCreateNote = {},
                            openedNoteId = actions.openedNoteId,
                        )
                    }
                }
            }
        }
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("ui/navigation/$name.png")
    }

    @Test fun placeholderLight() {
        show(darkTheme = false)
        capture("classic_list_detail_placeholder_light")
    }

    @Test fun placeholderDark() {
        show(darkTheme = true)
        capture("classic_list_detail_placeholder_dark")
    }

    @Test fun openNoteLight() {
        show(darkTheme = false)
        composeRule.runOnUiThread { host!!.openNote(NoteId("note-1"), false) }
        capture("classic_list_detail_open_light")
    }

    @Test fun openNoteDark() {
        show(darkTheme = true)
        composeRule.runOnUiThread { host!!.openNote(NoteId("note-1"), false) }
        capture("classic_list_detail_open_dark")
    }
}
