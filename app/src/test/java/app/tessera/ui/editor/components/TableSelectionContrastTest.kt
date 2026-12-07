package app.tessera.ui.editor.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.text.markdownblocks.TableGrid
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h260dp-port-xxhdpi")
class TableSelectionContrastTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val grid = TableGrid(
        listOf("", "", ""),
        listOf(listOf("", "", ""), listOf("", "", "")),
        colWidths = listOf(120f, 90f, 120f),
    )

    private val selection = setOf(1 to 0, 1 to 1)

    private fun luminanceOf(argb: Int): Double {
        fun lin(v: Int): Double = (v / 255.0).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        return 0.2126 * lin((argb shr 16) and 255) + 0.7152 * lin((argb shr 8) and 255) + 0.0722 * lin(argb and 255)
    }

    private fun contrastOfSelectedCell(dark: Boolean, classic: Boolean, palette: ThemePalette): Double {
        val geometry = TableCellGeometry()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, palette = palette, classic = classic) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.padding(16.dp)) {
                        CompositionLocalProvider(LocalTableSelection provides selection, LocalTableCellGeometry provides geometry) {
                            TableBlockEditor(grid = grid, onGridChange = {})
                        }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        val bitmap = android.graphics.Bitmap.createBitmap(1200, 800, android.graphics.Bitmap.Config.ARGB_8888)
        rule.runOnUiThread {
            val root = rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)
            root.draw(android.graphics.Canvas(bitmap))
        }
        fun centerPixel(cell: Pair<Int, Int>): Int {
            val c = assertNotNull_(geometry.cells[cell])
            val p: Offset = c.positionInRoot()
            return bitmap.getPixel((p.x + c.size.width * 0.1f).toInt(), (p.y + c.size.height * 0.5f).toInt())
        }
        val selected = luminanceOf(centerPixel(1 to 0))
        val plain = luminanceOf(centerPixel(1 to 2))
        return (maxOf(selected, plain) + 0.05) / (minOf(selected, plain) + 0.05)
    }

    private fun <T : Any> assertNotNull_(v: T?): T { assertNotNull(v); return v!! }

    private fun check(dark: Boolean, classic: Boolean, palette: ThemePalette) {
        val ratio = contrastOfSelectedCell(dark, classic, palette)
        assertTrue("a selected cell against a plain one: $ratio", ratio >= MIN_RATIO)
    }

    @Test fun tesseraLightWarm() = check(false, false, ThemePalette.WARM)
    @Test fun tesseraLightNeutral() = check(false, false, ThemePalette.NEUTRAL)
    @Test fun tesseraLightSlate() = check(false, false, ThemePalette.SLATE)
    @Test fun tesseraLightSage() = check(false, false, ThemePalette.SAGE)
    @Test fun tesseraDarkWarm() = check(true, false, ThemePalette.WARM)
    @Test fun tesseraDarkNeutral() = check(true, false, ThemePalette.NEUTRAL)
    @Test fun tesseraDarkSlate() = check(true, false, ThemePalette.SLATE)
    @Test fun tesseraDarkSage() = check(true, false, ThemePalette.SAGE)
    @Test fun classicLight() = check(false, true, ThemePalette.WARM)
    @Test fun classicDark() = check(true, true, ThemePalette.WARM)

    private companion object {
        const val MIN_RATIO = 1.2
    }
}
