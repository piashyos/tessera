package app.tessera.ui.notes

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.height
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import app.tessera.R
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.notes.components.SearchScreen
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
class ClassicPillMetricsTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private data class Pill(val top: Float, val height: Float, val iconLeft: Float, val hintLeft: Float)

    private fun string(id: Int) = composeRule.activity.getString(id)

    private fun measureList(fontScale: Float): Pill {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
                    Surface {
                        NotesListScreen(
                            state = classicContentState(),
                            snackbarHostState = SnackbarHostState(),
                            onQueryChange = {},
                            onTagToggle = {},
                            onToggleViewMode = {},
                            onCreateNote = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val pill = composeRule.onNodeWithText(string(R.string.search_hint)).getUnclippedBoundsInRoot()
        val icon = composeRule.onNodeWithContentDescription(string(R.string.folders_open_drawer)).getUnclippedBoundsInRoot()
        val hint = composeRule.onNodeWithText(string(R.string.search_hint), useUnmergedTree = true).getUnclippedBoundsInRoot()
        return Pill(pill.top.value, pill.height.value, icon.left.value, hint.left.value)
    }

    private fun measureSearch(fontScale: Float): Pill {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
                    Surface {
                        SearchScreen(
                            query = "",
                            onQueryChange = {},
                            onSubmitQuery = {},
                            onCollapse = {},
                            showResults = false,
                            folderValue = "All",
                            tagValue = "-",
                            periodValue = "All time",
                            recentSearches = emptyList(),
                            popularTags = emptyList(),
                            onPickFolder = {},
                            onPickTag = {},
                            onPickPeriod = {},
                            onRecentClick = {},
                            onRecentRemove = {},
                            onClearHistory = {},
                            onPopularTagClick = {},
                            resultsContent = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val pill = composeRule.onNodeWithText(string(R.string.search_hint)).getUnclippedBoundsInRoot()
        val icon = composeRule.onNodeWithContentDescription(string(R.string.search_close)).getUnclippedBoundsInRoot()
        val hint = composeRule.onNodeWithText(string(R.string.search_hint), useUnmergedTree = true).getUnclippedBoundsInRoot()
        return Pill(pill.top.value, pill.height.value, icon.left.value, hint.left.value)
    }

    private fun assertReference(actual: Pill, what: String) {
        assertEquals("$what: top", 8f, actual.top, 0.5f)
        assertEquals("$what: height", 56f, actual.height, 0.5f)
        assertEquals("$what: icon left", 24f, actual.iconLeft, 0.5f)
        assertEquals("$what: hint left", 68f, actual.hintLeft, 0.5f)
    }

    @Test
    fun theListPillIsTheSameAtDefaultFontScale() = assertReference(measureList(1f), "list x1.0")

    @Test
    fun theListPillIsTheSameAtLargeFontScale() = assertReference(measureList(1.3f), "list x1.3")

    @Test
    fun theSearchPillIsTheSameAtDefaultFontScale() = assertReference(measureSearch(1f), "search x1.0")

    @Test
    fun theSearchPillIsTheSameAtLargeFontScale() = assertReference(measureSearch(1.3f), "search x1.3")
}
