package app.tessera.ui.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.onNodeWithContentDescription
import app.tessera.ui.editor.components.EditorFormatBar
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicNoteEditorTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val updated = java.time.Instant.parse("2024-06-12T12:00:00Z").toEpochMilli()

    private val state = NoteEditorState(
        folderBreadcrumb = listOf("Work", "Projects"),
        updatedAt = updated,
        content = "Title\n\nBody",
        tags = listOf("android"),
        isPinned = false,
        availableTags = emptyList(),
        isLoading = false,
    )

    private fun show(classic: Boolean) {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    NoteEditorScreen(
                        state = state,
                        onContentChange = {},
                        onAddTag = {},
                        onRemoveTag = {},
                        onTogglePin = {},
                        onBack = {},
                        onDelete = {},
                    )
                }
            }
        }
    }

    @Test
    fun classicShowsDateInBodyBelowTheTopBarAndPathInTheTitle() {
        show(classic = true)

        composeRule.onNodeWithText("Work › Projects").assertIsDisplayed()
        val date = composeRule.onNodeWithTag(UiTestTags.EditorDate)
        date.assertIsDisplayed()
        val topBar = composeRule.onNodeWithTag(UiTestTags.EditorTopBar).getUnclippedBoundsInRoot()
        assertTrue(date.getUnclippedBoundsInRoot().top >= topBar.bottom)
    }

    @Test
    fun formatBarUsesToggleButtonsOnlyForToggles() {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
                BottomAppBar(windowInsets = WindowInsets(0)) {
                    EditorFormatBar(actions = null, modifier = Modifier.weight(1f))
                }
            }
        }

        composeRule.onNodeWithContentDescription("Bold").assertIsDisplayed().assertIsOff()
        composeRule.onNodeWithContentDescription("Undo").assertIsDisplayed()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ToggleableState))
    }

    @Test
    fun notClassicHasNoDateLine() {
        show(classic = false)

        composeRule.onNodeWithTag(UiTestTags.EditorDate).assertDoesNotExist()
    }
}
