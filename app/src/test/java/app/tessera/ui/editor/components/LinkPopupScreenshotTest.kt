package app.tessera.ui.editor.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.tessera.core.ui.theme.TesseraTheme
import com.github.takahirom.roborazzi.captureRoboImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Screenshots of the link dialog (link spec §4.4): a new link, an error, an existing link (with "Remove"), light + dark. New, no goldens yet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class LinkPopupScreenshotTest {
    @get:Rule val composeRule = createComposeRule()

    private fun capture(name: String, dark: Boolean, content: @Composable (HazeState) -> Unit) {
        composeRule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val haze = remember { HazeState() }
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().hazeSource(haze))
                        content(haze)
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage("ui/editor/$name.png")
    }

    private fun popup(initialUrl: String?, invalid: Boolean): @Composable (HazeState) -> Unit = { haze ->
        LinkPopup(visible = true, initialUrl = initialUrl, onSave = {}, onRemove = {}, onDismiss = {}, hazeState = haze, showInvalid = invalid)
    }

    @Test fun newLight() = capture("link_popup_new_light", false, popup(null, false))
    @Test fun newDark() = capture("link_popup_new_dark", true, popup(null, false))
    @Test fun errorLight() = capture("link_popup_error_light", false, popup("exa mple", true))
    @Test fun errorDark() = capture("link_popup_error_dark", true, popup("exa mple", true))
    @Test fun existingLight() = capture("link_popup_existing_light", false, popup("https://example.com/articles/links", false))
    @Test fun existingDark() = capture("link_popup_existing_dark", true, popup("https://example.com/articles/links", false))
}
