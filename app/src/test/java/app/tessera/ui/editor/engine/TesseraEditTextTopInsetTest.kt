package app.tessera.ui.editor.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TesseraEditTextTopInsetTest {
    private val inset = 150
    private val padTop = 8
    private val padBottom = 16
    private val table = "| a | b |\n| --- | --- |\n| 1 | 2 |"
    private fun long() = (1..60).joinToString("\n") { "Line $it with some words" }

    private fun fixture(md: String = long(), withInset: Boolean = true): HostFixture {
        val h = HostFixture(md)
        h.view.setPadding(0, padTop, 0, padBottom)
        if (withInset) h.view.topInset = inset
        h.layout()
        return h
    }

    private fun lineTopOnScreen(h: HostFixture, line: Int) = h.view.layout.getLineTop(line) + h.view.totalPaddingTop - h.view.scrollY

    private fun lineStart(h: HostFixture, line: Int) = h.view.layout.getLineStart(line)

    private fun lineAtLayoutY(h: HostFixture, y: Int) = h.view.layout.getLineForVertical(y)

    private fun scrollTo(h: HostFixture, y: Int) {
        h.view.scrollTo(0, y)
        h.layout()
    }

    private fun render(h: HostFixture): Bitmap {
        val b = Bitmap.createBitmap(h.width, h.height, Bitmap.Config.ARGB_8888)
        Canvas(b).also {
            it.drawColor(Color.WHITE)
            it.translate(-h.view.scrollX.toFloat(), -h.view.scrollY.toFloat())
            h.view.draw(it)
        }
        return b
    }

    private fun ink(b: Bitmap, fromY: Int, toY: Int, match: (Int) -> Boolean = { it != Color.WHITE }): Int {
        var n = 0
        for (y in fromY until toY) for (x in 0 until b.width) if (match(b.getPixel(x, y))) n++
        return n
    }

    private fun firstInkRow(b: Bitmap): Int {
        for (y in 0 until b.height) for (x in 0 until b.width) if (b.getPixel(x, y) != Color.WHITE) return y
        return -1
    }

    private fun setCaretAndBring(h: HostFixture, offset: Int) {
        h.caret(offset)
        h.view.bringPointIntoView(h.view.selectionEnd)
    }

    @Test
    fun theFirstLineStandsBelowTheInsetAtTheTop() {
        val h = fixture()
        assertEquals(padTop + inset, h.view.totalPaddingTop)
        assertEquals(inset + padTop, lineTopOnScreen(h, 0))
        val b = render(h)
        assertEquals("nothing is drawn in the strip at scrollY = 0", 0, ink(b, 0, inset))
        assertTrue("the first line is under the strip", firstInkRow(b) >= inset + padTop)
    }

    @Test
    fun theInsetIsPartOfTheTotalPaddingButNotOfThePlainOne() {
        val h = fixture()
        assertEquals(padTop, h.view.paddingTop)
        assertEquals(padTop + inset, h.view.totalPaddingTop)
        h.view.topInset = 0
        assertEquals(padTop, h.view.totalPaddingTop)
    }

    @Test
    fun textIsDrawnInTheStripAfterScrolling() {
        val h = fixture()
        scrollTo(h, 400)
        assertTrue("text runs through the strip", ink(render(h), 0, inset) > 0)
    }

    @Test
    fun theSelectionHighlightIsDrawnInTheStrip() {
        val h = fixture()
        h.view.highlightColor = Color.RED
        h.view.requestFocus()
        scrollTo(h, 400)
        val line = lineAtLayoutY(h, 400 - h.view.totalPaddingTop + inset / 2)
        h.select(lineStart(h, line), h.view.layout.getLineEnd(line) - 1)
        val red = ink(render(h), 0, inset) { Color.red(it) > 200 && Color.green(it) < 80 && Color.blue(it) < 80 }
        assertTrue("selection highlight in the strip: $red px", red > 0)
    }

    @Test
    fun theHintOfAnEmptyNoteStandsBelowTheInset() {
        val h = fixture(md = "")
        h.view.hint = "Start typing"
        h.view.setHintTextColor(Color.BLACK)
        h.layout()
        val b = render(h)
        assertEquals(0, ink(b, 0, inset))
        assertTrue("hint at ${firstInkRow(b)}", firstInkRow(b) in (inset + padTop)..(inset + padTop + 60))
    }

    @Test
    fun aHeadingAnImageAndATableAsTheFirstBlockStandBelowTheInset() {
        for (md in listOf("# Title\nbody", "![](tessera-img://x)\nbody", "$table\nbody")) {
            val h = fixture(md = md)
            assertEquals(md, inset + padTop, lineTopOnScreen(h, 0))
            assertEquals(md, 0, ink(render(h), 0, inset))
        }
        for (md in listOf("# Title\nbody", "![](tessera-img://x)\nbody")) {
            assertTrue(md, ink(render(fixture(md = md)), inset + padTop, inset + padTop + 80) > 0)
        }
    }

    @Test
    fun anImageAsTheFirstBlockIsDrawnInTheStripAfterScrolling() {
        for (md in listOf("![](tessera-img://x)\n" + long())) {
            val h = fixture(md = md)
            scrollTo(h, 40)
            assertTrue(md, ink(render(h), 0, inset) > 0)
        }
    }

    @Test
    fun changingTheInsetKeepsTheLayoutOfTheNote() {
        val h = fixture(withInset = false)
        val before = h.view.layout
        h.view.topInset = inset
        h.layout()
        assertSame("a new inset must not rebuild the DynamicLayout of the whole note", before, h.view.layout)
        h.view.topInset = 0
        h.layout()
        assertSame(before, h.view.layout)
        assertEquals(padTop, h.view.totalPaddingTop)
    }

    @Test
    fun theScrollRangeIsLargerByTheInset() {
        val plain = fixture(withInset = false)
        val inset = fixture()
        setCaretAndBring(plain, plain.text.length)
        setCaretAndBring(inset, inset.text.length)
        assertEquals(plain.view.scrollY + this.inset, inset.view.scrollY)
    }

    @Test
    fun aCaretOnALineInTheStripDoesNotScrollWhenTheNoteIsScrolledPastTheInset() {
        val h = fixture()
        scrollTo(h, 400)
        val strip = (0 until h.view.layout.lineCount).filter { lineTopOnScreen(h, it) >= 0 && h.view.layout.getLineBottom(it) + h.view.totalPaddingTop - 400 <= inset }
        assertTrue("lines inside the strip: $strip", strip.size >= 2)
        for (line in strip) {
            setCaretAndBring(h, lineStart(h, line))
            assertEquals("caret on line $line, top ${lineTopOnScreen(h, line)}", 400, h.view.scrollY)
        }
    }

    @Test
    fun aCaretOnAVisibleLineOfTheStripDoesNotScrollWhenTheNoteIsScrolledHalfwayThroughTheInset() {
        val h = fixture()
        scrollTo(h, inset / 2)
        for (line in 0..2) {
            setCaretAndBring(h, lineStart(h, line))
            assertEquals("caret on line $line at ${lineTopOnScreen(h, line)}", inset / 2, h.view.scrollY)
        }
    }

    @Test
    fun aTouchInTheStripFindsTheLineUnderTheFinger() {
        for (start in listOf(400, inset / 2)) {
            val h = fixture()
            scrollTo(h, start)
            val strip = (0 until h.view.layout.lineCount).filter { lineTopOnScreen(h, it) >= 0 && h.view.layout.getLineBottom(it) + h.view.totalPaddingTop - start <= inset }
            assertTrue("lines inside the strip at scroll $start: $strip", strip.isNotEmpty())
            for (line in strip) {
                val y = (lineTopOnScreen(h, line) + h.view.layout.getLineBottom(line) + h.view.totalPaddingTop - start) / 2f
                assertEquals("touch at $y, scroll $start", line, h.view.layout.getLineForOffset(h.view.getOffsetForPosition(30f, y)))
            }
        }
    }

    @Test
    fun aTouchAboveTheViewDoesNotReachLinesAboveTheScreen() {
        val h = fixture()
        scrollTo(h, 800)
        val atTop = h.view.getOffsetForPosition(30f, 0f)
        assertEquals(atTop, h.view.getOffsetForPosition(30f, -300f))
        val line = h.view.layout.getLineForOffset(atTop)
        assertTrue("line $line is the first one under the top edge", lineTopOnScreen(h, line) <= 0 && lineTopOnScreen(h, line + 1) > 0)
    }

    @Test
    fun aTouchBelowTheViewStaysOnTheLastVisibleLine() {
        val h = fixture()
        scrollTo(h, 400)
        val atBottom = h.view.getOffsetForPosition(30f, h.height - padBottom - 1f)
        assertEquals(atBottom, h.view.getOffsetForPosition(30f, h.height + 500f))
    }

    @Test
    fun theLineAtACoordinateIsTheOneUnderTheFingerInTheStrip() {
        val h = fixture()
        scrollTo(h, 400)
        for (y in listOf(0f, 40f, 100f, 149f)) {
            val expected = h.view.layout.getLineForVertical((y - h.view.totalPaddingTop + 400).toInt())
            assertEquals("y $y", expected, h.view.getLineAtCoordinate(y))
        }
    }

    @Test
    fun theLineAtACoordinateWithoutAnInsetIsThePlatformsOne() {
        val h = fixture(withInset = false)
        scrollTo(h, 400)
        for (y in listOf(-50f, 0f, 5f, 100f, 700f, 900f)) {
            val clamped = minOf(maxOf(0f, y - h.view.totalPaddingTop), h.height - h.view.totalPaddingBottom - 1f)
            assertEquals("y $y", h.view.layout.getLineForVertical((clamped + 400).toInt()), h.view.getLineAtCoordinate(y))
        }
    }

    private class Recorder(context: android.content.Context) : FrameLayout(context) {
        val rects = ArrayList<Rect>()

        override fun requestChildRectangleOnScreen(child: View, rectangle: Rect, immediate: Boolean): Boolean {
            rects += Rect(rectangle)
            return false
        }
    }

    @Test
    fun aFocusedEditorAsksItsParentToShowTheCaretLikeThePlatformDoes() {
        val h = fixture()
        val parent = Recorder(h.view.context)
        parent.addView(h.view, FrameLayout.LayoutParams(h.width, h.height))
        h.view.requestFocus()
        scrollTo(h, 400)
        val line = lineAtLayoutY(h, 400 - h.view.totalPaddingTop + inset / 2)
        parent.rects.clear()
        setCaretAndBring(h, lineStart(h, line))
        val l = h.view.layout
        val rect = parent.rects.lastOrNull()
        assertTrue("the parent was asked", rect != null)
        assertEquals(l.getLineTop(line) + h.view.extendedPaddingTop, rect!!.top)
        assertEquals(l.getLineTop(line + 1) + h.view.extendedPaddingTop, rect.bottom)
        assertEquals(h.view.compoundPaddingLeft + l.getPrimaryHorizontal(lineStart(h, line)).toInt(), (rect.left + rect.right) / 2)
    }

    @Test
    fun anUnfocusedEditorAsksNothing() {
        val h = fixture()
        val parent = Recorder(h.view.context)
        parent.addView(h.view, FrameLayout.LayoutParams(h.width, h.height))
        h.view.clearFocus()
        scrollTo(h, 400)
        parent.rects.clear()
        setCaretAndBring(h, lineStart(h, 20))
        assertTrue(parent.rects.isEmpty())
    }

    @Test
    fun arrowsInsideTheStripDoNotScroll() {
        for (start in listOf(400, inset / 2)) {
            val h = fixture()
            scrollTo(h, start)
            val line = if (start == 400) lineAtLayoutY(h, 400 - h.view.totalPaddingTop + inset / 2) else 2
            setCaretAndBring(h, lineStart(h, line))
            h.key(KeyEvent.KEYCODE_DPAD_DOWN)
            h.view.bringPointIntoView(h.view.selectionEnd)
            assertEquals("down from line $line at scrollY $start", start, h.view.scrollY)
            h.key(KeyEvent.KEYCODE_DPAD_UP)
            h.key(KeyEvent.KEYCODE_DPAD_UP)
            h.view.bringPointIntoView(h.view.selectionEnd)
            assertEquals("up from line $line at scrollY $start", start, h.view.scrollY)
        }
    }

    @Test
    fun aCaretOnALineAboveTheScreenScrollsItToTheTopEdgeNotUnderTheInset() {
        val h = fixture()
        scrollTo(h, 600)
        val line = 3
        assertTrue("line is above the screen", h.view.layout.getLineBottom(line) + h.view.totalPaddingTop - 600 < 0)
        setCaretAndBring(h, lineStart(h, line))
        assertEquals(0, lineTopOnScreen(h, line))
    }

    @Test
    fun aCaretBelowTheInsetEdgeIsNeverUnderTheCoverLine() {
        val h = fixture()
        for (scroll in listOf(0, 40, inset - 1)) {
            scrollTo(h, scroll)
            setCaretAndBring(h, lineStart(h, 0))
            assertEquals("scroll $scroll: the caret on the first line did not scroll", scroll, h.view.scrollY)
            assertTrue("scroll $scroll: first line at ${lineTopOnScreen(h, 0)}", lineTopOnScreen(h, 0) >= inset - h.view.scrollY)
        }
    }

    @Test
    fun aCaretBelowTheViewScrollsItAboveThePaddingAtTheBottom() {
        val h = fixture()
        val line = 40
        setCaretAndBring(h, lineStart(h, line))
        val bottom = h.view.layout.getLineBottom(line) + h.view.totalPaddingTop - h.view.scrollY
        assertTrue("bottom of the caret line $bottom, view ${h.height}", bottom <= h.height - padBottom)
    }
}
