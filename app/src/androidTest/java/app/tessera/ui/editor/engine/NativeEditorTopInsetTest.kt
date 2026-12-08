package app.tessera.ui.editor.engine

import android.graphics.Bitmap
import android.graphics.Rect
import android.widget.FrameLayout
import app.tessera.core.text.notedoc.ParagraphKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileInputStream

class NativeEditorTopInsetTest {
    private val note = (1..60).joinToString("\n") { "Line $it with some words in it" }

    private class Board(val e: DeviceEditor, val inset: Int, val pad: Int, val w: Int, val h: Int) {
        lateinit var plain: TesseraEditText
    }

    private fun asInTheApp(v: TesseraEditText) {
        val d = v.resources.displayMetrics.density
        v.setPadding(0, (8 * d).toInt(), 0, (24 * d).toInt())
        v.includeFontPadding = false
        v.setLineSpacing(4 * d, 1f)
    }

    private fun board(withPlain: Boolean, withInset: Boolean = true): Board {
        val e = DeviceEditor(note, focus = false)
        val b = e.ui {
            val d = e.view.resources.displayMetrics.density
            asInTheApp(e.view)
            val w = if (withPlain) e.container.width / 2 else e.container.width
            val h = e.container.height
            e.view.layoutParams = FrameLayout.LayoutParams(w, h)
            e.view.topInset = if (withInset) (120 * d).toInt() else 0
            Board(e, (120 * d).toInt(), (8 * d).toInt(), w, h)
        }
        if (withPlain) {
            e.ui {
                b.plain = e.newEditor(note).also {
                    asInTheApp(it)
                    e.container.addView(it, FrameLayout.LayoutParams(b.w, b.h).apply { leftMargin = b.w })
                }
            }
        }
        e.idle()
        return b
    }

    private fun scroll(b: Board, y: Int, plainY: Int? = null) {
        b.e.ui {
            b.e.view.scrollTo(0, y)
            if (plainY != null) b.plain.scrollTo(0, plainY)
        }
        b.e.settleFrames()
    }

    private fun belowThePad(b: Board, shot: Bitmap): Bitmap = Bitmap.createBitmap(shot, 0, b.pad + 2, shot.width, shot.height - b.pad - 2)

    private fun topPx(b: Board, line: Int) = b.e.view.layout.getLineTop(line) + b.e.view.totalPaddingTop - b.e.view.scrollY

    private fun bottomPx(b: Board, line: Int) = b.e.view.layout.getLineBottom(line) + b.e.view.totalPaddingTop - b.e.view.scrollY

    private fun lineTopOnScreen(b: Board, line: Int) = b.e.ui { topPx(b, line) }

    private fun shell(b: Board, cmd: String) {
        FileInputStream(b.e.instrumentation.uiAutomation.executeShellCommand(cmd).fileDescriptor).use { it.readBytes() }
        b.e.settleFrames()
    }

    private fun tapOnLine(b: Board, line: Int) {
        val loc = IntArray(2)
        b.e.ui { b.e.view.getLocationOnScreen(loc) }
        val y = loc[1] + b.e.ui { (topPx(b, line) + bottomPx(b, line)) / 2 }
        shell(b, "input tap ${loc[0] + b.w / 3} $y")
    }

    private fun linesVisibleInTheStrip(b: Board): List<Int> = b.e.ui {
        val l = b.e.view.layout
        (0 until l.lineCount).filter { topPx(b, it) >= 0 && bottomPx(b, it) <= b.inset }
    }

