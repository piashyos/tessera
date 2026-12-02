package app.tessera.ui.editor.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.unit.dp
import app.tessera.core.text.notedoc.ParagraphKind
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.editor.engine.FormatState
import app.tessera.ui.editor.engine.ParagraphFormat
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
class ClassicEditorPopupsScreenshotTest {
    @get:Rule val composeRule = createComposeRule()

    private val noActions = object : RichBodyActions {
        override fun toggleBold() {}
        override fun toggleItalic() {}
        override fun toggleStrikethrough() {}
        override fun toggleParagraph() {}
        override fun toggleHeading1() {}
        override fun toggleHeading2() {}
        override fun toggleHeading3() {}
        override fun toggleHeading4() {}
        override fun toggleHeading5() {}
        override fun toggleHeading6() {}
        override fun toggleBulletList() {}
        override fun toggleTaskList() {}
        override fun focusBody() {}
    }

    private fun capture(name: String, dark: Boolean, content: @Composable (HazeState) -> Unit) {
        composeRule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = true) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize()) { content(remember { HazeState() }) }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodes(isRoot()).onFirst().captureRoboImage("ui/editor/$name.png")
    }

    @Composable
    private fun tagPicker(haze: HazeState) = TagPickerPopup(
        visible = true,
        availableTags = listOf("ideas", "kotlin", "work", "personal"),
        onAddTag = {},
        onDismiss = {},
        hazeState = haze,
    )

    @Composable
    private fun link(haze: HazeState, url: String?, invalid: Boolean) = LinkPopup(
        visible = true,
        initialUrl = url,
        onSave = {},
        onRemove = {},
        onDismiss = {},
        hazeState = haze,
        showInvalid = invalid,
    )

    @Composable
    private fun formatMenu(haze: HazeState) = MarkdownFormatMenu(
        expanded = true,
        actions = noActions,
        onDismiss = {},
        hazeState = haze,
        bottomInset = 0.dp,
        formatState = FormatState(paragraph = ParagraphFormat.Single(ParagraphKind.Heading)),
    )

    @Test fun tagPickerLight() = capture("classic_tag_picker_light", false) { tagPicker(it) }

    @Test fun tagPickerDark() = capture("classic_tag_picker_dark", true) { tagPicker(it) }

    @Test fun linkNewLight() = capture("classic_link_popup_new_light", false) { link(it, null, false) }

    @Test fun linkExistingDark() = capture("classic_link_popup_existing_dark", true) { link(it, "https://example.com/articles", false) }

    @Test fun linkInvalidLight() = capture("classic_link_popup_error_light", false) { link(it, "exa mple", true) }

    @Test fun formatMenuLight() = capture("classic_format_menu_light", false) { formatMenu(it) }

    @Test fun formatMenuDark() = capture("classic_format_menu_dark", true) { formatMenu(it) }
}
