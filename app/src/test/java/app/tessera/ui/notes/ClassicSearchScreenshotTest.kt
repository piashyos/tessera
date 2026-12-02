package app.tessera.ui.notes

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.tessera.core.ui.theme.TesseraTheme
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
class ClassicSearchScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(name: String, darkTheme: Boolean, state: NotesListState) {
        composeRule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = true) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    NotesListScreen(
                        state = state,
                        snackbarHostState = SnackbarHostState(),
                        onQueryChange = {},
                        onTagToggle = {},
                        onToggleViewMode = {},
                        onCreateNote = {},
                    )
                }
            }
        }
        composeRule.onRoot().captureRoboImage("ui/notes/$name.png")
    }

    private fun landing() =
        classicContentState(searchExpanded = true, recentSearches = listOf("compose", "groceries"))

    private fun results() = classicContentState(searchExpanded = true, query = "list")

    @Test fun landingLight() = capture("classic_search_landing_light", darkTheme = false, state = landing())

    @Test fun landingDark() = capture("classic_search_landing_dark", darkTheme = true, state = landing())

    @Test fun resultsLight() = capture("classic_search_results_light", darkTheme = false, state = results())

    @Test fun resultsDark() = capture("classic_search_results_dark", darkTheme = true, state = results())
}
