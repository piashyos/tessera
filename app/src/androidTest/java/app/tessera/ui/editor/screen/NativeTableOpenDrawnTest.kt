package app.tessera.ui.editor.screen

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.ViewTreeObserver
import app.tessera.core.text.markdownblocks.TableGrid
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.editor.engine.tableZones
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout

@HiltAndroidTest
class NativeTableOpenDrawnTest : NativeAppTest() {
    @get:Rule(order = 2)
    val timeout: Timeout = Timeout.builder().withTimeout(12L, TimeUnit.MINUTES).withLookingForStuckThread(true).build()

    private val grid = TableGrid(
        listOf("Name", "Qty", "Note"),
        listOf(listOf("apple", "3", "red"), listOf("pear", "1", "green"), listOf("plum", "7", "violet")),
    )

    private val tables by lazy { Tables(app) }

    private fun md() = note("Intro line", grid, "Outro line", "more text below", *(0..30).map { "filler $it" }.toTypedArray())

    private val small = TableGrid(listOf("Item", "Price"), listOf(listOf("tea", "2")))

    private fun twoTables() = note("Intro line", grid, "Middle line", small, "Outro line", *(0..30).map { "filler $it" }.toTypedArray())

    private fun placesAndOverlays(): Pair<List<Int>, List<Int>>? {
        val host = tables.host() ?: return null
        val editor = host.getChildAt(0) as? TesseraEditText ?: return null
        if (host.childCount < 3) return null
        val overlays = (1 until host.childCount).map { host.getChildAt(it) }
        if (overlays.any { it.height == 0 }) return null
        val places = editor.tableZones().sortedBy { it.rect.top }.map { it.rect.height() }
        return places to overlays.sortedBy { it.translationY }.map { it.height }
    }

    private class Shown(val clipHeight: Int, val neededHeight: Int, val overlayHeight: Int)

    private fun shownNow(): Shown? {
        val host = tables.host() ?: return null
        if (host.childCount < 2) return null
        val overlay = host.getChildAt(1)
        if (overlay.height == 0) return null
        val clip = overlay.clipBounds?.height() ?: overlay.height
        return Shown(clip, minOf(overlay.height, host.height - overlay.translationY.toInt()), overlay.height)
    }

    private fun inWindow(e: TesseraEditText, i: Int = 0): Rect = app.ui {
        val loc = IntArray(2).also { e.getLocationInWindow(it) }
        val decor = app.activity().window.decorView
        Rect(e.tableZones()[i].rect).apply { offset(loc[0], loc[1]); intersect(0, 0, decor.width, decor.height) }
    }

    private fun pixels(r: Rect): Bitmap? {
        if (r.isEmpty) return null
        val bmp = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888)
        val latch = CountDownLatch(1)
        var result = -1
        app.ui { PixelCopy.request(app.activity().window, r, bmp, { result = it; latch.countDown() }, Handler(Looper.getMainLooper())) }
        latch.await(5, TimeUnit.SECONDS)
        return bmp.takeIf { result == PixelCopy.SUCCESS }
    }

    private fun edges(b: Bitmap): Int {
        var n = 0
        val row = IntArray(b.width)
        for (y in 0 until b.height) {
            b.getPixels(row, 0, b.width, 0, y, b.width, 1)
            for (x in 1 until b.width) {
                val a = row[x - 1]
                val c = row[x]
                val d = abs(((a shr 16) and 255) - ((c shr 16) and 255)) + abs(((a shr 8) and 255) - ((c shr 8) and 255)) + abs((a and 255) - (c and 255))
                if (d > 90) n++
            }
        }
        return n
    }

    private fun notDrawn(e: TesseraEditText, i: Int = 0): String? {
        val r = inWindow(e, i)
        val rect = Rect(r.left, r.top, r.right, minOf(r.bottom, r.top + 300))
        val bmp = pixels(rect) ?: return "no pixels for $rect"
        val n = edges(bmp)
        return if (n < 150) "edges=$n rect=$rect" else null
    }

    @Test
    fun aTableIsDrawnOnEveryOpeningWithoutATouch() {
        val id = "qa-table-open-drawn"
        app.launch()
        app.seed(id, md(), System.currentTimeMillis())
        val failures = ArrayList<String>()
        repeat(OPENINGS) { i ->
            val frames = tables.Frames { shownNow() }.start()
            val e = app.open(id)
            frames.stop()
            val first = frames.list.firstOrNull()
            var last: String? = "never checked"
            val until = SystemClock.uptimeMillis() + 1_000
            do {
                last = notDrawn(e)
                if (last == null) break
                Thread.sleep(100)
            } while (SystemClock.uptimeMillis() < until)
            val firstFrame = when {
                first == null -> "the overlay was never seen on a frame"
                first.clipHeight < first.neededHeight -> "first frame with the overlay: clip ${first.clipHeight} of ${first.neededHeight} (overlay ${first.overlayHeight})"
                else -> null
            }
            Log.i(TAG, "opening $i: first frame ${firstFrame ?: "clip ok"}, settled ${last ?: "drawn"}")
            listOfNotNull(firstFrame, last?.let { "not drawn after 1 s: $it" }).forEach { failures += "opening $i: $it" }
            app.back()
        }
        assertEquals("openings with a table that was not drawn (${failures.size})", emptyList<String>(), failures)
    }

    @Test
    fun twoTablesOfDifferentHeightsKeepTheirPlacesOnEveryDrawnFrameOfTheOpening() {
        val id = "qa-table-open-two"
        app.launch()
        app.seed(id, twoTables(), System.currentTimeMillis())
        val failures = ArrayList<String>()
        val heights = LinkedHashSet<List<Int>>()
        repeat(OPENINGS) { i ->
            val frames = CopyOnWriteArrayList<Pair<List<Int>, List<Int>>>()
            val listener = ViewTreeObserver.OnDrawListener { placesAndOverlays()?.let { frames += it } }
            val decor = app.ui { app.activity().window.decorView }
            app.ui { decor.viewTreeObserver.addOnDrawListener(listener) }
            val e = app.open(id)
            tables.awaitOverlays(e, 2)
            Thread.sleep(500)
            app.ui { decor.viewTreeObserver.removeOnDrawListener(listener) }
            val wrong = frames.withIndex().filter { (_, f) -> f.first != f.second }
            frames.lastOrNull()?.let { heights += it.second }
            val notDrawn = listOf(0, 1).mapNotNull { z -> notDrawn(e, z)?.let { "table $z not drawn: $it" } }
            Log.i(TAG, "two tables, opening $i: ${frames.size} drawn frames with both overlays, first ${frames.firstOrNull()}, wrong ${wrong.size}${wrong.firstOrNull()?.let { (n, f) -> ", first wrong frame $n: places ${f.first}, overlays ${f.second}" } ?: ""}")
            if (frames.isEmpty()) failures += "opening $i: no drawn frame with both overlays"
            wrong.firstOrNull()?.let { (n, f) -> failures += "opening $i: frame $n of ${frames.size}: places ${f.first}, overlays ${f.second}" }
            notDrawn.forEach { failures += "opening $i: $it" }
            app.back()
        }
        assertTrue("the two tables have different heights: $heights", heights.all { it.size == 2 && it[0] != it[1] })
        assertEquals("openings where the place under a table is not its overlay's height on a drawn frame (${failures.size})", emptyList<String>(), failures)
    }

    private companion object {
        const val OPENINGS = 10
        const val TAG = "TableOpenDrawn"
    }
}
