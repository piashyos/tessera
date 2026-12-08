package app.tessera.ui.editor.components

import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.activity.ComponentActivity
import androidx.core.view.drawToBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import androidx.compose.ui.viewinterop.AndroidView
import app.tessera.R
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.parseImageRef
import app.tessera.ui.editor.engine.EngineTestStyle
import app.tessera.ui.editor.engine.FakeImageSource
import app.tessera.ui.editor.engine.ImageResult
import app.tessera.ui.editor.engine.ImageSelection
import app.tessera.ui.editor.engine.TesseraEditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The handles of a selected image (`ImageHandles` over `ImageSelectionOverlay`) with a real editor under them, driven by real touches: a
 * gesture block outlives recompositions, so it has to use the image, the src and the size of the moment (a rotation twice is 180°, a resize
 * keeps the rotation and a rotation keeps the width).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ImageHandlesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val source = FakeImageSource()
    private lateinit var editor: TesseraEditText
    private val selection = mutableStateOf<ImageSelection?>(null)
    private var primary = 0

    /** A frame: the editor tells the handles where the image is after a draw, and Compose does not draw a View of a Robolectric host by itself. */
    private fun settle() {
        repeat(2) {
            rule.runOnUiThread { editor.measure(android.view.View.MeasureSpec.makeMeasureSpec(editor.width, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(editor.height, android.view.View.MeasureSpec.EXACTLY)); editor.layout(0, 0, editor.width, editor.height); editor.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(maxOf(editor.width, 1), maxOf(editor.height, 1), android.graphics.Bitmap.Config.ARGB_8888))) }
            rule.waitForIdle()
        }
    }

    private fun open(
        md: String = "a\n![](tessera-img://x)\nb",
        radius: androidx.compose.ui.unit.Dp? = null,
        padding: androidx.compose.ui.unit.Dp = 0.dp,
        image: Pair<Int, Int> = 300 to 100,
        flush: Boolean = false,
    ) {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                MaterialTheme(shapes = if (radius == null) MaterialTheme.shapes else MaterialTheme.shapes.copy(medium = RoundedCornerShape(radius))) {
                    primary = MaterialTheme.colorScheme.primary.toArgb()
                    Box(Modifier.fillMaxSize().padding(horizontal = padding)) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                TesseraEditText(ContextThemeWrapper(ctx, R.style.Theme_Tessera), EngineTestStyle.create()).also { e ->
                                    editor = e
                                    if (flush) e.setPadding(0, e.paddingTop, 0, e.paddingBottom)
                                    e.imageSource = source
                                    e.onImageSelectionChanged = { selection.value = it }
                                    e.setMarkdown(md)
                                }
                            },
                        )
                        selection.value?.let { ImageHandles(it, editor) }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.runOnUiThread { source.deliver(source.requests.single(), ImageResult.Loaded(FakeImageSource.drawable(image.first, image.second))) }
        settle()
        rule.runOnUiThread {
            val ps = editor.text!!.indexOf('￼')
            editor.requestFocus()
            editor.setSelection(ps, ps + 1)
        }
        settle()
        assertNotNull("the handles are up (focus ${editor.isFocused}, size ${editor.width}x${editor.height}, selection ${editor.selectionStart}..${editor.selectionEnd})", selection.value)
    }

    private fun rotate() {
        rule.onNodeWithContentDescription("Rotate image 90 degrees").performTouchInput { click() }
        rule.waitForIdle()
        settle()
    }

    private fun resizeTo(deltaPx: Float) {
        rule.onAllNodesWithContentDescription("Resize image")[3].performTouchInput { swipe(center, center + Offset(deltaPx, 0f), 200) }
        rule.waitForIdle()
        settle()
    }

    private fun src() = Regex("tessera-img://[^)]*").find(editor.markdown())!!.value
    private fun ref() = parseImageRef(src())!!

    private fun isPrimary(pixel: Int): Boolean =
        ((pixel ushr 24) and 0xFF) > 200 &&
            kotlin.math.abs(((pixel shr 16) and 0xFF) - ((primary shr 16) and 0xFF)) < 24 &&
            kotlin.math.abs(((pixel shr 8) and 0xFF) - ((primary shr 8) and 0xFF)) < 24 &&
            kotlin.math.abs((pixel and 0xFF) - (primary and 0xFF)) < 24

    @Test
    fun theCornerHandlesAreTwelveDpDotsOnA22DpHitArea() {
        open()
        val density = rule.density.density
        val handle = rule.onAllNodesWithContentDescription("Resize image")[1].fetchSemanticsNode().boundsInRoot
        assertTrue("the hit area is not smaller than before: ${handle.width / density}dp", handle.width >= 22f * density - 1f)
        val bitmap = rule.activity.window.decorView.drawToBitmap()
        val cx = handle.center.x.toInt()
        val cy = handle.center.y.toInt()
        var steps = 0
        while (isPrimary(bitmap.getPixel(cx + steps + 1, cy - steps - 1))) steps++
        val radiusDp = steps * 1.414f / density
        assertTrue("the dot is 12dp across (radius 6dp), its radius is $radiusDp dp", radiusDp in 4.5f..7.5f)
    }

    private fun handleInsetPx(radiusDp: Float): Float {
        val density = rule.density.density
        val radius = radiusDp * density
        val stroke = 2f * density
        return radius - (radius - stroke / 2f) / kotlin.math.sqrt(2f)
    }

    private fun handleCentersInOverlay(paddingDp: Float): List<Offset> {
        val pad = paddingDp * rule.density.density
        return rule.onAllNodesWithContentDescription("Resize image").fetchSemanticsNodes()
            .map { it.positionInWindow + Offset(it.size.width / 2f - pad, it.size.height / 2f) }
    }

    private fun assertHandlesStandInsideTheCorners(radiusDp: Float) {
        open(radius = radiusDp.dp, padding = 24.dp)
        val rect = selection.value!!.rect
        val inset = handleInsetPx(radiusDp)
        val expected = listOf(
            Offset(rect.left + inset, rect.top + inset),
            Offset(rect.right - inset, rect.top + inset),
            Offset(rect.left + inset, rect.bottom - inset),
            Offset(rect.right - inset, rect.bottom - inset),
        )
        val actual = handleCentersInOverlay(24f)
        expected.zip(actual).forEachIndexed { i, (want, got) ->
            assertEquals("corner $i x for radius ${radiusDp}dp", want.x, got.x, 1f)
            assertEquals("corner $i y for radius ${radiusDp}dp", want.y, got.y, 1f)
        }
    }

    @Test
    fun theHandleCentersStandOnTheMiddleOfTheCornerArcForTheShapeRadius() = assertHandlesStandInsideTheCorners(20f)

    @Test
    fun theHandleCentersFollowASmallRadiusToo() = assertHandlesStandInsideTheCorners(5f)

    @Test
    fun theDotsOfAFullWidthImageAreNotCutAtTheEdgesOfTheColumn() {
        open(md = "![](tessera-img://x)", padding = 24.dp, image = 3000 to 400, flush = true)
        val rect = selection.value!!.rect
        val density = rule.density.density
        val pad = 24f * density
        assertTrue("the picture takes the whole column: ${rect.left}..${rect.right} of ${editor.width}", rect.left <= 1 && rect.right >= editor.width - 1)
        val inset = handleInsetPx(12f)
        val bitmap = rule.activity.window.decorView.drawToBitmap()
        val y = (rect.top + inset).toInt()
        val outsideLeft = bitmap.getPixel((pad + rect.left - 2f).toInt(), y)
        val outsideRight = bitmap.getPixel((pad + rect.right + 2f).toInt(), y)
        assertTrue("the left dot goes past the column edge: ${Integer.toHexString(outsideLeft)}", isPrimary(outsideLeft))
        assertTrue("the right dot goes past the column edge: ${Integer.toHexString(outsideRight)}", isPrimary(outsideRight))
    }

    @Test
    fun theOutlineOfASelectedImageFollowsTheRoundingOfThePicture() {
        open(radius = 30.dp)
        val rect = selection.value!!.rect
        val bitmap = rule.activity.window.decorView.drawToBitmap()
        val x = (rect.left + 20).toInt()
        val y = (rect.top + 1).toInt()
        assertTrue("the outline leaves the straight edge on the corner: ${Integer.toHexString(bitmap.getPixel(x, y))}", !isPrimary(bitmap.getPixel(x, y)))
        val middle = ((rect.left + rect.right) / 2f).toInt()
        assertTrue("and runs along the top edge", isPrimary(bitmap.getPixel(middle, (rect.top + 1).toInt())))
    }

    @Test
    fun theRotateButtonStaysWhereItWas() {
        open()
        val density = rule.density.density
        val button = rule.onNodeWithContentDescription("Rotate image 90 degrees").fetchSemanticsNode().boundsInRoot
        val top = selection.value!!.rect.top
        assertEquals("the bottom of the button is 11dp above the picture", top - 11f * density, button.bottom, 1.5f)
    }

    @Test
    fun rotatingTwiceTurnsTheImageByHalfACircle() {
        open()
        rotate()
        assertEquals(90, ref().rotDegrees)
        rotate()
        assertEquals("the second turn is made from the first, not from the image as it was selected", 180, ref().rotDegrees)
        rotate()
        assertEquals(270, ref().rotDegrees)
    }

    @Test
    fun aRotationAfterAResizeKeepsTheWidth() {
        open()
        resizeTo(-120f)
        val w = ref().wPercent
        assertTrue("the image got narrower: $w", w < 100)
        rotate()
        assertEquals(90, ref().rotDegrees)
        assertEquals("the width is kept", w, ref().wPercent)
    }

    @Test
    fun aResizeAfterARotationKeepsTheRotationAndCountsFromTheCurrentWidth() {
        open()
        rotate()
        resizeTo(-120f)
        val first = ref()
        assertEquals(90, first.rotDegrees)
        assertTrue(first.wPercent < 100)
        resizeTo(-60f)
        val second = ref()
        assertEquals(90, second.rotDegrees)
        assertTrue("the second drag starts from the first one's width: ${first.wPercent} -> ${second.wPercent}", second.wPercent < first.wPercent)
    }

    @Test
    fun theHandlesFollowAnImageThatArrivedAfterTheSelection() {
        // the tile is as wide as the text; the drag is counted from the width of the picture the handles are over, not of the tile they were drawn on
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Box(Modifier.fillMaxSize()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            TesseraEditText(ContextThemeWrapper(ctx, R.style.Theme_Tessera), EngineTestStyle.create()).also { e ->
                                editor = e
                                e.imageSource = source
                                e.onImageSelectionChanged = { selection.value = it }
                                e.setMarkdown("![](tessera-img://x)")
                            }
                        },
                    )
                    selection.value?.let { ImageHandles(it, editor) }
                }
            }
        }
        rule.waitForIdle()
        rule.runOnUiThread { editor.requestFocus(); editor.setSelection(0, 1) }
        settle()
        val tile = selection.value!!.rect.width()
        rule.runOnUiThread { source.deliver(source.requests.single(), ImageResult.Loaded(FakeImageSource.drawable(200, 100))) }
        settle()
        assertEquals("the picture is narrower than the tile was", 200, selection.value!!.rect.width())
        assertTrue(tile > 200)
        resizeTo(-100f)
        // the drag loses the touch slop at its start, so about -50px of the 100 arrive: from 200px that is ~74%, from the tile's 392px it would be ~87%
        val w = ref().wPercent
        assertTrue("counted from the picture's 200px, not from the tile: $w%", w in 60..80)
    }
}
