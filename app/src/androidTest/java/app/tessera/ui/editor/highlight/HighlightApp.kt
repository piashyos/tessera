package app.tessera.ui.editor.highlight

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inspector.WindowInspector
import androidx.compose.ui.semantics.Role
import app.tessera.R
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.ui.UiTestTags
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.notes.AppearanceAppTest
import app.tessera.ui.notes.UiNode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.fail

abstract class HighlightApp : AppearanceAppTest() {

    protected fun skin(classic: Boolean, mode: ThemeMode = ThemeMode.LIGHT, palette: ThemePalette = ThemePalette.Default) {
        theme(mode, palette)
        runBlocking {
            prefs.setClassicMaterial(classic)
            prefs.setAmoled(false)
        }
    }

    internal fun editor(): TesseraEditText? {
        val activity = d.activity() ?: return null
        return d.ui {
            fun find(v: View): TesseraEditText? {
                if (v is TesseraEditText) return v
                if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
                return null
            }
            activity.window?.decorView?.let(::find)?.takeIf { it.isAttachedToWindow && it.layout != null }
        }
    }

    protected fun md(e: TesseraEditText) = d.ui { e.markdown() }
    protected fun sel(e: TesseraEditText) = d.ui { e.selectionStart to e.selectionEnd }

    protected fun openNote(id: String, body: String): TesseraEditText {
        note(id, "Note", body = body)
        d.launch()
        d.tap(d.await("the note's card") { d.card(id) })
        d.await("the editor", 60_000) { d.byTag(UiTestTags.EditorRoot).firstOrNull() }
        val e = d.await("the native editor", 30_000) { editor() }
        d.settle(1_000)
        return e
    }

    protected fun at(e: TesseraEditText, offset: Int): Pair<Int, Int> = d.ui {
        val loc = IntArray(2).also { e.getLocationOnScreen(it) }
        val l = e.layout
        val line = l.getLineForOffset(offset)
        val x = e.totalPaddingLeft - e.scrollX + (l.getPrimaryHorizontal(offset) + l.getPrimaryHorizontal((offset + 1).coerceAtMost(e.length()))) / 2f
        val y = e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2f
        (loc[0] + x).toInt() to (loc[1] + y).toInt()
    }

    protected fun range(e: TesseraEditText, w: String): Pair<Int, Int> {
        val i = d.ui { e.text.toString().indexOf(w) }
        check(i >= 0) { "no \"$w\" in the note" }
        return i to i + w.length
    }

    protected fun focusEnd(e: TesseraEditText) {
        val (x, y) = d.ui {
            val loc = IntArray(2).also { e.getLocationOnScreen(it) }
            val l = e.layout
            val line = l.lineCount - 1
            (loc[0] + (e.totalPaddingLeft + l.getLineRight(line) + 40f).coerceAtMost(e.width - 10f)).toInt() to
                (loc[1] + e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2f).toInt()
        }
        d.tap(x, y)
        d.awaitIme()
        d.ui { e.setSelection(e.length()) }
        d.settle(400)
    }

    protected fun focusFirstLine(e: TesseraEditText) {
        val (x, y) = d.ui {
            val loc = IntArray(2).also { e.getLocationOnScreen(it) }
            val l = e.layout
            (loc[0] + (e.totalPaddingLeft + l.getLineRight(0) + 40f).coerceAtMost(e.width - 10f)).toInt() to
                (loc[1] + e.totalPaddingTop - e.scrollY + (l.getLineTop(0) + l.getLineBottom(0)) / 2f).toInt()
        }
        d.tap(x, y)
        d.awaitIme()
        d.ui { e.setSelection(0) }
        d.settle(400)
    }

    protected fun focusAt(e: TesseraEditText, offset: Int) {
        val (x, y) = at(e, offset)
        d.tap(x, y)
        d.awaitIme()
        d.settle(400)
    }

