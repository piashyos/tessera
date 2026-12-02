package app.tessera.ui.share

import androidx.compose.ui.test.junit4.createComposeRule
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.Note
import app.tessera.domain.model.NoteId
import app.tessera.domain.model.Tag
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicShareSheetScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun note(id: String, title: String, content: String) =
        Note(
            id = NoteId(id),
            title = title,
            content = content,
            tags = emptyList<Tag>(),
            isPinned = false,
            createdAt = 1L,
            updatedAt = 1L,
            deletedAt = null,
            syncedAt = null,
            ownerId = null,
        )

    private fun capture(name: String, darkTheme: Boolean, state: ShareUiState) {
        composeRule.setContent {
            TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = true) {
                ShareSheet(
                    state = state,
                    pickerNotes = listOf(note("n1", "Grocery list", "Milk, eggs, bread"), note("n2", "Reading list", "Kotlin")),
                    pickerQuery = "",
                    onTextChange = {},
                    onQueryChange = {},
                    onSelectNewNote = {},
                    onSelectNote = {},
                    onAddTag = {},
                    onRemoveTag = {},
                    onSave = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage("ui/share/$name.png")
    }

    private fun shared() =
        ShareUiState(
            text = "https://example.com/articles/a-shared-link\n\nSomething worth keeping.",
            sharedText = "https://example.com/articles/a-shared-link",
            tags = listOf("reading", "links"),
        )

    @Test fun composeLight() = capture("classic_share_sheet_light", false, shared())

    @Test fun composeDark() = capture("classic_share_sheet_dark", true, shared())
}
