package app.tessera.ui.editor.screen

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.editor.engine.spans.OBJECT_CHAR
import java.util.concurrent.CopyOnWriteArrayList

/**
 * What the links of the editor send to the system, caught before it leaves the app: every `ACTION_VIEW` start is recorded and blocked (no browser
 * comes up to take the focus). Added with [Instrumentation.addMonitor], removed with [Instrumentation.removeMonitor].
 */
internal class OpenMonitor : Instrumentation.ActivityMonitor() {
    val opened = CopyOnWriteArrayList<String>()

    override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
        if (intent.action != Intent.ACTION_VIEW) return null
        opened += intent.dataString.orEmpty()
        return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
    }
}

/** A finger on the editor of the real app: taps and long presses at a character, the keyboard state. */
internal class LinkFinger(private val app: AppDriver) {

    /** The middle of the character at [offset] on the screen. */
    fun at(e: TesseraEditText, offset: Int): Pair<Float, Float> = app.ui {
        val loc = IntArray(2).also { e.getLocationOnScreen(it) }
        val l = e.layout
        val line = l.getLineForOffset(offset)
        val x = e.totalPaddingLeft - e.scrollX + (l.getPrimaryHorizontal(offset) + l.getPrimaryHorizontal((offset + 1).coerceAtMost(e.length()))) / 2f
        val y = e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2f
        loc[0] + x to loc[1] + y
    }

    /** The middle of the first occurrence of [word] in the editor's text. */
    fun word(e: TesseraEditText, word: String): Pair<Float, Float> {
        val i = app.ui { e.text.toString().indexOf(word) }
        check(i >= 0) { "no \"$word\" in ${app.ui { e.text.toString() }}" }
        return at(e, i + word.length / 2)
    }

    /** The middle of the (first) card's line, across the text width. */
    fun card(e: TesseraEditText, index: Int = 0): Pair<Float, Float> = app.ui {
        val t = e.text.toString()
        var ps = -1
        repeat(index + 1) { ps = t.indexOf(OBJECT_CHAR, ps + 1) }
        check(ps >= 0) { "no card #$index" }
        val loc = IntArray(2).also { e.getLocationOnScreen(it) }
        val l = e.layout
        val line = l.getLineForOffset(ps)
        loc[0] + e.totalPaddingLeft + (e.width - e.totalPaddingLeft - e.totalPaddingRight) / 2f to
            loc[1] + e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2f
    }

    fun tap(p: Pair<Float, Float>) {
        val t = SystemClock.uptimeMillis()
        app.instrumentation.sendPointerSync(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, p.first, p.second, 0))
        app.instrumentation.sendPointerSync(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, p.first, p.second, 0))
        app.instrumentation.waitForIdleSync()
    }

    /** A finger held still for [ms] (the long-press timeout is 400 ms). */
    fun longPress(p: Pair<Float, Float>, ms: Long = 900) {
        val t = SystemClock.uptimeMillis()
        app.instrumentation.sendPointerSync(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, p.first, p.second, 0))
        Thread.sleep(ms)
        app.instrumentation.sendPointerSync(MotionEvent.obtain(t, t + ms, MotionEvent.ACTION_UP, p.first, p.second, 0))
        app.instrumentation.waitForIdleSync()
    }

    fun imeShown(e: TesseraEditText): Boolean = app.ui { ViewCompat.getRootWindowInsets(e)?.isVisible(WindowInsetsCompat.Type.ime()) == true }

    /** A tap after the end of the last line: the editor in focus, the keyboard up, the caret at the end. */
    fun focusEnd(e: TesseraEditText, kb: Gboard) {
        val (x, y) = app.ui {
            val loc = IntArray(2).also { e.getLocationOnScreen(it) }
            val l = e.layout
            val line = l.lineCount - 1
            val x = (e.totalPaddingLeft + l.getLineRight(line) + 40f).coerceAtMost(e.width - 10f)
            val y = e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2f
            loc[0] + x to loc[1] + y
        }
        tap(x to y)
        kb.awaitShown()
        app.ui { e.setSelection(e.length()) }
        app.settle(400)
    }

    fun log(msg: String) = Log.i(TAG, msg)

    /** A shell command as the device runs it (`input text`, `input keyevent`), waited for. */
    fun shell(cmd: String): String {
        val out = android.os.ParcelFileDescriptor.AutoCloseInputStream(app.instrumentation.uiAutomation.executeShellCommand(cmd)).use { it.readBytes().decodeToString() }
        app.instrumentation.waitForIdleSync()
        Thread.sleep(300)
        app.instrumentation.waitForIdleSync()
        return out
    }

    /** Characters as a hardware keyboard sends them to the focused field (ASCII only). */
    fun typeKeys(s: String) = shell("input text " + s.replace(" ", "%s"))

    /** The caret by a finger right before the end of the character at [offset] − 1, i.e. at [offset] (Gboard takes the word there back). */
    fun tapAt(e: TesseraEditText, offset: Int) {
        val p = app.ui {
            val loc = IntArray(2).also { e.getLocationOnScreen(it) }
            val l = e.layout
            val line = l.getLineForOffset(offset)
            loc[0] + e.totalPaddingLeft - e.scrollX + l.getPrimaryHorizontal(offset) - 2f to
                loc[1] + e.totalPaddingTop - e.scrollY + (l.getLineTop(line) + l.getLineBottom(line)) / 2f
        }
        tap(p)
    }

    /** The system's "copied" overlay (bottom left) takes touches and covers menus: waits until it is gone. */
    fun awaitNoClipboardOverlay() {
        val until = SystemClock.uptimeMillis() + 15_000
        Thread.sleep(500)
        while (shell("dumpsys window windows").contains("ClipboardOverlay") && SystemClock.uptimeMillis() < until) Thread.sleep(300)
    }

    companion object { const val TAG = "LinksQa" }
}

/** Monitors [block] for `ACTION_VIEW` starts; the monitor is gone afterwards whatever happens. */
internal inline fun <T> AppDriver.watchingOpens(block: (OpenMonitor) -> T): T {
    val m = OpenMonitor()
    instrumentation.addMonitor(m)
    try { return block(m) } finally { instrumentation.removeMonitor(m) }
}
