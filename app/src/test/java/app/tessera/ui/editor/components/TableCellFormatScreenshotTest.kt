package app.tessera.ui.editor.components

import android.os.Looper
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class TableCellFormatScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val md = "Text above.\n" +
        "<!-- tessera:cols=120,120,120;align=lcr,rlc,clr -->\n" +
        "| **Bold** | *Italic* | <u>Under</u> |\n" +
        "| --- | --- | --- |\n" +
        "| ~~Strike~~ | `code` | [link](https://example.com) |\n" +
        "| **b** *i* <u>u</u> ~~s~~ | plain | **bold** *italic* |\n" +
        "Text below."

    private fun capture(name: String, dark: Boolean, classic: Boolean) {
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    NoteBody(
                        markdown = md,
                        onMarkdownChange = {},
                        onActionsReady = {},
                        onFormatStateChanged = {},
                        editable = true,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    )
                }
            }
        }
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        rule.onAllNodes(isRoot()).onFirst().captureRoboImage("ui/editor/$name.png")
    }

    @Test fun light() = capture("table_format_light", dark = false, classic = false)
    @Test fun dark() = capture("table_format_dark", dark = true, classic = false)
    @Test fun classicLight() = capture("classic_table_format_light", dark = false, classic = true)
    @Test fun classicDark() = capture("classic_table_format_dark", dark = true, classic = true)
}
