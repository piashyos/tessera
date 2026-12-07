package app.tessera.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import android.view.inputmethod.EditorInfo
import androidx.core.view.accessibility.AccessibilityNodeProviderCompat
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.editor.components.TableOverlayHost
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.editor.engine.tableZones
import app.tessera.ui.editor.engine.spans.ObjectSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class TableSelectionScrollTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var heads = 40
    private var tails = 40
    private var closing = ""

    private val md get() = (0 until heads).joinToString("\n") { "head $it" } +
        "\n| Name | Qty | Note |\n| --- | --- | --- |\n| apple | 3 |  |\n| pear | 1 | green |\n| plum | 7 | violet |\n" +
        (0 until tails).joinToString("\n") { "tail $it" } + closing

    private val writes = ArrayList<String>()
    private var phase = "start"
    private var emitted: String? = null

    private class Snap(val scrollY: Int, val tableY: Float, val geometry: String)

    private enum class Exit { DONE, BACK }

    private fun host(): TableOverlayHost {
        fun find(v: View): TableOverlayHost? =
            if (v is TableOverlayHost) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(rule.activity.window.decorView) ?: error("no TableOverlayHost")
    }

    private fun editor(): TesseraEditText = host().editor

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun drawn() {
        rule.waitForIdle()
        rule.runOnUiThread { host().viewTreeObserver.dispatchOnPreDraw() }
        idle(60)
        rule.waitForIdle()
    }

    private fun dispatchInsets(ime: Int, visible: Boolean = ime > 0) = rule.runOnUiThread {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 72))
            .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, ime))
            .setVisible(WindowInsetsCompat.Type.ime(), visible)
            .build()
        val content = rule.activity.findViewById<ViewGroup>(android.R.id.content)
        ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), insets)
    }

    private fun show(classic: Boolean) {
        rule.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(rule.activity.window, false) }
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                NoteEditorScreen(
                    state = NoteEditorState(content = md, isLoading = false),
                    onContentChange = { emitted = it },
                    onAddTag = {},
                    onRemoveTag = {},
                    onTogglePin = {},
                    onBack = {},
                    onDelete = {},
                )
            }
        }
        idle(100)
        drawn()
    }

    private fun watchScroll() {
        editor().setOnScrollChangeListener { _, _, y, _, oldY ->
            val frames = Throwable().stackTrace
                .dropWhile { !(it.className == "android.view.View" && it.methodName == "scrollTo") }
                .map { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
            val cut = frames.indexOfFirst { it.startsWith("ViewRootImpl.") }.let { if (it < 0) frames.size else it + 1 }
            writes += "[$phase] scrollY $oldY -> $y by ${frames.take(cut).joinToString(" < ")}"
        }
    }

    private fun snap(): Snap {
        val e = editor()
        val l = e.layout!!
        val line = l.getLineForOffset(tableStart())
        val room = e.height - e.extendedPaddingTop - e.extendedPaddingBottom
        val geometry = "caret ${e.selectionStart}, line ${l.getLineTop(line)}..${l.getLineBottom(line)}, room $room, content ${l.height}, editor ${e.height}, inset ${e.bottomInset}"
        return Snap(e.scrollY, host().getChildAt(1).translationY, geometry)
    }

    private fun tableStart(): Int {
        val e = editor()
        val span = e.text!!.getSpans(0, e.text!!.length, ObjectSpan::class.java).first()
        return e.text!!.getSpanStart(span)
    }

    private fun prepare(offset: Int, classic: Boolean = false, caretOnTable: Boolean = false, keyboard: Boolean = true, tableTop: Int? = null, caretAt: String? = null) {
        show(classic)
        dispatchInsets(if (keyboard) 800 else 0, visible = keyboard)
        drawn()
        val e = editor()
        val ps = tableStart()
        rule.runOnUiThread { e.requestFocus(); e.setSelection(0) }
        drawn()
        rule.runOnUiThread { e.setSelection(ps) }
        drawn()
        val led = e.scrollY
        if (!caretOnTable) {
            rule.runOnUiThread { e.setSelection(caretAt?.let { e.text!!.indexOf(it) + 1 } ?: 0) }
            drawn()
        }
        val lineTop = e.layout!!.getLineTop(e.layout!!.getLineForOffset(ps))
        val target = (if (tableTop != null) lineTop - tableTop else led + offset).coerceAtLeast(0)
        rule.runOnUiThread { e.scrollTo(0, target) }
        drawn()
        watchScroll()
        val overlay = host().getChildAt(1)
        val visibleBottom = e.height - e.bottomInset
        val cell = rule.onNodeWithText("3").fetchSemanticsNode().boundsInWindow
        val origin = IntArray(2).also { host().getLocationInWindow(it) }
        assertEquals("the note is where the finger left it", target, e.scrollY)
        assertTrue("the table is on the screen above the keyboard: top ${overlay.translationY}, visible bottom $visibleBottom", overlay.translationY > 0 && overlay.translationY < visibleBottom)
        assertTrue("the cell 3 is above the panel: ${cell.bottom - origin[1]} of $visibleBottom", cell.bottom - origin[1] < visibleBottom)
    }

    private fun seedDeferredScroll(offset: Int = 62) = rule.runOnUiThread {
        TextView::class.java.getDeclaredField("mDeferScroll").apply { isAccessible = true }.setInt(editor(), offset)
    }

    private fun layoutPassWithNoRequest() {
        rule.runOnUiThread {
            val e = editor()
            e.layout(e.left, e.top, e.right, e.bottom + 1)
            e.layout(e.left, e.top, e.right, e.bottom - 1)
        }
        drawn()
    }

    private fun point(text: String): Pair<Float, Float> {
        val b = rule.onNodeWithText(text).fetchSemanticsNode().boundsInWindow
        val origin = IntArray(2).also { host().getLocationInWindow(it) }
        return (b.center.x - origin[0]) to (b.center.y - origin[1])
    }

    private fun touch(action: Int, down: Long, at: Pair<Float, Float>) = rule.runOnUiThread {
        val ev = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.first, at.second, 0)
        host().dispatchTouchEvent(ev)
        ev.recycle()
    }

    private fun check(step: String, before: Snap, now: Snap, fails: MutableList<String>) {
        if (now.scrollY != before.scrollY || abs(now.tableY - before.tableY) > 0.5f) {
            fails += "$step: scrollY ${before.scrollY} -> ${now.scrollY}, table on the screen ${before.tableY} -> ${now.tableY} [${now.geometry}]"
        }
    }

    private fun scenario(offset: Int, exit: Exit, heads: Int = 40, tails: Int = 40, keyboard: Boolean = true, tableTop: Int? = null, deferred: Boolean = false) {
        this.heads = heads
        this.tails = tails
        prepare(offset, keyboard = keyboard, tableTop = tableTop)
        if (deferred) seedDeferredScroll()
        val before = snap()
        val fails = ArrayList<String>()
        val at = point("3")
        val down = SystemClock.uptimeMillis()
        phase = "long press"
        touch(MotionEvent.ACTION_DOWN, down, at)
        idle(800)
        drawn()
        if (deferred) layoutPassWithNoRequest()
        rule.onNodeWithContentDescription("Done selecting").assertExists()
        check("1 the mode is on, finger down", before, snap(), fails)
        touch(MotionEvent.ACTION_UP, down, at)
        drawn()
        check("1 the finger is up", before, snap(), fails)
        if (keyboard) {
            phase = "keyboard leaves"
            dispatchInsets(0, visible = false)
            drawn()
            idle(400)
            drawn()
            check("2 the keyboard has left", before, snap(), fails)
        }
        phase = "exit by $exit"
        when (exit) {
            Exit.DONE -> rule.onNodeWithContentDescription("Done selecting").performSemanticsAction(SemanticsActions.OnClick)
            Exit.BACK -> rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        }
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        drawn()
        idle(600)
        drawn()
        check("3 left the mode by $exit", before, snap(), fails)
        val report = "offset $offset, exit $exit, note $heads+$tails, before [${before.geometry}]\n" + fails.joinToString("\n") + "\nwrites:\n" + writes.joinToString("\n")
        assertTrue(report, fails.isEmpty())
    }

    @Test fun table_above_the_place_the_editor_leads_it_to_stays_put_through_the_mode_and_a_Done_exit() = scenario(500, Exit.DONE, 24, 24)

    @Test fun table_above_the_place_the_editor_leads_it_to_stays_put_through_the_mode_and_a_Back_exit() = scenario(500, Exit.BACK, 24, 24)

    @Test fun table_below_the_place_the_editor_leads_it_to_stays_put_through_the_mode_and_a_Done_exit() = scenario(-250, Exit.DONE, 24, 24)

    @Test fun table_below_the_place_the_editor_leads_it_to_stays_put_through_the_mode_and_a_Back_exit() = scenario(-250, Exit.BACK, 24, 24)

    @Test fun table_in_a_short_note_stays_put_through_the_mode_and_a_Done_exit() = scenario(-250, Exit.DONE, 24, 6)

    @Test fun without_the_keyboard_the_mode_does_not_scroll_a_table_above_the_band_and_a_Done_exit_does_not_either() =
        scenario(0, Exit.DONE, 24, 40, keyboard = false, tableTop = 150)

    @Test fun without_the_keyboard_the_mode_does_not_scroll_a_table_above_the_band_and_a_Back_exit_does_not_either() =
        scenario(0, Exit.BACK, 24, 40, keyboard = false, tableTop = 150)

    @Test fun with_the_caret_already_on_the_table_the_mode_does_not_scroll_the_note_while_the_keyboard_is_up() {
        heads = 24
        tails = 24
        prepare(-250, caretOnTable = true)
        val before = snap()
        val fails = ArrayList<String>()
        val at = point("3")
        val down = SystemClock.uptimeMillis()
        phase = "long press"
        touch(MotionEvent.ACTION_DOWN, down, at)
        idle(800)
        drawn()
        rule.onNodeWithContentDescription("Done selecting").assertExists()
        touch(MotionEvent.ACTION_UP, down, at)
        drawn()
        check("1 the finger is up, keyboard still up, caret was on the table", before, snap(), fails)
        val report = fails.joinToString("\n") + "\nwrites:\n" + writes.joinToString("\n")
        assertTrue(report, fails.isEmpty())
    }

    private fun inTheMode(caretAt: String? = null) {
        heads = 24
        tails = 24
        prepare(-250, caretAt = caretAt)
        val at = point("3")
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, down, at)
        idle(800)
        drawn()
        touch(MotionEvent.ACTION_UP, down, at)
        drawn()
        dispatchInsets(0, visible = false)
        drawn()
        idle(400)
        drawn()
        rule.onNodeWithContentDescription("Done selecting").assertExists()
    }

    private fun leaveByDone() {
        rule.onNodeWithContentDescription("Done selecting").performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        drawn()
        idle(600)
        drawn()
    }

    private fun key(code: Int) = rule.runOnUiThread {
        val e = editor()
        val t = SystemClock.uptimeMillis()
        e.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        e.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }

    @Test fun in_the_mode_and_after_it_the_caret_stays_where_it_was() {
        inTheMode("tail 3")
        val caret = editor().text!!.indexOf("tail 3") + 1
        assertEquals("the caret in the mode", caret, editor().selectionStart)
        assertEquals("the caret in the mode, the end", caret, editor().selectionEnd)
        leaveByDone()
        assertEquals("the caret after the mode", caret, editor().selectionStart)
        assertEquals("the caret after the mode, the end", caret, editor().selectionEnd)
    }

    @Test fun after_the_mode_a_key_and_a_paste_write_at_the_caret_and_not_at_the_start_of_the_note() {
        inTheMode("tail 3")
        leaveByDone()
        val e = editor()
        val caret = e.selectionStart
        val before = e.text.toString()
        key(KeyEvent.KEYCODE_A)
        drawn()
        assertEquals("a key writes at the caret", before.substring(0, caret) + "a" + before.substring(caret), e.text.toString())
        assertEquals("the caret is after the letter", caret + 1, e.selectionStart)
        rule.runOnUiThread {
            val clipboard = rule.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("t", "pasted"))
            e.onTextContextMenuItem(android.R.id.paste)
        }
        drawn()
        assertEquals("a paste goes after the letter", "pasted", e.text.toString().substring(caret + 1, caret + 7))
        assertTrue("the start of the note is as it was", e.text.toString().startsWith(before.take(caret)))
    }

    @Test fun after_the_mode_Shift_Ctrl_and_Back_keys_move_neither_the_caret_nor_the_note() {
        inTheMode("tail 3")
        leaveByDone()
        val e = editor()
        val caret = e.selectionStart
        val scroll = e.scrollY
        for (code in listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_ALT_LEFT)) key(code)
        drawn()
        assertEquals("the caret", caret, e.selectionStart)
        assertEquals("the note", scroll, e.scrollY)
    }

    @Test fun after_the_mode_a_tap_in_the_text_puts_the_caret_there_and_a_tap_in_a_cell_focuses_it() {
        inTheMode()
        leaveByDone()
        val e = editor()
        val ps = tableStart()
        val l = e.layout!!
        val line = l.getLineForOffset(0) + 12
        val at = (e.totalPaddingLeft + 40f) to (e.totalPaddingTop + (l.getLineTop(line) + l.getLineBottom(line)) / 2f - e.scrollY)
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, down, at)
        touch(MotionEvent.ACTION_UP, down, at)
        drawn()
        assertTrue("the caret is in the text above the table: ${e.selectionStart} of $ps", e.selectionStart in 0 until ps)
        assertTrue("the editor has the focus", e.isFocused)
        rule.onNodeWithText("3").performSemanticsAction(SemanticsActions.RequestFocus)
        drawn()
        rule.onNodeWithText("3").assertIsFocused()
        assertEquals("the cell's focus puts the caret on the table's paragraph", ps, e.selectionStart)
    }

    @Test fun formatting_the_selected_cells_keeps_the_note_still_and_the_caret_where_it_was() {
        inTheMode()
        val e = editor()
        val before = snap()
        rule.onNodeWithContentDescription("Bold").performClick()
        drawn()
        idle(2000)
        drawn()
        fun cell() = e.tableZones().first().grid.rows[0][1]
        assertEquals("the cell is bold in the table of the note", "**3**", cell())
        assertEquals("the caret stays", 0, e.selectionStart)
        val fails = ArrayList<String>()
        check("the note after a format action", before, snap(), fails)
        assertTrue(fails.joinToString("\n") + "\nwrites:\n" + writes.joinToString("\n"), fails.isEmpty())
        rule.runOnUiThread {
            val t = SystemClock.uptimeMillis()
            e.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Z, 0, KeyEvent.META_CTRL_ON))
        }
        drawn()
        idle(2000)
        drawn()
        assertEquals("the undo took the bold away", "3", cell())
        assertEquals("the caret stays after the undo", 0, e.selectionStart)
        val after = ArrayList<String>()
        check("the note after the undo", before, snap(), after)
        assertTrue(after.joinToString("\n") + "\nwrites:\n" + writes.joinToString("\n"), after.isEmpty())
    }

    private fun selectedTexts(): List<String> =
        rule.onAllNodes(isSelected()).fetchSemanticsNodes().map { n ->
            n.config.getOrNull(SemanticsProperties.EditableText)?.text ?: n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") ?: "?"
        }.filter { it != "?" }.sorted()

    private fun drag(offset: Int, deferred: Boolean = false) {
        heads = 24
        tails = 24
        prepare(offset)
        if (deferred) seedDeferredScroll()
        val from = point("3")
        val to = point("green")
        val down = SystemClock.uptimeMillis()
        phase = "long press"
        touch(MotionEvent.ACTION_DOWN, down, from)
        idle(800)
        drawn()
        if (deferred) layoutPassWithNoRequest()
        phase = "drag"
        for (i in 1..4) {
            touch(MotionEvent.ACTION_MOVE, down, (from.first + (to.first - from.first) * i / 4) to (from.second + (to.second - from.second) * i / 4))
            idle(32)
        }
        drawn()
        val selected = selectedTexts()
        touch(MotionEvent.ACTION_UP, down, to)
        drawn()
        val report = "offset $offset, selected $selected\nwrites:\n" + writes.joinToString("\n")
        assertEquals(report, listOf("", "1", "3", "green"), selected)
    }

    @Test fun a_drag_from_3_to_green_with_the_keyboard_up_selects_the_rectangle_under_the_finger_table_above() = drag(500)

    @Test fun a_deferred_scroll_hanging_from_a_tap_does_not_move_the_note_through_the_mode_and_a_Done_exit() = scenario(500, Exit.DONE, 24, 24, deferred = true)

    @Test fun a_deferred_scroll_hanging_from_a_tap_does_not_move_a_table_below_the_place_the_editor_leads_it_to() = scenario(-250, Exit.DONE, 24, 24, deferred = true)

    @Test fun a_deferred_scroll_hanging_from_a_tap_does_not_move_the_note_through_the_mode_and_a_Back_exit() = scenario(500, Exit.BACK, 24, 24, deferred = true)

    @Test fun a_deferred_scroll_hanging_from_a_tap_does_not_break_the_drag_from_3_to_green() = drag(500, deferred = true)

    @Test fun a_deferred_scroll_hanging_from_a_tap_does_not_break_the_drag_with_the_table_below() = drag(-250, deferred = true)

    @Test fun a_drag_from_3_to_green_with_the_keyboard_up_selects_the_rectangle_under_the_finger_table_below() = drag(-250)

    @Test fun the_classic_bar_does_not_step_while_the_keyboard_leaves_the_mode_on() {
        prepare(250, classic = true)
        val at = point("3")
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, down, at)
        idle(800)
        drawn()
        touch(MotionEvent.ACTION_UP, down, at)
        drawn()
        rule.onNodeWithContentDescription("Done selecting").assertExists()
        fun top() = rule.onNodeWithTag(UiTestTags.EditorBottomBar).fetchSemanticsNode().boundsInWindow.top
        rule.mainClock.autoAdvance = false
        val ime = listOf(800, 600, 300, 100, 40, 0)
        val tops = ArrayList<Float>()
        tops += top()
        for (px in ime.drop(1)) {
            dispatchInsets(px, visible = px > 0)
            rule.runOnUiThread { Snapshot.sendApplyNotifications() }
            rule.mainClock.advanceTimeBy(160)
            tops += top()
        }
        val fails = ArrayList<String>()
        for (i in 1 until tops.size) {
            val moved = tops[i] - tops[i - 1]
            val keyboard = (ime[i - 1] - ime[i]).toFloat()
            if (moved < -1f || moved > keyboard + 1f) fails += "keyboard ${ime[i - 1]} -> ${ime[i]}: top of the bar ${tops[i - 1]} -> ${tops[i]} (moved $moved, the keyboard left $keyboard)"
        }
        val report = "tops $tops for the keyboard $ime\n" + fails.joinToString("\n")
        assertTrue(report, fails.isEmpty())
    }

    private fun modeThenDone(caretAt: String? = null): Int {
        heads = 24
        tails = 24
        closing = "\n- [ ] x"
        prepare(0, keyboard = false, caretAt = caretAt)
        val at = point("3")
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, down, at)
        idle(800)
        drawn()
        touch(MotionEvent.ACTION_UP, down, at)
        drawn()
        rule.onNodeWithContentDescription("Done selecting").performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        drawn()
        idle(600)
        drawn()
        return editor().scrollY
    }

    private fun itemStart() = editor().text!!.indexOf("x", editor().text!!.indexOf("tail 23"))

    @Test fun a_check_box_toggles_after_the_mode_with_the_caret_where_it_was_and_without_a_scroll() {
        val scrollY = modeThenDone()
        var done = false
        rule.runOnUiThread { done = editor().toggleCheckAt(itemStart()) }
        drawn()
        assertTrue("the toggle was done", done)
        assertTrue(editor().markdown(), editor().markdown().endsWith("- [x] x"))
        assertEquals("the caret stays", 0, editor().selectionStart)
        assertEquals("the note stays", scrollY, editor().scrollY)
    }

    @Test fun a_tap_on_a_check_box_after_the_mode_toggles_it_and_the_note_stays_under_the_finger() {
        modeThenDone()
        val e = editor()
        rule.runOnUiThread { e.scrollTo(0, e.layout!!.height) }
        drawn()
        val scrollY = e.scrollY
        val zone = e.checkboxZones().first()
        val at = zone.rect.exactCenterX() to zone.rect.exactCenterY()
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, down, at)
        touch(MotionEvent.ACTION_UP, down, at)
        drawn()
        idle(300)
        drawn()
        assertTrue(e.markdown(), e.markdown().endsWith("- [x] x"))
        assertEquals("the note stays", scrollY, e.scrollY)
    }

    @Test fun a_check_box_toggles_after_the_mode_by_the_accessibility_click() {
        val scrollY = modeThenDone()
        var done = false
        rule.runOnUiThread {
            val delegate = ViewCompat.getAccessibilityDelegate(editor())!!
            val provider = delegate.getAccessibilityNodeProvider(editor()) as AccessibilityNodeProviderCompat
            done = provider.performAction(itemStart(), AccessibilityNodeInfo.ACTION_CLICK, null)
        }
        drawn()
        assertTrue("the click was done", done)
        assertTrue(editor().markdown(), editor().markdown().endsWith("- [x] x"))
        assertEquals("the caret stays", 0, editor().selectionStart)
        assertEquals("the note stays", scrollY, editor().scrollY)
    }

    @Test fun an_image_that_comes_after_the_mode_goes_after_the_paragraph_of_the_caret_as_before() {
        modeThenDone("tail 3")
        rule.runOnUiThread { editor().insertImage("pic1") }
        drawn()
        val md = editor().markdown()
        val at = md.indexOf("tessera-img://pic1")
        assertTrue(md, at > md.indexOf("tail 3") && at < md.indexOf("tail 4"))
    }

    @Test fun text_from_the_ime_after_the_mode_goes_to_the_caret_and_not_to_the_start_of_the_note() {
        modeThenDone("tail 3")
        val e = editor()
        val caret = e.selectionStart
        val before = e.text.toString()
        rule.runOnUiThread {
            val ic = e.onCreateInputConnection(EditorInfo())!!
            ic.commitText("x", 1)
            ic.setComposingText("y", 1)
        }
        drawn()
        assertEquals(before.substring(0, caret) + "xy" + before.substring(caret), e.text.toString())
    }

    private fun heldInTheMode(): Int {
        heads = 24
        tails = 24
        prepare(500)
        val at = point("3")
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, down, at)
        idle(800)
        drawn()
        touch(MotionEvent.ACTION_UP, down, at)
        drawn()
        return editor().scrollY
    }

    private fun deferredOffset(): Int = TextView::class.java.getDeclaredField("mDeferScroll").apply { isAccessible = true }.getInt(editor())

    @Test fun a_layout_pass_under_the_hold_spends_the_deferred_offset_instead_of_keeping_it_for_later() {
        val scrollY = heldInTheMode()
        seedDeferredScroll()
        layoutPassWithNoRequest()
        assertEquals("the offset is spent", -1, deferredOffset())
        assertEquals("the note stays", scrollY, editor().scrollY)
        leaveByDone()
        key(KeyEvent.KEYCODE_SHIFT_LEFT)
        layoutPassWithNoRequest()
        drawn()
        assertEquals("nothing is left for the next pass", scrollY, editor().scrollY)
    }

    @Test fun the_layout_of_the_exit_from_the_mode_is_under_the_hold_too() {
        val scrollY = heldInTheMode()
        seedDeferredScroll()
        rule.onNodeWithContentDescription("Done selecting").performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        layoutPassWithNoRequest()
        drawn()
        idle(600)
        layoutPassWithNoRequest()
        drawn()
        assertEquals("the note stays through the exit", scrollY, editor().scrollY)
        assertEquals("the offset is spent", -1, deferredOffset())
    }

    @Test fun after_the_hold_is_lifted_without_a_move_of_the_user_the_first_frame_does_not_take_the_note_to_the_caret() {
        val scrollY = heldInTheMode()
        leaveByDone()
        assertEquals("the note stays after the exit", scrollY, editor().scrollY)
        key(KeyEvent.KEYCODE_SHIFT_LEFT)
        drawn()
        idle(300)
        drawn()
        assertEquals("the first frames after the lift keep the note", scrollY, editor().scrollY)
        assertTrue("the caret is off the screen: ${editor().selectionStart}", editor().layout!!.getLineTop(editor().layout!!.getLineForOffset(editor().selectionStart)) < scrollY)
    }

    private fun keyViaHost(code: Int, meta: Int = 0) = rule.runOnUiThread {
        val t = SystemClock.uptimeMillis()
        host().dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta))
        host().dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta))
    }

    private fun lineVisible(offset: Int): Boolean {
        val e = editor()
        val l = e.layout!!
        val line = l.getLineForOffset(offset)
        val room = e.height - e.extendedPaddingTop - e.extendedPaddingBottom
        return l.getLineTop(line) >= e.scrollY && l.getLineBottom(line) <= e.scrollY + room
    }

    private fun caretBelowThenMode(): Int {
        heads = 24
        tails = 24
        prepare(500, caretAt = "tail 20")
        val caret = editor().selectionStart
        assertTrue("the caret is below the screen: $caret", !lineVisible(caret))
        val at = point("3")
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, down, at)
        idle(800)
        drawn()
        touch(MotionEvent.ACTION_UP, down, at)
        drawn()
        rule.onNodeWithContentDescription("Done selecting").assertExists()
        return caret
    }

    @Test fun a_letter_in_the_mode_closes_it_and_goes_to_the_caret_that_is_then_on_the_screen() {
        val caret = caretBelowThenMode()
        keyViaHost(KeyEvent.KEYCODE_A)
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        drawn()
        idle(300)
        drawn()
        rule.onNodeWithContentDescription("Done selecting").assertDoesNotExist()
        val e = editor()
        assertEquals("the letter is at the caret", "a", e.text.toString().substring(caret, caret + 1))
        assertTrue("the caret line is on the screen: scrollY ${e.scrollY}", lineVisible(e.selectionStart))
    }

    @Test fun enter_in_the_mode_closes_it_and_breaks_the_line_at_the_caret_that_is_then_on_the_screen() {
        val caret = caretBelowThenMode()
        val before = editor().text.toString()
        keyViaHost(KeyEvent.KEYCODE_ENTER)
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        drawn()
        idle(300)
        drawn()
        rule.onNodeWithContentDescription("Done selecting").assertDoesNotExist()
        val e = editor()
        assertEquals("a line was broken at the caret", before.length + 1, e.text.toString().length)
        assertTrue("the caret is after the caret of before", e.selectionStart > caret)
        assertTrue("the caret line is on the screen: scrollY ${e.scrollY}", lineVisible(e.selectionStart))
    }

    @Test fun shift_and_undo_in_the_mode_keep_it_and_the_note_still() {
        caretBelowThenMode()
        val scrollY = editor().scrollY
        keyViaHost(KeyEvent.KEYCODE_SHIFT_LEFT)
        keyViaHost(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON)
        keyViaHost(KeyEvent.KEYCODE_BACK)
        keyViaHost(KeyEvent.KEYCODE_ESCAPE)
        drawn()
        rule.onNodeWithContentDescription("Done selecting").assertExists()
        assertEquals("the note stays", scrollY, editor().scrollY)
    }

    @Test fun after_the_mode_a_commit_from_the_ime_shows_the_caret_that_was_above_the_screen() {
        val scrollY = heldInTheMode()
        val caret = editor().selectionStart
        assertTrue("the caret is above the screen: $caret at scrollY $scrollY", !lineVisible(caret))
        leaveByDone()
        rule.runOnUiThread { editor().onCreateInputConnection(EditorInfo())!!.commitText("x", 1) }
        drawn()
        idle(300)
        drawn()
        assertTrue("the caret line is on the screen: scrollY ${editor().scrollY}", lineVisible(editor().selectionStart))
    }

    @Test fun after_the_mode_a_key_shows_the_caret_that_was_above_the_screen() {
        val scrollY = heldInTheMode()
        assertTrue("the caret is above the screen", !lineVisible(editor().selectionStart))
        leaveByDone()
        key(KeyEvent.KEYCODE_A)
        drawn()
        idle(300)
        drawn()
        assertTrue("the caret line is on the screen: scrollY ${editor().scrollY} from $scrollY", lineVisible(editor().selectionStart))
    }

    @Test fun after_the_mode_a_tap_on_a_cell_brings_the_paragraph_of_the_table_onto_the_screen() {
        heldInTheMode()
        leaveByDone()
        rule.runOnUiThread { editor().scrollTo(0, editor().layout!!.height) }
        drawn()
        assertTrue("the table is off the screen", !lineVisible(tableStart()))
        rule.onNodeWithText("3").performSemanticsAction(SemanticsActions.RequestFocus)
        drawn()
        idle(300)
        drawn()
        assertTrue("the table paragraph is on the screen: scrollY ${editor().scrollY}", lineVisible(tableStart()))
    }

    private fun imeInTheMode(send: (android.view.inputmethod.InputConnection) -> Unit, expect: String) {
        val caret = caretBelowThenMode()
        rule.runOnUiThread { send(editor().onCreateInputConnection(EditorInfo())!!) }
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        drawn()
        idle(300)
        drawn()
        rule.onNodeWithContentDescription("Done selecting").assertDoesNotExist()
        val e = editor()
        assertEquals("the text is at the caret", expect, e.text.toString().substring(caret, caret + expect.length))
        assertTrue("the caret line is on the screen: scrollY ${e.scrollY}", lineVisible(e.selectionStart))
    }

    @Test fun a_commit_from_the_ime_in_the_mode_closes_it_and_goes_to_the_caret_that_is_then_on_the_screen() =
        imeInTheMode({ it.commitText("x", 1) }, "x")

    @Test fun a_composing_text_from_the_ime_in_the_mode_closes_it_and_goes_to_the_caret_that_is_then_on_the_screen() =
        imeInTheMode({ it.setComposingText("y", 1) }, "y")
}
