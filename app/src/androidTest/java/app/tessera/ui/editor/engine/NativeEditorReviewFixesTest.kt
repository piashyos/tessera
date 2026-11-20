package app.tessera.ui.editor.engine

import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.filters.SdkSuppress
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The editor fixes of the 2026-11 review, on the device: what Robolectric answers differently (arrow keys move by the real
 * `Layout`, Shift+arrows build a backward selection, API 33 IME calls exist) is played here the way a keyboard plays it.
 */
class NativeEditorReviewFixesTest {

    private fun DeviceEditor.key(code: Int, meta: Int = 0) {
        ui {
            val t = SystemClock.uptimeMillis()
            view.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta))
            view.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta))
        }
        idle()
    }

    private fun DeviceEditor.sel() = ui { view.selectionStart to view.selectionEnd }

    @Test
    fun leftFromAnEmptyLastItemGoesToTheLineAboveAndRightComesBack() = DeviceEditor("- a", focus = true).use { e ->
        e.caret(1)
        e.ime { commitText("\n", 1) }
        assertEquals("- a\n- ", e.md())
        val end = e.text().length
        assertEquals(end to end, e.sel())
        e.key(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals("Left leaves the empty item for the end of \"a\"", 1 to 1, e.sel())
        e.key(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("Right comes back into the empty item", end to end, e.sel())
        e.key(KeyEvent.KEYCODE_DPAD_LEFT)
        e.key(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals("a second Left goes on inside \"a\"", 0 to 0, e.sel())
    }

    @Test
    fun aBackwardSelectionIsDeletedWhole() = DeviceEditor("hello world", focus = true).use { e ->
        e.caret(11)
        e.select(11, 6) // what Shift+Left x5 leaves: Selection.extendLeft moves only the end, the start stays after "world"
        e.key(KeyEvent.KEYCODE_DEL)
        assertEquals("hello ", e.md())
        assertEquals(6 to 6, e.sel())
    }

    @Test
    fun aBackwardSelectionTakesBold() = DeviceEditor("hello world", focus = true).use { e ->
        e.caret(11)
        e.select(11, 6)
        e.ui { e.view.toggleMark(app.tessera.core.text.notedoc.Mark.Bold) }
        e.idle()
        assertEquals("hello **world**", e.md())
    }

    @Test
    fun typingAndComposingRightBeforeADividerStayOnOneLine() = DeviceEditor("a\n---\nb", focus = true).use { e ->
        e.caret(2)
        e.ime { commitText("1", 1); commitText("2", 1) }
        e.ime { setComposingText("w", 1); setComposingText("wo", 1); finishComposingText() }
        assertEquals("a\n12wo\n---\nb", e.md())
        assertEquals(6 to 6, e.sel())
    }

    @Test
    fun boldToggledInsideAComposingWordIsForWhatIsTypedNext() = DeviceEditor("x", focus = true).use { e ->
        e.caret(1)
        e.ime { commitText(" ", 1); setComposingText("teh", 1) }
        e.ui { e.view.toggleMark(app.tessera.core.text.notedoc.Mark.Bold) }
        e.ime { commitText("the", 1); commitText(" ", 1); commitText("a", 1) }
        assertEquals("x the **a**", e.md())
    }

    @SdkSuppress(minSdkVersion = 33)
    @Test
    fun theApi33CommitTextAndCodePointBackspaceFollowTheRules() = DeviceEditor("# t\n- b", focus = true).use { e ->
        e.caret(e.at("b"))
        e.ime { deleteSurroundingTextInCodePoints(1, 0) }
        assertEquals("the item becomes Body, it does not merge into the heading", "# t\nb", e.md())
        e.caret(1)
        e.ime { commitText("\n", 1, null) }
        assertEquals("Enter after a heading starts a Body line", "# t\n\nb", e.md())
    }

    @Test
    fun aLongPressOnTheLineOfAnEmptyLastItemLeavesTheCaretOnIt() = DeviceEditor("- a\n- ", focus = true).use { e ->
        val end = e.text().length
        e.caret(end)
        val (x, y) = e.ui {
            val l = e.view.layout
            val loc = IntArray(2).also { e.view.getLocationOnScreen(it) }
            val line = l.lineCount - 1
            (loc[0] + e.view.totalPaddingLeft + 4f) to (loc[1] + e.view.totalPaddingTop + (l.getLineTop(line) + l.getLineBottom(line)) / 2f)
        }
        val t = SystemClock.uptimeMillis()
        val auto = e.instrumentation.uiAutomation
        auto.injectInputEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0), true)
        Thread.sleep(android.view.ViewConfiguration.getLongPressTimeout() + 300L)
        auto.injectInputEvent(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0), true)
        e.idle()
        assertEquals("the caret stays in the empty item", end to end, e.sel())
        e.ui { e.view.dismissTextMenu() }
    }
}
