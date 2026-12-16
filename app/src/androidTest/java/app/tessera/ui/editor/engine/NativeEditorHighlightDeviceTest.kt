package app.tessera.ui.editor.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.PixelCopy
import android.view.ViewGroup
import android.widget.FrameLayout
import app.tessera.core.text.notedoc.HighlightColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class NativeEditorHighlightDeviceTest {

    private val marker = listOf(0xFFD9B3FF, 0xFFFF99C8, 0xFFFFCC80, 0xFF99E6D2, 0xFF99BBFF).map { it.toInt() }
    private val pink get() = marker[HighlightColor.Pink.ordinal]
    private val blue get() = marker[HighlightColor.Blue.ordinal]

    private fun log(msg: String) = Log.i(TAG, msg)

    private fun appLike(v: TesseraEditText) {
        val d = v.resources.displayMetrics.density
        v.setPadding(0, (8 * d).toInt(), 0, (24 * d).toInt())
        v.includeFontPadding = false
        v.setLineSpacing(4 * d, 1f)
    }

    private fun DeviceEditor.replaceEditor(md: String?, params: FrameLayout.LayoutParams, focus: Boolean = false): TesseraEditText {
        style = style.copy(highlightColors = marker)
        container.removeView(view)
        view.dispose()
        view = newEditor(md).also { appLike(it) }
        container.addView(view, params)
        if (focus) view.requestFocus()
        return view
    }

    private fun full() = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

    private fun near(p: Int, argb: Int, tol: Int) =
        abs(Color.red(p) - Color.red(argb)) <= tol && abs(Color.green(p) - Color.green(argb)) <= tol && abs(Color.blue(p) - Color.blue(argb)) <= tol

    private fun modeOf(b: Bitmap, r: Rect): Int {
        val counts = HashMap<Int, Int>()
        for (y in r.top.coerceAtLeast(0) until r.bottom.coerceAtMost(b.height)) {
            for (x in r.left.coerceAtLeast(0) until r.right.coerceAtMost(b.width)) counts.merge(b.getPixel(x, y), 1, Int::plus)
        }
        return counts.maxByOrNull { it.value }?.key ?: error("empty region $r")
    }

    private fun hex(p: Int) = "#%06X".format(p and 0xFFFFFF)

    private fun baseline(v: TesseraEditText, line: Int) = v.totalPaddingTop + v.layout.getLineBaseline(line) - v.scrollY

    private fun xOf(v: TesseraEditText, offset: Int) = (v.totalPaddingLeft + v.layout.getPrimaryHorizontal(offset) - v.scrollX).toInt()

    private fun bandOf(v: TesseraEditText, from: Int, to: Int): Rect {
        val line = v.layout.getLineForOffset(from)
        val fm = v.paint.fontMetricsInt
        val base = baseline(v, line)
        val a = xOf(v, from)
        val b = xOf(v, to)
        return Rect(min(a, b), base + fm.ascent, max(a, b), base + fm.descent)
    }

    private fun Rect.inset(px: Int) = Rect(left + px, top + px, right - px, bottom - px)

    @Test
    fun aNoteWithAMarkerShowsItOnItsVeryFirstFrame() {
        val md = "Plain words then <mark class=\"pink\">colored</mark> and more plain words\nA second line"
        DeviceEditor("").use { e ->
            val done = CountDownLatch(1)
            val shot = arrayOfNulls<Bitmap>(1)
            val band = Rect()
            val thread = HandlerThread("first-frame").apply { start() }
            try {
                e.ui {
                    val v = e.replaceEditor(null, full())
                    e.container.removeView(v)
                    v.setMarkdown(md)
                    e.container.addView(v, full())
                    v.viewTreeObserver.registerFrameCommitCallback {
                        val i = v.text.toString().indexOf("colored")
                        band.set(bandOf(v, i, i + "colored".length))
                        val loc = IntArray(2).also(v::getLocationInWindow)
                        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
                        PixelCopy.request(e.activity.window, Rect(loc[0], loc[1], loc[0] + v.width, loc[1] + v.height), bmp, { r ->
                            if (r == PixelCopy.SUCCESS) shot[0] = bmp
                            done.countDown()
                        }, Handler(thread.looper))
                    }
                }
                check(done.await(10, TimeUnit.SECONDS)) { "no first frame" }
            } finally {
                thread.quitSafely()
            }
            val first = shot[0] ?: error("PixelCopy of the first frame failed")
            val settled = e.capture(e.view)
            val r = band.inset(3)
            val firstMode = modeOf(first, r)
            val settledMode = modeOf(settled, r)
            log("first frame: band $band, mode ${hex(firstMode)}, settled ${hex(settledMode)}, marker ${hex(pink)}")
            if (!near(firstMode, pink, 8)) savePng(e.activity, "highlight-first-frame", first)
            assertTrue("the first frame shows the pink marker under the word: ${hex(firstMode)} vs ${hex(pink)}", near(firstMode, pink, 8))
            assertTrue("the first frame equals the settled one at the word: ${hex(firstMode)} vs ${hex(settledMode)}", near(firstMode, settledMode, 2))
        }
    }

    private fun sideBySide(e: DeviceEditor, md: String, focus: Boolean): Pair<Int, Int> = e.ui {
        val w = e.container.width / 2
        val h = e.container.height / 2
        e.replaceEditor(md, FrameLayout.LayoutParams(w, h), focus)
        w to h
    }

    private fun freshBeside(e: DeviceEditor, w: Int, h: Int, old: TesseraEditText?): TesseraEditText = e.ui {
        old?.let { e.container.removeView(it); it.dispose() }
        e.newEditor(e.view.markdown()).also {
            appLike(it)
            e.container.addView(it, FrameLayout.LayoutParams(w, h).apply { leftMargin = w })
        }
    }

    private fun blankCaret(e: DeviceEditor, vararg shots: Bitmap) {
        val caret = e.ui { e.view.caretRect() } ?: return
        val scrollY = e.ui { e.view.scrollY }
        for (bmp in shots) {
            for (x in (caret.left.toInt() - 3).coerceAtLeast(0)..(caret.right.toInt() + 3).coerceAtMost(bmp.width - 1)) {
                for (y in (caret.top.toInt() - scrollY - 2).coerceAtLeast(0)..(caret.bottom.toInt() - scrollY + 2).coerceAtMost(bmp.height - 1)) bmp.setPixel(x, y, 0)
            }
        }
    }

    private fun assertLikeFresh(e: DeviceEditor, fresh: TesseraEditText, label: String): Bitmap {
        val live = e.capture(e.view)
        val other = e.capture(fresh)
        assertEquals("$label: line tops", e.ui { (0..fresh.layout.lineCount).map { fresh.layout.getLineTop(it) } }, e.ui { (0..e.view.layout.lineCount).map { e.view.layout.getLineTop(it) } })
        blankCaret(e, live, other)
        pixelDiff(live, other)?.let { diff ->
            val name = "highlight-hw-${label.replace(Regex("[^A-Za-z0-9]+"), "-")}"
            savePng(e.activity, "$name-live", live)
            savePng(e.activity, "$name-fresh", other)
            fail("$label: the window (hardware) differs from a fresh editor of the same text: $diff\nmd: ${e.md()}")
        }
        return live
    }

    private fun assertBandUnder(e: DeviceEditor, shot: Bitmap, word: String, argb: Int, label: String) {
        val (band, row) = e.ui {
            val i = e.view.text.toString().indexOf(word)
            val b = bandOf(e.view, i, i + word.length)
            b to (b.top + b.bottom) / 2
        }
        val xs = (0 until shot.width).filter { near(shot.getPixel(it, row), argb, 10) }
        log("$label: band $band, marker pixels on the row $row: ${xs.firstOrNull()}..${xs.lastOrNull()} (${xs.size})")
        assertTrue("$label: marker pixels on the word's row", xs.isNotEmpty())
        assertTrue("$label: the band starts at the word (${xs.first()} vs ${band.left})", abs(xs.first() - band.left) <= 2)
        assertTrue("$label: the band ends at the word (${xs.last()} vs ${band.right})", abs(xs.last() - band.right) <= 2)
        val top = (band.top until band.bottom).firstOrNull { near(shot.getPixel(band.left + 2, it), argb, 10) }
        val bottom = (band.bottom - 1 downTo band.top).firstOrNull { near(shot.getPixel(band.left + 2, it), argb, 10) }
        assertTrue("$label: the band fills the text line (${top}..${bottom} in ${band.top}..${band.bottom})", top != null && bottom != null && top <= band.top + 2 && bottom >= band.bottom - 3)
        assertTrue("$label: nothing above the band", !near(shot.getPixel(band.left + 2, band.top - 3), argb, 10))
        assertTrue("$label: nothing below the band", !near(shot.getPixel(band.left + 2, band.bottom + 2), argb, 10))
    }

    private fun recolorAndUndo(focus: Boolean) {
        val md = "Alpha beta gamma delta\nSecond line of plain text\nThird line of plain text\nFourth line"
        DeviceEditor("", focus).use { e ->
            val (w, h) = sideBySide(e, md, focus)
            e.idle()
            var fresh: TesseraEditText? = null
            val beta = e.at("beta")
            e.select(beta, beta + 4)
            e.ui { e.view.applyHighlight(HighlightColor.Pink) }
            e.idle()
            e.caret(0)
            assertEquals("pink on beta", "Alpha <mark class=\"pink\">beta</mark> gamma delta\nSecond line of plain text\nThird line of plain text\nFourth line", e.md())
            fresh = freshBeside(e, w, h, fresh)
            val pinkShot = assertLikeFresh(e, fresh, "pink on beta (focus $focus)")
            assertBandUnder(e, pinkShot, "beta", pink, "pink on beta (focus $focus)")

            e.select(beta, beta + 4)
            e.ui { e.view.applyHighlight(HighlightColor.Blue) }
            e.idle()
            e.caret(0)
            fresh = freshBeside(e, w, h, fresh)
            val blueShot = assertLikeFresh(e, fresh, "blue over pink (focus $focus)")
            assertBandUnder(e, blueShot, "beta", blue, "blue over pink (focus $focus)")

            e.ui { e.view.undo() }
            e.idle()
            e.caret(0)
            assertEquals("undo gives the pink back", "Alpha <mark class=\"pink\">beta</mark> gamma delta\nSecond line of plain text\nThird line of plain text\nFourth line", e.md())
            fresh = freshBeside(e, w, h, fresh)
            val undone = assertLikeFresh(e, fresh, "undo to pink (focus $focus)")
            assertBandUnder(e, undone, "beta", pink, "undo to pink (focus $focus)")

            e.ui { e.view.undo() }
            e.idle()
            e.caret(0)
            assertEquals("undo again gives the plain text", md, e.md())
            fresh = freshBeside(e, w, h, fresh)
            val plain = assertLikeFresh(e, fresh, "undo to plain (focus $focus)")
            assertEquals("no marker left after the undo", 0, countNear(plain, Rect(0, 0, plain.width, plain.height), pink, 10))
        }
    }

    @Test fun aColorOnAWordAboveOtherParagraphsAndItsUndoLeaveTheWindowAsAFreshEditor() = recolorAndUndo(focus = false)

    @Test fun theSameWithTheFocusInTheEditor() = recolorAndUndo(focus = true)

    private fun assertWrappedBand(e: DeviceEditor, phrase: String, rtl: Boolean) {
        val shot = e.capture(e.view)
        val report = StringBuilder()
        val (lines, fails) = e.ui {
            val v = e.view
            val l = v.layout
            val t = v.text.toString()
            val start = t.indexOf(phrase).also { check(it >= 0) }
            val end = start + phrase.length
            val first = l.getLineForOffset(start)
            val last = l.getLineForOffset(end)
            val fm = v.paint.fontMetricsInt
            var bad = 0
            for (line in first until last) {
                val row = baseline(v, line) + (fm.ascent + fm.descent) / 2
                val lineLeft = (v.totalPaddingLeft + l.getLineLeft(line)).toInt()
                val lineRight = (v.totalPaddingLeft + l.getLineRight(line)).toInt()
                val textLeft = v.totalPaddingLeft
                val textRight = v.width - v.totalPaddingRight
                val outside = if (rtl) (textLeft until lineLeft - 3) else (lineRight + 3 until textRight)
                val leak = outside.count { near(shot.getPixel(it, row), pink, 10) }
                val from = if (!rtl && line == first) xOf(v, start) + 2 else lineLeft + 2
                val to = if (rtl && line == first) xOf(v, start) - 2 else lineRight - 2
                val inside = modeOf(shot, Rect(from, row - 2, to, row + 3))
                report.append("line $line: text ${lineLeft}..${lineRight} of ${textLeft}..${textRight}, marker pixels outside $leak, inside mode ${hex(inside)}\n")
                if (leak > 0 || !near(inside, pink, 10)) bad++
            }
            (last - first + 1) to bad
        }
        log("wrapped (rtl $rtl), $lines lines:\n$report")
        assertTrue("the phrase wraps (rtl $rtl): $lines lines", lines >= 2)
        if (fails > 0) savePng(e.activity, "highlight-wrap-rtl-$rtl", shot)
        assertEquals("rtl $rtl: on every line but the last the marker lies under the characters only:\n$report", 0, fails)
    }

    @Test
    fun aWrappedPhraseHasNoColorPastTheEndOfItsLines() {
        val phrase = "colored words that run on and on across the width of the phone so that they wrap onto the next line and then onto one more line"
        DeviceEditor("").use { e ->
            e.ui { e.replaceEditor("Start <mark class=\"pink\">$phrase</mark> end", full()) }
            e.idle()
            assertWrappedBand(e, phrase, rtl = false)
        }
    }

    @Test
    fun aWrappedRightToLeftPhraseHasNoColorPastTheEndOfItsLines() {
        val phrase = "שלום עולם זה משפט ארוך מאוד שצריך לעבור לשורה הבאה בטלפון הזה ועוד מילים רבות כדי שיגיע לשורה שלישית"
        DeviceEditor("").use { e ->
            e.ui { e.replaceEditor("<mark class=\"pink\">$phrase</mark>", full()) }
            e.idle()
            assertWrappedBand(e, phrase, rtl = true)
        }
    }

    private companion object { const val TAG = "HighlightDevice" }
}
