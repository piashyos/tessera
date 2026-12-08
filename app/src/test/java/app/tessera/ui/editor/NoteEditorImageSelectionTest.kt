package app.tessera.ui.editor

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.core.view.drawToBitmap
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.parseImageRef
import app.tessera.ui.editor.engine.FakeImageSource
import app.tessera.ui.editor.engine.ImageResult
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
class NoteEditorImageSelectionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val source = FakeImageSource()
    private var primary = 0
    private var handleInset = 0f

    private fun editor(): TesseraEditText {
        fun find(v: View): TesseraEditText? =
            if (v is TesseraEditText) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(rule.activity.window.decorView) ?: error("no editor")
    }

    private fun settle() {
        repeat(2) {
            rule.runOnUiThread {
                val e = editor()
                e.measure(View.MeasureSpec.makeMeasureSpec(e.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(e.height, View.MeasureSpec.EXACTLY))
                e.layout(0, 0, e.width, e.height)
                e.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(maxOf(e.width, 1), maxOf(e.height, 1), android.graphics.Bitmap.Config.ARGB_8888)))
            }
            rule.waitForIdle()
        }
    }

    private fun openTallImageScrolledPastTheTop(
        read: (List<androidx.compose.ui.geometry.Offset>) -> Float = { c -> c.maxOf { it.y } },
        target: () -> Int = { editorTop() + editor().height - 500 },
    ) {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                primary = MaterialTheme.colorScheme.primary.toArgb()
                handleInset = with(androidx.compose.ui.platform.LocalDensity.current) {
                    val radius = MaterialTheme.shapes.medium.topStart.toPx(androidx.compose.ui.geometry.Size(10000f, 10000f), this)
                    val stroke = 2.dp.toPx()
                    radius - (radius - stroke / 2f) / kotlin.math.sqrt(2f)
                }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    NoteEditorScreen(
                        state = NoteEditorState(content = "![](tessera-img://x)\n\nsome text", isLoading = false, isOwner = true),
                        imageSource = source,
                        onContentChange = {}, onAddTag = {}, onRemoveTag = {}, onTogglePin = {}, onBack = {}, onDelete = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.runOnUiThread { source.deliver(source.requests.first(), ImageResult.Loaded(FakeImageSource.drawable(900, 3600))) }
        settle()
        rule.runOnUiThread {
            val e = editor()
            val at = e.text!!.indexOf('￼')
            e.requestFocus()
            e.setSelection(at, at + 1)
        }
        settle()
        val goal = target()
        repeat(6) {
            val gap = (read(resizeHandleCenters()) - goal).toInt()
            if (Math.abs(gap) < 40) return
            rule.runOnUiThread { editor().scrollTo(0, editor().scrollY + gap) }
            settle()
        }
    }

    private fun resizeHandleCenters() =
        rule.onAllNodesWithContentDescription("Resize image").fetchSemanticsNodes().map { it.positionInWindow + androidx.compose.ui.geometry.Offset(it.size.width / 2f, it.size.height / 2f) }

    private fun editorTop(): Int = IntArray(2).also { editor().getLocationOnScreen(it) }[1]

    private fun isPrimary(pixel: Int): Boolean {
        fun d(shift: Int) = Math.abs(((pixel shr shift) and 0xFF) - ((primary shr shift) and 0xFF))
        return d(16) < 12 && d(8) < 12 && d(0) < 12
    }

    @Test fun the_frame_of_a_tall_image_scrolled_past_the_top_ends_at_the_image_bottom_and_stays_below_the_header() {
        openTallImageScrolledPastTheTop()

        val centers = resizeHandleCenters()
        val top = centers.minOf { it.y }
        val bottom = centers.maxOf { it.y } + handleInset
        val left = centers.minOf { it.x } - handleInset
        val right = centers.maxOf { it.x } + handleInset
        val window = editorTop()
        assertTrue("the image top is above the editor window: $top / $window", top < window)
        assertTrue("the image bottom is inside the window: $bottom / $window / ${editor().height} / scrollY ${editor().scrollY} / $centers", bottom > window && bottom < window + editor().height)

        val bitmap = rule.activity.window.decorView.drawToBitmap()
        val x = ((left + right) / 2f).toInt()
        val lastFrameRow = (bottom.toInt() + 10 downTo window).firstOrNull { isPrimary(bitmap.getPixel(x, it)) }
            ?: error("no frame in column $x: bottom $bottom, window $window, bitmap ${bitmap.width}x${bitmap.height}, primary ${Integer.toHexString(primary)}, handles $centers, sample ${Integer.toHexString(bitmap.getPixel(x, bottom.toInt() - 1))}")
        assertTrue("the frame ends at the image bottom: row $lastFrameRow, bottom $bottom", Math.abs(lastFrameRow - (bottom - 1f)) <= 1.5f)

        val side = (left + 3f).toInt()
        val inHeader = (0 until window).filter { isPrimary(bitmap.getPixel(side, it)) }
        assertTrue("the frame draws over the header at rows $inHeader", inHeader.isEmpty())
    }

    @Test fun the_rotate_button_of_a_tall_image_scrolled_past_the_top_is_pinned_inside_the_editor_window_and_takes_a_tap() {
        openTallImageScrolledPastTheTop()

        val rotate = rule.onNodeWithContentDescription("Rotate image 90 degrees")
        rotate.assertIsDisplayed()
        val bounds = rotate.fetchSemanticsNode().boundsInWindow
        val window = editorTop()
        assertTrue("the button is inside the editor window: ${bounds.top} / $window", bounds.top >= window - 1f)
        assertTrue("the button is inside the editor window: ${bounds.bottom}", bounds.bottom <= window + editor().height)
        rotate.performTouchInput { click() }
        rule.waitForIdle()
        val src = Regex("tessera-img://[^)]*").find(editor().markdown())!!.value
        assertEquals(90, parseImageRef(src)!!.rotDegrees)
    }

    private fun markdownRef() = parseImageRef(Regex("tessera-img://[^)]*").find(editor().markdown())!!.value)!!

    @Test fun a_hidden_top_handle_of_a_tall_image_scrolled_past_the_top_takes_no_touches_over_the_header() {
        openTallImageScrolledPastTheTop(read = { c -> c.minOf { it.y } }, target = { editorTop() - 100 })

        val centers = resizeHandleCenters()
        val window = editorTop()
        val top = centers.minOf { it.y }
        assertTrue("the image top is over the header: $top / $window", top > 0f && top < window)
        val handle = centers.filter { it.y == top }.maxByOrNull { it.x }!!
        val before = markdownRef()

        rule.onRoot().performTouchInput { swipe(handle, Offset(handle.x - 300f, handle.y), 200) }
        rule.waitForIdle()

        assertEquals("the image was resized through a handle hidden over the header", before.wPercent, markdownRef().wPercent)
    }

    @Test fun the_rotate_button_of_an_image_whose_bottom_is_near_the_top_edge_leaves_with_it_and_is_not_over_the_header() {
        openTallImageScrolledPastTheTop(read = { c -> c.maxOf { it.y } }, target = { editorTop() + 50 })

        val centers = resizeHandleCenters()
        val window = editorTop()
        val bottom = centers.maxOf { it.y }
        assertTrue("the image bottom is within 36dp under the top edge: $bottom / $window", bottom > window && bottom < window + 108f)
        val x = (centers.minOf { it.x } + centers.maxOf { it.x }) / 2f

        val bitmap = rule.activity.window.decorView.drawToBitmap()
        val inHeader = (0 until window).filter { isPrimary(bitmap.getPixel(x.toInt(), it)) }
        assertTrue("the rotate button draws over the header at rows $inHeader", inHeader.isEmpty())

        rule.onRoot().performTouchInput { click(Offset(x, window - 30f)) }
        rule.waitForIdle()
        assertEquals("a tap over the header rotated the image", 0, markdownRef().rotDegrees)
    }

    @Test fun the_rotate_button_of_an_image_that_opens_the_note_shows_above_the_editor_and_takes_a_tap() {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    NoteEditorScreen(
                        state = NoteEditorState(content = "![](tessera-img://x)\n\nsome text", isLoading = false, isOwner = true),
                        imageSource = source,
                        onContentChange = {}, onAddTag = {}, onRemoveTag = {}, onTogglePin = {}, onBack = {}, onDelete = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.runOnUiThread { source.deliver(source.requests.first(), ImageResult.Loaded(FakeImageSource.drawable(300, 100))) }
        settle()
        rule.runOnUiThread {
            val e = editor()
            val at = e.text!!.indexOf('￼')
            e.requestFocus()
            e.setSelection(at, at + 1)
        }
        settle()

        val rotate = rule.onNodeWithContentDescription("Rotate image 90 degrees")
        rotate.assertIsDisplayed()
        rotate.performTouchInput { click() }
        rule.waitForIdle()
        val src = Regex("tessera-img://[^)]*").find(editor().markdown())!!.value
        assertEquals(90, parseImageRef(src)!!.rotDegrees)
    }
}