    @Test
    fun textInTheStripIsDrawnByTheHardwarePipelineLikeTextBelowIt() {
        val b = board(withPlain = true)
        b.e.use {
            for (s in listOf(b.inset, b.inset * 2 + 7, b.inset * 5 + 13)) {
                scroll(b, s, s - b.inset)
                val liveShot = b.e.capture(b.e.view)
                val plainShot = b.e.capture(b.plain)
                savePng(b.e.activity, "TopInset-strip-scroll-$s", b.e.capture(b.e.container))
                val live = belowThePad(b, liveShot)
                val plain = belowThePad(b, plainShot)
                assertTrue("scroll $s: text in the strip", countNear(live, Rect(0, 0, b.w, b.inset - b.pad), DeviceStyle.TEXT) > 0)
                assertNull("scroll $s: the window shows the same pixels as an editor without inset scrolled by the inset", pixelDiff(live, plain))
            }
        }
    }

    @Test
    fun textInTheStripStaysFreshAfterAKindToggleOfALineInIt() {
        val b = board(withPlain = true)
        b.e.use {
            val s = b.inset * 3
            scroll(b, s)
            val line = linesVisibleInTheStrip(b).first()
            val offset = b.e.ui { b.e.view.layout.getLineStart(line) }
            b.e.caret(offset)
            b.e.ui { b.e.view.toggleKind(ParagraphKind.Heading) }
            b.e.settleFrames()
            val md = b.e.md()
            val fresh = b.e.ui {
                b.e.container.removeView(b.plain)
                b.e.newEditor(md).also {
                    asInTheApp(it)
                    b.e.container.addView(it, FrameLayout.LayoutParams(b.w, b.h).apply { leftMargin = b.w })
                }
            }
            val sNow = b.e.ui { b.e.view.scrollY }
            b.e.ui { fresh.scrollTo(0, sNow - b.inset) }
            savePng(b.e.activity, "TopInset-strip-after-toggle", b.e.capture(b.e.container))
            val live = belowThePad(b, b.e.capture(b.e.view))
            val freshShot = belowThePad(b, b.e.capture(fresh))
            assertNull("line $line made a heading in the strip", pixelDiff(live, freshShot))
        }
    }

    @Test
    fun aTapOnAVisibleLineOfTheStripPutsTheCaretThereWithoutScrolling() {
        val b = board(withPlain = false)
        b.e.use {
            for (s in listOf(b.inset * 3, b.inset + 1, b.inset / 2)) {
                scroll(b, s)
                val strip = linesVisibleInTheStrip(b)
                assertTrue("scroll $s: lines in the strip: $strip", strip.isNotEmpty())
                val line = strip[strip.size / 2]
                val before = b.e.capture(b.e.container)
                tapOnLine(b, line)
                val (selLine, scrollY) = b.e.ui { b.e.view.layout.getLineForOffset(b.e.view.selectionStart) to b.e.view.scrollY }
                savePng(b.e.activity, "TopInset-tap-before-$s", before)
                savePng(b.e.activity, "TopInset-tap-after-$s", b.e.capture(b.e.container))
                assertEquals("scroll $s: the caret is on the tapped line", line, selLine)
                assertEquals("scroll $s: the tap did not scroll", s, scrollY)
            }
        }
    }

    @Test
    fun arrowsInsideTheStripDoNotScroll() {
        val b = board(withPlain = false)
        b.e.use {
            for (s in listOf(b.inset * 3, b.inset / 2 + 1)) {
                scroll(b, s)
                val strip = linesVisibleInTheStrip(b)
                assertTrue("scroll $s: lines in the strip: $strip", strip.size >= 2)
                tapOnLine(b, strip.last())
                val start = b.e.ui { b.e.view.scrollY }
                assertEquals("scroll $s: the tap did not scroll", s, start)
                repeat(strip.size - 1) { shell(b, "input keyevent KEYCODE_DPAD_UP") }
                assertEquals("scroll $s: caret reached the first line of the strip", strip.first(), b.e.ui { b.e.view.layout.getLineForOffset(b.e.view.selectionStart) })
                assertEquals("scroll $s: moved up inside the strip", start, b.e.ui { b.e.view.scrollY })
                repeat(strip.size - 1) { shell(b, "input keyevent KEYCODE_DPAD_DOWN") }
                assertEquals("scroll $s: moved down inside the strip", start, b.e.ui { b.e.view.scrollY })
            }
        }
    }