    protected fun longPress(p: Pair<Int, Int>) {
        d.shell("input swipe ${p.first} ${p.second} ${p.first} ${p.second} 1000")
        d.settle(800)
    }

    protected fun selectWord(e: TesseraEditText, w: String): Pair<Int, Int> {
        val r = range(e, w)
        repeat(3) { attempt ->
            longPress(at(e, r.first + w.length / 2))
            if (sel(e) == r) return r
            d.log("long press on \"$w\" (attempt ${attempt + 1}): selection ${sel(e)}, want $r")
        }
        fail("\"$w\" is not selected by a long press: ${sel(e)}, want $r")
        error("unreachable")
    }

    protected val highlightLabel get() = s(R.string.editor_highlight)

    internal fun barButton(label: String): UiNode? {
        val nodes = d.nodes()
        val pinnedMoreIconLeft = nodes.firstOrNull { it.desc == s(R.string.toolbar_more) && d.onScreen(it) && !it.inPopup }?.bounds?.left
            ?: (d.screenWidth() - d.dp(48f))
        val limit = pinnedMoreIconLeft - d.dp(36f)
        return nodes.firstOrNull { it.desc == label && d.onScreen(it) && !it.inPopup && it.bounds.left >= 0 && it.bounds.right <= limit }
    }

    private fun stableBarButton(label: String): UiNode? {
        val a = barButton(label) ?: return null
        Thread.sleep(300)
        val b = barButton(label) ?: return null
        return b.takeIf { it.bounds == a.bounds }
    }

    internal fun revealHighlight(): UiNode {
        repeat(4) {
            stableBarButton(highlightLabel)?.let { return it }
            val undo = d.await("the Undo button") { d.descs(s(R.string.toolbar_undo)).firstOrNull { d.onScreen(it) && !it.inPopup } }
            val fromX = d.screenWidth() / 2 + d.dp(80f)
            d.shell("input swipe $fromX ${undo.bounds.centerY()} ${fromX - d.dp(160f)} ${undo.bounds.centerY()} 600")
            d.settle(900)
            d.log("reveal swipe ${it + 1} from x $fromX: Highlight at ${d.descs(highlightLabel).firstOrNull { n -> !n.inPopup }?.bounds}")
        }
        return d.await("the Highlight button clear of the pinned ⋯") { stableBarButton(highlightLabel) }
    }

    protected fun cardOpen() = d.nodes().any { it.inPopup && it.text == highlightLabel }

    protected fun pressHighlight() {
        repeat(2) { attempt ->
            val b = revealHighlight()
            d.log("Highlight button at ${b.bounds} (attempt ${attempt + 1})")
            d.tap(b)
            val until = SystemClock.uptimeMillis() + 6_000
            while (SystemClock.uptimeMillis() < until) {
                if (cardOpen()) { d.settle(700); return }
                Thread.sleep(150)
            }
        }
        error("the Highlight card did not open; on screen: ${d.visibleTexts()}")
    }

    protected fun awaitCardClosed(what: String) = d.awaitTrue("$what: the card closed") { !cardOpen() }

    protected fun colorLabel(c: HighlightColor?): String = s(
        when (c) {
            null -> R.string.appearance_color_none
            HighlightColor.Purple -> R.string.color_purple
            HighlightColor.Pink -> R.string.color_pink
            HighlightColor.Orange -> R.string.color_orange
            HighlightColor.Mint -> R.string.color_teal
            HighlightColor.Blue -> R.string.color_blue
        },
    )

    internal fun dot(c: HighlightColor?): UiNode =
        d.await("the dot ${colorLabel(c)}") { d.nodes().firstOrNull { it.inPopup && it.desc == colorLabel(c) && it.role == Role.RadioButton } }

    protected fun choose(c: HighlightColor?, what: String) {
        d.tap(dot(c))
        awaitCardClosed(what)
    }

