package app.tessera.ui.notes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import app.tessera.core.ui.tessera.EmojiCatalog
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.notes.components.AppearancePopup
import app.tessera.ui.notes.components.FolderPickerPopup
import app.tessera.ui.notes.components.SearchOption
import app.tessera.ui.notes.components.SearchOptionPopup
import com.github.takahirom.roborazzi.captureRoboImage
import dev.chrisbanes.haze.HazeState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicNotesPopupsScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(name: String, dark: Boolean, content: @Composable (HazeState) -> Unit) {
        composeRule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = true) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize()) { content(remember { HazeState() }) }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodes(isRoot()).onFirst().captureRoboImage("ui/notes/$name.png")
    }

    @Composable
    private fun folderAppearance(haze: HazeState) = AppearancePopup(
        visible = true,
        title = "Edit folder",
        name = "Projects",
        initialColor = "indigo",
        initialIcon = "lucide:lightbulb",
        showReset = true,
        onSave = { _, _, _ -> },
        onDismiss = {},
        hazeState = haze,
        emojiCategories = EmojiCatalog,
    )

    @Composable
    private fun tagAppearance(haze: HazeState) = AppearancePopup(
        visible = true,
        title = "#compose",
        name = null,
        initialColor = "teal",
        initialIcon = null,
        showReset = true,
        onSave = { _, _, _ -> },
        onDismiss = {},
        hazeState = haze,
        emojiCategories = EmojiCatalog,
    )

    @Composable
    private fun folderPicker(haze: HazeState) = FolderPickerPopup(
        visible = true,
        folders = classicFolders(),
        onPick = {},
        onDismiss = {},
        hazeState = haze,
    )

    @Composable
    private fun searchOptions(haze: HazeState) = SearchOptionPopup(
        visible = true,
        title = "Period",
        options = listOf(SearchOption("All", "All time"), SearchOption("Today", "Today"), SearchOption("Week", "This week")),
        selectedKey = "Today",
        onPick = {},
        onDismiss = {},
        hazeState = haze,
    )

    @Test fun folderAppearanceLight() = capture("classic_popup_folder_light", false) { folderAppearance(it) }

    @Test fun folderAppearanceDark() = capture("classic_popup_folder_dark", true) { folderAppearance(it) }

    @Test fun tagAppearanceLight() = capture("classic_popup_tag_light", false) { tagAppearance(it) }

    @Test fun folderPickerLight() = capture("classic_popup_folder_picker_light", false) { folderPicker(it) }

    @Test fun folderPickerDark() = capture("classic_popup_folder_picker_dark", true) { folderPicker(it) }

    @Test fun searchOptionsLight() = capture("classic_popup_search_options_light", false) { searchOptions(it) }
}
