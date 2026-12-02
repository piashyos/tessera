package app.tessera.ui.notes

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.NoteId
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicNotesListScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(name: String, darkTheme: Boolean, content: @Composable () -> Unit) {
        composeRule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = true) {
                Surface(modifier = Modifier.fillMaxSize()) { content() }
            }
        }
        composeRule.onRoot().captureRoboImage("ui/notes/$name.png")
    }

    @Composable
    private fun screen(state: NotesListState, snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }) {
        NotesListScreen(
            state = state,
            snackbarHostState = snackbarHostState,
            onQueryChange = {},
            onTagToggle = {},
            onToggleViewMode = {},
            onCreateNote = {},
        )
    }

    @Test fun listLight() = capture("classic_notes_list_light", darkTheme = false) { screen(classicContentState()) }

    @Test fun listDark() = capture("classic_notes_list_dark", darkTheme = true) { screen(classicContentState()) }

    @Test fun tilesLight() = capture("classic_notes_tiles_light", darkTheme = false) {
        screen(classicContentState(viewMode = NotesViewMode.Tiles))
    }

    @Test fun tilesDark() = capture("classic_notes_tiles_dark", darkTheme = true) {
        screen(classicContentState(viewMode = NotesViewMode.Tiles))
    }

    @Test fun selectionLight() = capture("classic_notes_selection_light", darkTheme = false) {
        screen(classicContentState(selectionMode = true, selection = setOf(NoteId("note-1"), NoteId("note-2"))))
    }

    @Test fun selectionDark() = capture("classic_notes_selection_dark", darkTheme = true) {
        screen(classicContentState(selectionMode = true, selection = setOf(NoteId("note-1"), NoteId("note-2"))))
    }

    @Test fun emptyLight() = capture("classic_notes_empty_light", darkTheme = false) { screen(classicEmptyState()) }

    @Test fun emptyDark() = capture("classic_notes_empty_dark", darkTheme = true) { screen(classicEmptyState()) }

    @Test fun snackbarLight() = captureSnackbar("classic_notes_snackbar_light", darkTheme = false)

    @Test fun snackbarDark() = captureSnackbar("classic_notes_snackbar_dark", darkTheme = true)

    private fun captureSnackbar(name: String, darkTheme: Boolean) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = true) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val host = remember { SnackbarHostState() }
                    LaunchedEffect(Unit) { host.showSnackbar(message = "Note deleted", actionLabel = "Undo") }
                    screen(classicContentState(), host)
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onRoot().captureRoboImage("ui/notes/$name.png")
    }
}