    protected fun menuLabels(): List<String> = buildList {
        for (w in d.ua.windows) {
            if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
            fun walk(n: AccessibilityNodeInfo) {
                val t = (n.text ?: n.contentDescription)?.toString()
                if (!t.isNullOrBlank() && n.isClickable) add(t)
                for (i in 0 until n.childCount) n.getChild(i)?.let(::walk)
            }
            w.root?.let(::walk)
        }
    }

    private fun isCopy(t: String) = t.equals("Copy", ignoreCase = true) || t.equals("Копировать", ignoreCase = true)

    protected fun copyShown() = menuLabels().any(::isCopy)

    protected fun awaitCopy(what: String) {
        val until = SystemClock.uptimeMillis() + 4_000
        while (SystemClock.uptimeMillis() < until) {
            if (copyShown()) return
            Thread.sleep(150)
        }
        fail("$what: the system selection panel with Copy is not shown: ${menuLabels()}")
    }

    protected fun assertNoCopy(what: String, ms: Long = 2_000) {
        val until = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < until) {
            val labels = menuLabels()
            assertFalse("$what: the system selection panel is shown: $labels", labels.any(::isCopy))
            Thread.sleep(150)
        }
    }

    protected fun handleWindows(): List<String> = d.ui {
        val found = mutableListOf<String>()
        fun walk(v: View) {
            if (v.javaClass.name.contains("HandleView") && v.isShown) found += v.javaClass.name.substringAfterLast('.')
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow && it.isShown }.forEach(::walk)
        found
    }

    protected fun handlePixels(e: TesseraEditText, end: Int): Int {
        val (accent, square) = d.ui {
            val loc = IntArray(2).also { e.getLocationOnScreen(it) }
            val l = e.layout
            val line = l.getLineForOffset(end)
            val x = (loc[0] + e.totalPaddingLeft - e.scrollX + l.getPrimaryHorizontal(end)).toInt()
            val y = loc[1] + e.totalPaddingTop - e.scrollY + l.getLineBottom(line)
            val half = (12 * e.resources.displayMetrics.density).toInt()
            e.editorStyle.accentColor to Rect(x - half, y, x + half, y + 2 * half)
        }
        val shot = d.screenshot()
        var n = 0
        for (yy in square.top.coerceAtLeast(0) until square.bottom.coerceAtMost(shot.height)) {
            for (xx in square.left.coerceAtLeast(0) until square.right.coerceAtMost(shot.width)) if (near(shot.getPixel(xx, yy), accent, 8)) n++
        }
        return n
    }

    protected fun handlesGone(e: TesseraEditText, end: Int, what: String) {
        val windows = handleWindows()
        val pixels = handlePixels(e, end)
        d.log("$what: handle windows $windows, accent pixels under the selection end $pixels")
        if (windows.isNotEmpty() || pixels > 0) {
            shot("fail-handles-${what.replace(Regex("[^A-Za-z0-9]+"), "-")}")
            fail("$what: selection handles are shown (windows $windows, accent pixels $pixels)")
        }
    }

    protected fun windowShot(): Bitmap {
        val activity = d.activity() ?: error("no activity")
        val (w, h) = d.ui { activity.window.decorView.width to activity.window.decorView.height }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val thread = HandlerThread("pixel-copy").apply { start() }
        try {
            val done = CountDownLatch(1)
            var result = -1
            d.ui { PixelCopy.request(activity.window, bmp, { result = it; done.countDown() }, Handler(thread.looper)) }
            check(done.await(5, TimeUnit.SECONDS)) { "PixelCopy timed out" }
            check(result == PixelCopy.SUCCESS) { "PixelCopy failed: $result" }
        } finally {
            thread.quitSafely()
        }
        return bmp
    }

    protected fun band(e: TesseraEditText, from: Int, to: Int): Rect = d.ui { bandOnMain(e, from, to) }

    protected fun bandOnMain(e: TesseraEditText, from: Int, to: Int): Rect = run {
        val loc = IntArray(2).also { e.getLocationInWindow(it) }
        val l = e.layout
        val line = l.getLineForOffset(from)
        val fm = e.paint.fontMetricsInt
        val base = loc[1] + e.totalPaddingTop - e.scrollY + l.getLineBaseline(line)
        val a = (loc[0] + e.totalPaddingLeft - e.scrollX + l.getPrimaryHorizontal(from)).toInt()
        val b = (loc[0] + e.totalPaddingLeft - e.scrollX + l.getPrimaryHorizontal(to)).toInt()
        Rect(min(a, b) + 3, base + fm.ascent + 3, max(a, b) - 3, base + fm.descent - 3)
    }

    protected fun modeOf(b: Bitmap, r: Rect): Int {
        val counts = HashMap<Int, Int>()
        for (y in r.top.coerceAtLeast(0) until r.bottom.coerceAtMost(b.height)) {
            for (x in r.left.coerceAtLeast(0) until r.right.coerceAtMost(b.width)) counts.merge(b.getPixel(x, y), 1, Int::plus)
        }
        return counts.maxByOrNull { it.value }?.key ?: error("empty region $r")
    }

    protected fun delta(a: Int, b: Int) = maxOf(
        abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)),
        abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)),
        abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)),
    )

    protected fun near(p: Int, argb: Int, tol: Int) = delta(p, argb) <= tol

    protected fun hexOf(p: Int) = "#%06X".format(p and 0xFFFFFF)

    protected fun shot(name: String) {
        d.shell("mkdir -p $SHOTS")
        d.shell("screencap -p $SHOTS/$name.png")
        d.log("shot $name")
    }

    private fun inject(down: Long, at: Long, action: Int, x: Int, y: Int, waitForDispatch: Boolean = true) {
        val ev = MotionEvent.obtain(down, at, action, x.toFloat(), y.toFloat(), 0)
        ev.source = InputDevice.SOURCE_TOUCHSCREEN
        d.ua.injectInputEvent(ev, waitForDispatch)
        ev.recycle()
    }

    protected fun doubleTap(x: Int, y: Int, gapMs: Long = 70) {
        val t = SystemClock.uptimeMillis()
        val t2 = t + 30 + gapMs
        inject(t, t, MotionEvent.ACTION_DOWN, x, y, waitForDispatch = false)
        inject(t, t + 30, MotionEvent.ACTION_UP, x, y, waitForDispatch = false)
        inject(t2, t2, MotionEvent.ACTION_DOWN, x, y, waitForDispatch = false)
        inject(t2, t2 + 30, MotionEvent.ACTION_UP, x, y, waitForDispatch = false)
        d.log("double tap at ($x, $y): queued in ${SystemClock.uptimeMillis() - t} ms, event times 0, 30, ${t2 - t}, ${t2 - t + 30} ms")
    }

    private fun imeNodes(): List<AccessibilityNodeInfo> = buildList {
        fun walk(n: AccessibilityNodeInfo) { add(n); for (i in 0 until n.childCount) n.getChild(i)?.let(::walk) }
        d.ua.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.root?.let(::walk)
    }

    protected fun gboardKey(desc: String): Rect? = imeNodes().firstOrNull {
        it.contentDescription?.toString().equals(desc, ignoreCase = desc.length == 1)
    }?.let { n -> Rect().also { n.getBoundsInScreen(it) } }

    protected fun gboardType(s: String) = s.forEach { ch ->
        val r = gboardKey(if (ch == ' ') "Space" else ch.toString())
            ?: error("no Gboard key for \"$ch\": ${imeNodes().mapNotNull { it.contentDescription?.toString() }}")
        d.shell("input tap ${r.centerX()} ${r.centerY()}")
        d.settle(300)
    }

    companion object {
        const val SHOTS = "/data/local/tmp/text-highlight-qa"
        const val LONG_TAIL = "Line of plain text that fills the screen under the card"
        fun longNote(head: String, lines: Int = 40) = (listOf(head) + (1..lines).map { "$LONG_TAIL $it" }).joinToString("\n")
    }
}
