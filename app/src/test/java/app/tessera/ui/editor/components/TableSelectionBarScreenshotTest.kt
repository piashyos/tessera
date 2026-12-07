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
@Config(sdk = [34], qualifiers = "w800dp-h200dp-land-xxhdpi")
class TableSelectionBarScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val format = TableFormatBar(
        active = setOf(Mark.Bold),
        canFormat = true,
        align = null,
        onToggleMark = {},
        onPlain = {},
        onAlign = {},
    )

    private fun bar(name: String, dark: Boolean, classic: Boolean) {
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Box(Modifier.padding(8.dp).width(640.dp)) {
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
                            selecting = true,
                        )
                    }
                }
            }
        }
        rule.onRoot().captureRoboImage("ui/editor/$name.png")
    }

    @Test fun barLight() = bar("table_actions_bar_selection_light", dark = false, classic = false)
    @Test fun barDark() = bar("table_actions_bar_selection_dark", dark = true, classic = false)
    @Test fun barClassicLight() = bar("classic_table_actions_bar_selection_light", dark = false, classic = true)
    @Test fun barClassicDark() = bar("classic_table_actions_bar_selection_dark", dark = true, classic = true)
}
