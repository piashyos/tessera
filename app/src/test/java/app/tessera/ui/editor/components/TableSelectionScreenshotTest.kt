package app.tessera.ui.editor.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.text.markdownblocks.TableGrid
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
@Config(sdk = [34], qualifiers = "w411dp-h260dp-port-xxhdpi")
class TableSelectionScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val grid = TableGrid(
        listOf("Name", "Qty", "Note"),
        listOf(listOf("Milk", "2", "cold"), listOf("Bread", "1", "fresh"), listOf("Eggs", "12", "")),
        colWidths = listOf(120f, 90f, 120f),
    )

    private val selection = setOf(1 to 0, 1 to 1, 2 to 0, 2 to 1)

    private fun cells(name: String, dark: Boolean, classic: Boolean, palette: ThemePalette = ThemePalette.Default) {
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, palette = palette, classic = classic) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.padding(16.dp)) {
                        CompositionLocalProvider(LocalTableSelection provides selection) {
                            TableBlockEditor(grid = grid, onGridChange = {})
                        }
                    }
                }
            }
        }
        rule.onRoot().captureRoboImage("ui/editor/$name.png")
    }

    @Test fun cellsLight() = cells("table_selection_light", dark = false, classic = false)
    @Test fun cellsLightNeutral() = cells("table_selection_light_neutral", dark = false, classic = false, palette = ThemePalette.NEUTRAL)
    @Test fun cellsLightSage() = cells("table_selection_light_sage", dark = false, classic = false, palette = ThemePalette.SAGE)
    @Test fun cellsDark() = cells("table_selection_dark", dark = true, classic = false)
    @Test fun cellsClassicLight() = cells("classic_table_selection_light", dark = false, classic = true)
    @Test fun cellsClassicDark() = cells("classic_table_selection_dark", dark = true, classic = true)
}
