package app.tessera.ui.editor.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.editor.engine.TesseraEditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class CheckboxRoundTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private class Box(val left: Int, val top: Int, val right: Int, val bottom: Int)

    private fun drawnCheckedBox(classic: Boolean): Pair<Bitmap, Box> {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, palette = ThemePalette.SLATE, classic = classic) {
                NoteBody(
                    markdown = "- [x] done",
                    onMarkdownChange = {},
                    onActionsReady = {},
                    onFormatStateChanged = {},
                    editable = true,
                )
            }
        }
        rule.waitForIdle()
        fun find(v: View): TesseraEditText? =
            if (v is TesseraEditText) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val editor = find(rule.activity.window.decorView) ?: error("no editor")
        lateinit var bitmap: Bitmap
        rule.runOnUiThread {
            val w = 400
            editor.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            val h = editor.measuredHeight.coerceAtLeast(60)
            editor.layout(0, 0, w, h)
            bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            editor.draw(Canvas(bitmap))
        }
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = -1
        var bottom = -1
        for (y in 0 until minOf(bitmap.height, 140)) for (x in 0 until 70) {
            val pixel = bitmap.getPixel(x, y)
            val tinted = kotlin.math.abs(((pixel shr 16) and 0xFF) - (pixel and 0xFF)) > 20
            if (((pixel ushr 24) and 0xFF) >= 200 && tinted) {
                left = minOf(left, x); top = minOf(top, y); right = maxOf(right, x); bottom = maxOf(bottom, y)
            }
        }
        assertTrue("the checkbox was drawn", right > left && bottom > top)
        return bitmap to Box(left, top, right, bottom)
    }

    private fun assertRound(classic: Boolean) {
        val (bitmap, box) = drawnCheckedBox(classic)
        val size = box.right - box.left + 1
        assertEquals("a square ${box.left},${box.top},${box.right},${box.bottom}", size.toFloat(), (box.bottom - box.top + 1).toFloat(), 2f)
        val inset = (size * 0.1f).toInt()
        val cornerAlpha = (bitmap.getPixel(box.left + inset, box.top + inset) ushr 24) and 0xFF
        val centerAlpha = (bitmap.getPixel((box.left + box.right) / 2, box.top + inset + 2) ushr 24) and 0xFF
        assertTrue("the corner of the box is empty: alpha $cornerAlpha", cornerAlpha < 100)
        assertTrue("the box itself is filled: alpha $centerAlpha", centerAlpha >= 200)
    }

    @Test fun the_checkbox_of_a_list_is_round_in_the_tessera_skin() = assertRound(classic = false)

    @Test fun the_checkbox_of_a_list_is_round_in_the_classic_skin() = assertRound(classic = true)
}