    @Test
    fun aCaretOnALineAboveTheScreenScrollsItToTheTopEdge() {
        val b = board(withPlain = false)
        b.e.use {
            scroll(b, b.inset * 6)
            b.e.ui { b.e.view.requestFocus() }
            b.e.caret(b.e.ui { b.e.view.layout.getLineStart(2) })
            b.e.settleFrames()
            assertEquals(0, lineTopOnScreen(b, 2))
        }
    }

    private fun handleDragLands(withInset: Boolean) {
        val b = board(withPlain = false, withInset = withInset)
        val tag = if (withInset) "inset" else "plain"
        b.e.use {
            val s = b.inset * 3
            scroll(b, s)
            val d = b.e.ui { b.e.view.resources.displayMetrics.density }
            val loc = IntArray(2)
            b.e.ui { b.e.view.getLocationOnScreen(loc) }
            val lowLine = b.e.ui { (0 until b.e.view.layout.lineCount).first { topPx(b, it) >= b.inset + 3 * b.pad } }
            val y = loc[1] + b.e.ui { (topPx(b, lowLine) + bottomPx(b, lowLine)) / 2 }
            shell(b, "input swipe ${loc[0] + b.w / 3} $y ${loc[0] + b.w / 3} $y 900")
            val (selStart, selEnd) = b.e.ui { b.e.view.selectionStart to b.e.view.selectionEnd }
            assertTrue("$tag: the long press selected a word: $selStart..$selEnd", selEnd > selStart)
            val startLine = b.e.ui { b.e.view.layout.getLineForOffset(selStart) }
            assertEquals("$tag: the word is on the pressed line", lowLine, startLine)
            savePng(b.e.activity, "TopInset-handle-$tag-before", b.e.capture(b.e.container))
            val handleX = loc[0] + b.e.ui { b.e.view.totalPaddingLeft + b.e.view.layout.getPrimaryHorizontal(selStart).toInt() } - (6 * d).toInt()
            val handleY = loc[1] + b.e.ui { bottomPx(b, startLine) } + (10 * d).toInt()
            val minTop = if (withInset) 0 else b.pad
            val target = b.e.ui {
                (0 until b.e.view.layout.lineCount).filter { topPx(b, it) >= minTop && bottomPx(b, it) <= b.inset }.let { it[it.size / 2] }
            }
            val targetY = loc[1] + b.e.ui { (topPx(b, target) + bottomPx(b, target)) / 2 }
            shell(b, "input swipe $handleX $handleY ${loc[0] + b.w / 3} $targetY 900")
            val (start, end, scrollY) = b.e.ui { Triple(b.e.view.selectionStart, b.e.view.selectionEnd, b.e.view.scrollY) }
            val reached = b.e.ui { b.e.view.layout.getLineForOffset(minOf(start, end)) }
            savePng(b.e.activity, "TopInset-handle-$tag-after", b.e.capture(b.e.container))
            val message = "$tag: the start handle is near the line it was dragged to: line $reached, target $target (selection $start..$end, scrollY $scrollY, was $selStart..$selEnd)"
            assertTrue(message, kotlin.math.abs(reached - target) <= 2)
            if (withInset) assertTrue("$tag: the handle is in the strip, not at its edge: line $reached, target $target", b.e.ui { topPx(b, reached) < b.inset - b.pad })
            if (withInset) assertEquals("$tag: the drag did not scroll", s, scrollY)
        }
    }

    @Test
    fun theStartHandleDraggedIntoTheStripSelectsThereWithoutScrolling() = handleDragLands(withInset = true)

    @Test
    fun theStartHandleDraggedUpWithoutInsetLandsWhereItDidBefore() = handleDragLands(withInset = false)
}
