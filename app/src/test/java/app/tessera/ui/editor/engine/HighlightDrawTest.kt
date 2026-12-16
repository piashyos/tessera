package app.tessera.ui.editor.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.text.Layout
import android.text.TextPaint
import android.text.style.CharacterStyle
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.ui.editor.engine.spans.HighlightMarkSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class HighlightDrawTest {
    private val style = EngineTestStyle.create()
    private val pinkColor = style.highlightColors[HighlightColor.Pink.ordinal]
    private fun p(a: String) = "<mark class=\"pink\">$a</mark>"

    private fun render(h: HostFixture): Bitmap {
        val bitmap = Bitmap.createBitmap(h.width, h.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        h.view.draw(canvas)
        return bitmap
    }

    private class Band(val x1: Int, val x2: Int, val top: Int, val bottom: Int)

    private fun band(h: HostFixture, from: Int, to: Int, line: Int = 0): Band {
        val l = h.view.layout
        val fm = h.view.paint.fontMetrics
        val baseline = l.getLineBaseline(line) + h.view.totalPaddingTop
        return Band(
            l.getPrimaryHorizontal(from).toInt() + h.view.compoundPaddingLeft,
            l.getPrimaryHorizontal(to).toInt() + h.view.compoundPaddingLeft,
            (baseline + fm.ascent).toInt(),
            (baseline + fm.descent).toInt(),
        )
    }

    private fun chain(h: HostFixture, at: Int, base: Int = EngineTestStyle.TEXT): TextPaint {
        val tp = TextPaint().apply { color = base }
        h.text.getSpans(at, at + 1, CharacterStyle::class.java).forEach { it.updateDrawState(tp) }
        return tp
    }

    @Test
    fun theBandIsTheTextLineWithSquareCornersAndNotTheGapsOfTheParagraph() {
        val h = HostFixture("## head\nbody ${p("marked words")} tail\nlast")
        val bmp = render(h)
        val from = h.at("marked")
        val to = from + "marked words".length
        val b = band(h, from, to, h.view.layout.getLineForOffset(from))
        for ((x, y) in listOf(b.x1 + 1 to b.top + 1, b.x2 - 2 to b.top + 1, b.x1 + 1 to b.bottom - 2, b.x2 - 2 to b.bottom - 2)) {
            assertEquals("corner $x,$y", pinkColor, bmp.getPixel(x, y))
        }
        assertNotEquals(pinkColor, bmp.getPixel(b.x1 + 1, b.top - 3))
        assertNotEquals(pinkColor, bmp.getPixel(b.x1 + 1, b.bottom + 3))
        assertNotEquals(pinkColor, bmp.getPixel(b.x1 - 3, (b.top + b.bottom) / 2))
        assertNotEquals(pinkColor, bmp.getPixel(b.x2 + 3, (b.top + b.bottom) / 2))
    }

    @Test
    fun aHeadingMarkerDoesNotFillTheSpaceAboveTheHeading() {
        val h = HostFixture("body\n## ${p("head")}")
        val bmp = render(h)
        val line = h.view.layout.getLineForOffset(h.at("head"))
        val lineTop = h.view.layout.getLineTop(line) + h.view.totalPaddingTop
        val x = h.view.compoundPaddingLeft + 2
        assertNotEquals(pinkColor, bmp.getPixel(x, lineTop + 1))
        val baseline = h.view.layout.getLineBaseline(line) + h.view.totalPaddingTop
        assertEquals(pinkColor, bmp.getPixel(x, baseline + 2))
    }

    @Test
    fun aMarkerPaintsOverTheQuoteFillWhateverTheOrderOfTheSpans() {
        val h = HostFixture("> one ${p("two")} three")
        val bmp = render(h)
        val from = h.at("two")
        val b = band(h, from, from + 3)
        assertEquals(pinkColor, bmp.getPixel(b.x1 + 1, b.top + 1))
        assertEquals(EngineTestStyle.QUOTE_FILL, bmp.getPixel(h.width - 20, (b.top + b.bottom) / 2))
        h.select(h.at("three"), h.at("three") + 5)
        h.view.applyHighlight(HighlightColor.Pink)
        val bmp2 = render(h)
        val b2 = band(h, h.at("three"), h.at("three") + 5)
        assertEquals(pinkColor, bmp2.getPixel(b2.x1 + 1, b2.top + 1))
        assertEquals(EngineTestStyle.QUOTE_FILL, bmp2.getPixel(h.width - 20, (b2.top + b2.bottom) / 2))
    }

    @Test
    fun theTextColorUnderAMarkerIsUnchanged() {
        val h = HostFixture(p("plain") + " **bold**")
        assertEquals(EngineTestStyle.TEXT, chain(h, 1).color)
        val checked = HostFixture("- [x] ${p("done")}")
        val plainChecked = HostFixture("- [x] done")
        val at = checked.at("done")
        assertEquals(chain(plainChecked, plainChecked.at("done")).color, chain(checked, at).color)
        assertEquals(chain(plainChecked, plainChecked.at("done")).isStrikeThruText, chain(checked, at).isStrikeThruText)
    }

    @Test
    fun aLinkUnderAMarkerIsTheTextColorWithAnUnderlineAndOutsideItKeepsItsColor() {
        val h = HostFixture("${p("[inside](https://a.io)")} [outside](https://b.io)")
        val inside = chain(h, h.at("inside"))
        assertEquals(EngineTestStyle.TEXT, inside.color)
        assertTrue(inside.isUnderlineText)
        val outside = chain(h, h.at("outside"))
        assertEquals(style.linkColor, outside.color)
        assertTrue(outside.isUnderlineText)
    }

    @Test
    fun aPartlyMarkedLinkChangesColorAtTheBorderOnly() {
        val h = HostFixture("[abcd](https://a.io)")
        h.select(1, 3)
        h.view.applyHighlight(HighlightColor.Pink)
        assertEquals(style.linkColor, chain(h, 0).color)
        assertEquals(EngineTestStyle.TEXT, chain(h, 1).color)
        assertTrue(chain(h, 1).isUnderlineText)
        assertEquals(style.linkColor, chain(h, 3).color)
    }

    @Test
    fun aBareUrlUnderAMarkerIsTheTextColorWithAnUnderline() {
        val h = HostFixture(p("see https://example.com now"))
        val url = chain(h, h.at("example"))
        assertEquals(EngineTestStyle.TEXT, url.color)
        assertTrue(url.isUnderlineText)
        val plain = HostFixture("see https://example.com now")
        val plainUrl = chain(plain, plain.at("example"))
        assertEquals(style.linkColor, plainUrl.color)
        assertTrue(plainUrl.isUnderlineText)
    }

    @Test
    fun codeUnderAMarkerHasNoBackgroundOfItsOwnAndPlainCodeHasOne() {
        val h = HostFixture(p("`code`") + " x")
        assertEquals(0, chain(h, 1).bgColor)
        val bmp = render(h)
        val b = band(h, 0, 4)
        assertEquals(pinkColor, bmp.getPixel(b.x1 + 1, b.top + 1))
        val plain = HostFixture("`code` x")
        assertEquals(style.codeBackgroundColor, chain(plain, 1).bgColor)
        val outside = HostFixture(p("a") + " `code`")
        assertEquals(style.codeBackgroundColor, chain(outside, outside.at("code")).bgColor)
    }

    @Test
    fun aReadOnlyNoteDrawsTheMarkerToo() {
        val h = HostFixture(p("fixed"))
        h.view.editable = false
        val bmp = render(h)
        val b = band(h, 0, 5)
        assertEquals(pinkColor, bmp.getPixel(b.x1 + 1, b.top + 1))
        assertFalse(h.text.getSpans(0, 5, HighlightMarkSpan::class.java).isEmpty())
    }

    @Test
    fun aNewThemeRepaintsTheMarkerInTheNewColor() {
        val h = HostFixture(p("fixed"))
        val canUndo = h.view.formatState().canUndo
        val other = 0xFF123456.toInt()
        h.view.editorStyle = h.view.editorStyle.copy(highlightColors = List(5) { other })
        val bmp = render(h)
        val b = band(h, 0, 5)
        assertEquals(other, bmp.getPixel(b.x1 + 1, b.top + 1))
        assertEquals(p("fixed"), h.md())
        assertEquals(canUndo, h.view.formatState().canUndo)
    }

    private fun px(bmp: Bitmap, h: HostFixture, x: Float, line: Int, dy: Int = h.view.paint.fontMetricsInt.ascent + 1): Int {
        val baseline = h.view.layout.getLineBaseline(line) + h.view.totalPaddingTop
        return bmp.getPixel(x.toInt() + h.view.compoundPaddingLeft, baseline + dy)
    }

    @Test
    fun aMarkerOfAnRtlParagraphThatWrapsLiesUnderItsOwnCharacters() {
        val word = "\u05E9\u05DC\u05D5\u05DD"
        val before = "$word $word $word "
        val marked = List(14) { word }.joinToString(" ")
        val h = HostFixture(before + p(marked))
        val layout = h.view.layout
        val from = h.at(word + " " + word + " " + word + " ") + before.length
        val to = from + marked.length
        assertEquals(Layout.DIR_RIGHT_TO_LEFT, layout.getParagraphDirection(0))
        val firstLine = layout.getLineForOffset(from)
        val lastLine = layout.getLineForOffset(to - 1)
        assertTrue("the marker wraps over at least three lines", lastLine - firstLine >= 2)
        val bmp = render(h)
        val start = layout.getPrimaryHorizontal(from)
        assertEquals("inside the marker on its first line", pinkColor, px(bmp, h, start - 6f, firstLine))
        assertNotEquals("before the marker on its first line", pinkColor, px(bmp, h, start + 6f, firstLine))
        val middle = firstLine + 1
        val mid = (layout.getLineLeft(middle) + layout.getLineRight(middle)) / 2
        assertEquals("in the middle of a line the marker goes through", pinkColor, px(bmp, h, mid, middle))
        assertEquals("at the far right of that line", pinkColor, px(bmp, h, layout.getLineRight(middle) - 3f, middle))
        assertEquals("at the far left of that line", pinkColor, px(bmp, h, layout.getLineLeft(middle) + 3f, middle))
        val end = layout.getPrimaryHorizontal(to)
        assertEquals("inside the marker on its last line", pinkColor, px(bmp, h, end + 6f, lastLine))
        assertNotEquals("after the marker on its last line", pinkColor, px(bmp, h, end - 6f, lastLine))
    }

    @Test
    fun aMarkerOnAHebrewWordInsideAnLtrLineCoversThatWordOnly() {
        val word = "\u05E9\u05DC\u05D5\u05DD"
        val h = HostFixture("abc ${p(word)} def")
        val layout = h.view.layout
        assertEquals(Layout.DIR_LEFT_TO_RIGHT, layout.getParagraphDirection(0))
        val from = h.at(word)
        val a = layout.getPrimaryHorizontal(from)
        val b = layout.getPrimaryHorizontal(from + word.length)
        val bmp = render(h)
        assertEquals(pinkColor, px(bmp, h, (a + b) / 2, 0))
        assertNotEquals(pinkColor, px(bmp, h, minOf(a, b) - 6f, 0))
        assertNotEquals(pinkColor, px(bmp, h, maxOf(a, b) + 6f, 0))
    }

    private class BigGlyph : android.text.style.MetricAffectingSpan() {
        override fun updateMeasureState(paint: TextPaint) {
            paint.textSize = paint.textSize * 2
        }

        override fun updateDrawState(tp: TextPaint) {
            tp.textSize = tp.textSize * 2
        }
    }

    @Test
    fun theBandOfAMarkerAfterABigGlyphAtTheStartOfTheLineHasTheMetricsOfTheMarkedText() {
        val h = HostFixture("X ${p("words")}")
        h.text.setSpan(BigGlyph(), 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        h.layout()
        val plain = h.view.paint.fontMetricsInt
        val bmp = render(h)
        val from = h.at("words")
        val baseline = h.view.layout.getLineBaseline(0) + h.view.totalPaddingTop
        val col = h.view.layout.getPrimaryHorizontal(from).toInt() + h.view.compoundPaddingLeft + 3
        assertEquals(pinkColor, bmp.getPixel(col, baseline + plain.ascent + 1))
        assertEquals(pinkColor, bmp.getPixel(col, baseline + plain.descent - 1))
        assertNotEquals(pinkColor, bmp.getPixel(col, baseline + plain.ascent - 3))
    }

    private fun assertNoColorInTheRaggedTail(bmp: Bitmap, h: HostFixture, line: Int, from: Float, to: Float, what: String) {
        var x = from
        while (x <= to) {
            assertNotEquals("$what at x=$x", pinkColor, px(bmp, h, x, line))
            x += 4f
        }
    }

    @Test
    fun aPhraseOverTwoLtrLinesEndsUnderItsLastCharacterOfTheFirstLine() {
        val words = List(12) { "lorem" }.joinToString(" ")
        val h = HostFixture(p(words))
        val layout = h.view.layout
        assertTrue("the phrase takes two lines", layout.lineCount >= 2)
        val right = layout.getLineRight(0)
        val textWidth = (layout.width - 1).toFloat()
        assertTrue("the first line has a free tail", right + 8f < textWidth)
        val bmp = render(h)
        assertEquals(pinkColor, px(bmp, h, layout.getPrimaryHorizontal(0) + 6f, 0))
        assertEquals(pinkColor, px(bmp, h, right - 3f, 0))
        assertNoColorInTheRaggedTail(bmp, h, 0, right + 3f, textWidth, "the tail of the first line")
    }

    @Test
    fun aPhraseOverTwoRtlLinesEndsUnderItsLastCharacterOfTheFirstLine() {
        val word = "\u05E9\u05DC\u05D5\u05DD"
        val h = HostFixture(p(List(14) { word }.joinToString(" ")))
        val layout = h.view.layout
        assertEquals(Layout.DIR_RIGHT_TO_LEFT, layout.getParagraphDirection(0))
        assertTrue("the phrase takes two lines", layout.lineCount >= 2)
        val left = layout.getLineLeft(0)
        assertTrue("the first line has a free tail on the left", left > 8f)
        val bmp = render(h)
        assertEquals(pinkColor, px(bmp, h, layout.getPrimaryHorizontal(0) - 6f, 0))
        assertEquals(pinkColor, px(bmp, h, left + 3f, 0))
        assertNoColorInTheRaggedTail(bmp, h, 0, 1f, left - 3f, "the left tail of the first line")
    }

    @Test
    fun aPhraseThatEndsWithABlankExactlyAtTheWrapHasNoColorBehindTheEndOfTheLine() {
        val plain = HostFixture(List(12) { "lorem" }.joinToString(" "))
        val cut = plain.view.layout.getLineEnd(0)
        val text = plain.text.toString()
        assertEquals(' ', text[cut - 1])
        val h = HostFixture(p(text.substring(0, cut)) + text.substring(cut))
        val layout = h.view.layout
        assertEquals(cut, layout.getLineEnd(0))
        val right = layout.getLineRight(0)
        val textWidth = (layout.width - 1).toFloat()
        val bmp = render(h)
        assertEquals(pinkColor, px(bmp, h, right - 3f, 0))
        assertNoColorInTheRaggedTail(bmp, h, 0, right + 3f, textWidth, "behind the end of the line")
        assertNotEquals(pinkColor, px(bmp, h, layout.getPrimaryHorizontal(cut) + 6f, 1))
    }
}
