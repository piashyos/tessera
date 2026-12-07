package app.tessera.ui.editor.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.tessera.core.text.markdownblocks.CellAlign
import app.tessera.core.text.notedoc.Mark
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
@Config(sdk = [34], qualifiers = "w600dp-h200dp-land-xxhdpi")
class TableActionsBarFormatScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val format = TableFormatBar(
        active = setOf(Mark.Bold),
        canFormat = true,
        align = CellAlign.Center,
        onToggleMark = {},
        onPlain = {},
        onAlign = {},
    )

    private fun capture(name: String, dark: Boolean, classic: Boolean) {
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Box(Modifier.padding(8.dp).width(560.dp)) {
                        TableActionsBar(
                            canRemoveRow = true,
                            canRemoveColumn = true,
                            canMoveUp = true,
                            canMoveDown = true,
                            onAddRow = {},
                            onRemoveRow = {},
                            onAddColumn = {},
                            onRemoveColumn = {},
                            onMoveUp = {},
                            onMoveDown = {},
                            onDeleteTable = {},
                            format = format,
                        )
                    }
                }
            }
        }
        rule.onRoot().captureRoboImage("ui/editor/$name.png")
    }

    @Test fun light() = capture("table_actions_bar_format_light", dark = false, classic = false)
    @Test fun dark() = capture("table_actions_bar_format_dark", dark = true, classic = false)
    @Test fun classicLight() = capture("classic_table_actions_bar_format_light", dark = false, classic = true)
    @Test fun classicDark() = capture("classic_table_actions_bar_format_dark", dark = true, classic = true)
}
