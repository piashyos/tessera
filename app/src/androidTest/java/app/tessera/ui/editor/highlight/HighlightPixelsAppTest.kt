package app.tessera.ui.editor.highlight

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.ui.UiTestTags
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.editor.engine.spans.HighlightMarkSpan
import app.tessera.ui.editor.screen.OpenMonitor
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class HighlightPixelsAppTest : HighlightApp() {

    private val words = listOf("alpha", "bravo", "delta", "gamma", "kilo")
    private val refs = listOf("one", "two", "three", "four", "five")

    private fun selectionOverEveryColor(id: String, classic: Boolean, mode: ThemeMode) {
        skin(classic, mode)
        val refLine = HighlightColor.entries.mapIndexed { i, c -> "<mark class=\"${c.cssClass}\">${refs[i]}</mark>" }.joinToString(" plain ")
        val e = openNote(id, longNote("${words.joinToString(" plain ")}\n$refLine", lines = 10))
        focusFirstLine(e)
        val report = StringBuilder()
        var failures = 0
        for ((i, c) in HighlightColor.entries.withIndex()) {
            val word = selectWord(e, words[i])
            pressHighlight()
            choose(c, "$id ${c.name}")
            d.settle(600)
            assertEquals("$id ${c.name}: the selection stays", word, sel(e))
            assertTrue("$id ${c.name}: the editor keeps the focus", d.ui { e.isFocused })
            val bmp = windowShot()
            val ref = range(e, refs[i])
            val selected = modeOf(bmp, band(e, word.first, word.second))
            val plain = modeOf(bmp, band(e, ref.first, ref.second))
            val fill = d.ui { e.editorStyle.highlightColors[c.ordinal] }
            val dlt = delta(selected, plain)
            report.append("${c.name}: selected ${hexOf(selected)}, unselected ${hexOf(plain)}, marker ${hexOf(fill)}, delta $dlt\n")
            if (dlt < 24 || !near(plain, fill, 8)) failures++
            shot("$id-${c.name.lowercase()}")
        }
        d.log("R32 $id:\n$report")
        assertEquals("R32 $id: a selected colored word differs from an unselected one of the same color by ≥ 24, and the unselected shows the marker color:\n$report", 0, failures)
    }

    @Test fun selectionOverEveryColorTesseraLight() = selectionOverEveryColor("r32-tessera-light", classic = false, mode = ThemeMode.LIGHT)

    @Test fun selectionOverEveryColorTesseraDark() = selectionOverEveryColor("r32-tessera-dark", classic = false, mode = ThemeMode.DARK)

    @Test fun selectionOverEveryColorClassicLight() = selectionOverEveryColor("r32-classic-light", classic = true, mode = ThemeMode.LIGHT)

    @Test fun selectionOverEveryColorClassicDark() = selectionOverEveryColor("r32-classic-dark", classic = true, mode = ThemeMode.DARK)

    @Test
    fun theCaretInAColoredWordIsSeen() {
        skin(classic = false)
        val e = openNote("r33-caret", "Plain words <mark class=\"pink\">colored</mark> and plain words")
        focusEnd(e)
        val w = range(e, "colored")
        focusAt(e, w.first + 3)
        val caret = sel(e)
        assertTrue("R33: the caret is inside the colored word: $caret, word $w", caret.first == caret.second && caret.first > w.first && caret.first < w.second)
        val (accent, rect) = d.ui {
            val r = e.caretRect() ?: android.graphics.RectF()
            val loc = IntArray(2).also { e.getLocationInWindow(it) }
            e.editorStyle.accentColor to Rect((loc[0] + r.left - e.scrollX).toInt(), (loc[1] + r.top - e.scrollY).toInt(), (loc[0] + r.right - e.scrollX).toInt() + 1, (loc[1] + r.bottom - e.scrollY).toInt())
        }
        val counts = (1..10).map {
            val bmp = windowShot()
            var n = 0
            for (y in rect.top until rect.bottom) for (x in rect.left until rect.right) if (near(bmp.getPixel(x, y), accent, 24)) n++
            Thread.sleep(120)
            n
        }
        d.log("R33: caret rect $rect, accent ${hexOf(accent)}, caret pixels per frame $counts")
        assertTrue("R33: on some frame the caret column has caret-colored pixels: $counts", counts.any { it >= rect.height() })
    }

    @Test
    fun aNoteOpensWithItsMarkerOnTheFirstFrameOfTheEditor() {
        skin(classic = false)
        note("r34-first", "Note", body = "Plain words <mark class=\"pink\">colored</mark> and plain words")
        d.launch()
        val activity = d.activity() ?: error("no activity")
        val done = CountDownLatch(1)
        val thread = HandlerThread("first-frame").apply { start() }
        var firstColors: List<Int>? = null
        var firstSpans = -1
        var firstBand = Rect()
        var firstShot: Bitmap? = null
        var frameAt = 0L
        val listener = object : ViewTreeObserver.OnDrawListener {
            var armed = true
            override fun onDraw() {
                if (!armed) return
                val ed = find(activity.window.decorView) ?: return
                if (ed.layout == null || !ed.text.toString().contains("colored")) return
                armed = false
                val t = ed.text!!
                val i = t.toString().indexOf("colored")
                firstSpans = t.getSpans(i, i + 7, HighlightMarkSpan::class.java).size
                firstColors = ed.editorStyle.highlightColors
                ed.viewTreeObserver.registerFrameCommitCallback {
                    firstBand = bandOnMain(ed, i, i + 7)
                    frameAt = SystemClock.uptimeMillis()
                    val dv = activity.window.decorView
                    val bmp = Bitmap.createBitmap(dv.width, dv.height, Bitmap.Config.ARGB_8888)
                    PixelCopy.request(activity.window, bmp, { r -> if (r == PixelCopy.SUCCESS) firstShot = bmp; done.countDown() }, Handler(thread.looper))
                }
            }
        }
        d.ui { activity.window.decorView.viewTreeObserver.addOnDrawListener(listener) }
        try {
            d.tap(d.await("the note's card") { d.card("r34-first") })
            check(done.await(60, TimeUnit.SECONDS)) { "no first frame of the editor" }
        } finally {
            thread.quitSafely()
            d.ui { activity.window.decorView.viewTreeObserver.removeOnDrawListener(listener) }
        }
        d.await("the editor", 60_000) { d.byTag(UiTestTags.EditorRoot).firstOrNull() }
        val e = d.await("the native editor") { editor() }
        d.settle(2_000)
        val settledColors = d.ui { e.editorStyle.highlightColors }
        val settled = windowShot()
        val r = range(e, "colored")
        val settledBand = band(e, r.first, r.second)
        val first = firstShot ?: error("PixelCopy of the first frame failed")
        val firstMode = modeOf(first, firstBand)
        val settledMode = modeOf(settled, settledBand)
        val pink = settledColors[HighlightColor.Pink.ordinal]
        d.log("R34: first frame marker spans $firstSpans, colors ${firstColors?.map(::hexOf)}, settled ${settledColors.map(::hexOf)}; band first $firstBand mode ${hexOf(firstMode)}, settled $settledBand mode ${hexOf(settledMode)}, pink ${hexOf(pink)}")
        bitmapToDevice(first, "r34-first-frame")
        assertEquals("R34: the word has its marker span on the editor's first drawn frame", 1, firstSpans)
        assertEquals("R34: the marker colors on the first frame are the theme's", settledColors, firstColors)
        assertTrue("R34: settled, the word shows the pink marker (${hexOf(settledMode)} vs ${hexOf(pink)})", near(settledMode, pink, 8))
    }

    private fun bitmapToDevice(b: Bitmap, name: String) {
        d.shell("mkdir -p $SHOTS")
        val f = java.io.File(ctx.cacheDir, "$name.png")
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        d.shell("cp ${f.absolutePath} $SHOTS/$name.png")
    }

    private fun find(v: View): TesseraEditText? {
        if (v is TesseraEditText) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
        return null
    }

    @Test
    fun aTapOnALinkInsideAMarkerOpensItWhileReading() {
        skin(classic = false)
        val url = "https://developer.android.com/guide"
        val e = openNote("r30-link", "Read <mark class=\"pink\">the [docs]($url) now</mark> please")
        assertFalse("R30: the note opens for reading: the editor is not in focus", d.ui { e.isFocused })
        val monitor = OpenMonitor()
        d.instrumentation.addMonitor(monitor)
        try {
            val w = range(e, "docs")
            val (x, y) = at(e, w.first + 2)
            d.tap(x, y)
            d.settle(1_500)
            d.log("R30: tap on the link under the marker: opened ${monitor.opened}, focused ${d.ui { e.isFocused }}")
            assertEquals("R30: the link opens once", listOf(url), monitor.opened.toList())
            assertFalse("R30: no caret", d.ui { e.isFocused })
        } finally {
            d.instrumentation.removeMonitor(monitor)
        }
    }
}
