package app.tessera.ui.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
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
class ClassicNoteEditorScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(name: String, darkTheme: Boolean, state: NoteEditorState) {
        composeRule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = true) {
                Surface(modifier = Modifier.fillMaxSize()) { editor(state) }
            }
        }
        composeRule.onAllNodes(isRoot()).onFirst().captureRoboImage("ui/editor/$name.png")
    }

    @Composable
    private fun editor(state: NoteEditorState) {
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

    private val updated = java.time.Instant.parse("2024-06-12T12:00:00Z").toEpochMilli()

    private fun content() =
        NoteEditorState(
            folderBreadcrumb = listOf("Work", "Projects"),
            updatedAt = updated,
            content = "# Material You redesign\n\n## Plan\n\n- [x] Draft the spec\n- [ ] Review the screens\n\nFinal QA pass for the Tessera editor surface.",
            tags = listOf("android", "compose"),
            isPinned = true,
            availableTags = listOf("ideas", "kotlin"),
            isLoading = false,
        )

    private fun empty() =
        NoteEditorState(
            content = "",
            tags = emptyList(),
            isPinned = false,
            availableTags = listOf("ideas", "kotlin"),
            isLoading = false,
        )

    private fun table() =
        NoteEditorState(
            content = "# Sprint plan\n\n| Task | Owner |\n| --- | --- |\n| Design | Ann |\n| Build | Lee |",
            tags = listOf("planning"),
            isPinned = false,
            availableTags = listOf("ideas", "kotlin"),
            isLoading = false,
        )

    @Test fun contentLight() = capture("classic_editor_content_light", darkTheme = false, state = content())

    @Test fun contentDark() = capture("classic_editor_content_dark", darkTheme = true, state = content())

    @Test fun emptyLight() = capture("classic_editor_empty_light", darkTheme = false, state = empty())

    @Test fun emptyDark() = capture("classic_editor_empty_dark", darkTheme = true, state = empty())

    @Test fun tableLight() = capture("classic_editor_table_light", darkTheme = false, state = table())

    @Test fun tableDark() = capture("classic_editor_table_dark", darkTheme = true, state = table())
}
