package app.tessera.ui.editor.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TesseraEditTextImageCornerTest {
    private val red = 0xFFFF0000.toInt()

    private fun redPicture() = BitmapDrawable(
        null,
        Bitmap.createBitmap(300, 100, Bitmap.Config.ARGB_8888).apply { density = Bitmap.DENSITY_NONE; eraseColor(red) },
    )

    private fun drawn(cornerPx: Float): Triple<Bitmap, Int, Int> {
        val source = FakeImageSource()
        val h = HostFixture("a\n![](tessera-img://x)\nb", style = EngineTestStyle.create().copy(imageCornerPx = cornerPx))
        h.view.imageSource = source
        h.layout()
        source.deliver(source.requests.single(), ImageResult.Loaded(redPicture()))
        h.layout()
        val rect = h.view.objectRect(h.at("￼"))!!
        val bitmap = Bitmap.createBitmap(h.width, h.height, Bitmap.Config.ARGB_8888)
        h.view.draw(Canvas(bitmap))
        return Triple(bitmap, rect.left, rect.top)
    }

    @Test fun a_picture_in_the_text_has_rounded_corners() {
        val (bitmap, left, top) = drawn(cornerPx = 40f)
        val outside = bitmap.getPixel(bitmap.width - 2, bitmap.height - 2)
        assertEquals("the very corner of the box is not the picture", outside, bitmap.getPixel(left + 2, top + 2))
        assertEquals("the middle of the picture is", red, bitmap.getPixel(left + 150, top + 50))
        assertEquals("the middle of the top edge is", red, bitmap.getPixel(left + 150, top + 2))
    }

    @Test fun a_picture_without_a_corner_radius_covers_the_corner() {
        val (bitmap, left, top) = drawn(cornerPx = 0f)
        assertNotEquals(bitmap.getPixel(bitmap.width - 2, bitmap.height - 2), bitmap.getPixel(left + 2, top + 2))
        assertEquals(red, bitmap.getPixel(left + 2, top + 2))
    }
}
