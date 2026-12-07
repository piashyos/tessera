package app.tessera.ui.editor.components

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.tessera.core.text.notedoc.Mark
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.editor.engine.tableZones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27])
class TableSelectionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var actions: RichBodyActions? = null
    private var bar by mutableStateOf<TableBarState?>(null)
    private var markdown = ""
    private var downTime = 0L
    private var onBar: ((TableBarState?) -> Unit)? = null

    private val table = "top\n| h0 | h1 | h2 |\n| --- | --- | --- |\n| r1c0 | r1c1 | r1c2 |\n| r2c0 | r2c1 | r2c2 |\n| r3c0 | r3c1 | r3c2 |\nbottom"
    private val secondTable = "q0 | q1 |\n| --- | --- |\n| p0 | p1 |\n| p2 | p3 |"
    private val twoTables = "top\n| h0 | h1 |\n| --- | --- |\n| r1c0 | r1c1 |\n| r2c0 | r2c1 |\nmiddle\n| $secondTable\nbottom"
    private val withEmpties = "top\n| h0 | h1 | h2 |\n| --- | --- | --- |\n| r1c0 |  | r1c2 |\n| r2c0 | r2c1 | r2c2 |\nbottom"
    private val onlyEmpties = "top\n| h0 | h1 | h2 |\n| --- | --- | --- |\n| r1c0 |  |  |\n| r2c0 |  |  |\nbottom"
    private val wide = "top\n| h0 | h1 | h2 | h3 | h4 | h5 |\n| --- | --- | --- | --- | --- | --- |\n| r1c0 | r1c1 | r1c2 | r1c3 | r1c4 | r1c5 |\nbottom"

    private fun host(): TableOverlayHost {
        fun find(v: View): TableOverlayHost? =
            if (v is TableOverlayHost) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(rule.activity.window.decorView) ?: error("no TableOverlayHost")
    }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun drawn() {
        rule.waitForIdle()
        rule.runOnUiThread { host().viewTreeObserver.dispatchOnPreDraw() }
        idle(60)
        rule.waitForIdle()
    }

    private fun show(md: String, editable: Boolean = true) {
        markdown = md
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                NoteBody(
                    markdown = md,
                    onMarkdownChange = { markdown = it },
                    onActionsReady = { actions = it },
                    onFormatStateChanged = {},
                    editable = editable,
                    onTableBarChanged = { bar = it; onBar?.invoke(it) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        drawn()
    }

    private fun md(): String {
        rule.runOnUiThread { host().commitCells(); host().editor.flushPendingEdit() }
        drawn()
        return markdown
    }

    private fun format() = bar!!.format!!

    private fun centerOf(text: String): Offset {
        val b = rule.onNodeWithText(text).fetchSemanticsNode().boundsInWindow
        val origin = IntArray(2).also { host().getLocationInWindow(it) }
        return Offset(b.center.x - origin[0], b.center.y - origin[1])
    }

    private fun send(action: Int, at: Offset) {
        rule.runOnUiThread {
            val e = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, at.x, at.y, 0)
            host().dispatchTouchEvent(e)
            e.recycle()
        }
    }

    private fun down(at: Offset) {
        downTime = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, at)
    }

    private fun move(at: Offset) {
        idle(20)
        send(MotionEvent.ACTION_MOVE, at)
    }

    private fun up(at: Offset) {
        idle(20)
        send(MotionEvent.ACTION_UP, at)
        drawn()
    }

    private fun tap(at: Offset) {
        down(at)
        idle(40)
        up(at)
    }

    private fun longPress(at: Offset) {
        down(at)
        idle(800)
        drawn()
    }

    private fun select(from: String, to: String = from) {
        val a = centerOf(from)
        val b = centerOf(to)
        longPress(a)
        if (to != from) {
            move(Offset((a.x + b.x) / 2, (a.y + b.y) / 2))
            move(b)
            drawn()
        }
        up(b)
    }

    private fun selected(): List<String> =
        rule.onAllNodes(SemanticsMatcher("selected") { it.config.getOrNull(SemanticsProperties.StateDescription) == "Selected" })
            .fetchSemanticsNodes()
            .mapNotNull { it.config.getOrNull(SemanticsProperties.EditableText)?.text }
            .sorted()

    @Test fun a_long_press_on_a_cell_without_focus_starts_the_mode_on_that_cell() {
        show(table)
        longPress(centerOf("r1c1"))
        assertNotNull(bar)
        assertTrue(bar!!.selecting)
        assertEquals(listOf("r1c1"), selected())
        up(centerOf("r1c1"))
        assertTrue(bar!!.selecting)
        assertEquals(listOf("r1c1"), selected())
        rule.onNodeWithText("r1c1").assertIsNotFocused()
    }

    @Test fun the_bar_in_the_mode_has_the_format_group_and_no_focus_is_needed() {
        show(table)
        select("r1c1")
        assertNotNull(bar!!.format)
        assertTrue(bar!!.format!!.canFormat)
    }

    @Test fun a_finger_that_moves_before_the_timeout_starts_no_mode() {
        show(table)
        val at = centerOf("r1c1")
        down(at)
        move(Offset(at.x, at.y + 30))
        idle(800)
        drawn()
        up(Offset(at.x, at.y + 30))
        assertNull(bar)
        assertTrue(selected().isEmpty())
    }

    @Test fun a_cell_with_the_focus_is_not_taken_by_a_long_press() {
        show(table)
        rule.onNodeWithText("r1c1").performClick()
        drawn()
        longPress(centerOf("r1c1"))
        up(centerOf("r1c1"))
        assertNotNull(bar)
        assertFalse(bar!!.selecting)
        assertTrue(selected().isEmpty())
    }

    @Test fun moving_after_the_start_grows_the_rectangle() {
        show(table)
        select("r1c0", "r2c1")
        assertEquals(listOf("r1c0", "r1c1", "r2c0", "r2c1"), selected())
    }

    @Test fun a_second_finger_before_the_timeout_starts_no_mode() {
        show(table)
        val at = centerOf("r1c1")
        down(at)
        rule.runOnUiThread {
            val props = arrayOf(
                MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER },
                MotionEvent.PointerProperties().apply { id = 1; toolType = MotionEvent.TOOL_TYPE_FINGER },
            )
            val coords = arrayOf(
                MotionEvent.PointerCoords().apply { x = at.x; y = at.y },
                MotionEvent.PointerCoords().apply { x = at.x + 30; y = at.y },
            )
            val e = MotionEvent.obtain(
                downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0,
            )
            host().dispatchTouchEvent(e)
            e.recycle()
        }
        idle(800)
        drawn()
        send(MotionEvent.ACTION_UP, at)
        drawn()
        assertFalse(bar?.selecting ?: false)
        assertTrue(selected().isEmpty())
    }

    @Test fun a_long_press_in_the_second_table_moves_the_mode_there() {
        show(twoTables)
        select("r1c0")
        assertEquals(listOf("r1c0"), selected())
        select("p2")
        assertTrue(bar!!.selecting)
        assertEquals(listOf("p2"), selected())
    }

    @Test fun a_read_only_table_has_no_mode() {
        show(table, editable = false)
        longPress(centerOf("r1c1"))
        up(centerOf("r1c1"))
        assertNull(bar)
        assertTrue(selected().isEmpty())
    }

    @Test fun a_tap_in_the_mode_toggles_the_cell_and_gives_it_no_focus() {
        show(table)
        select("r1c0")
        tap(centerOf("r2c0"))
        assertEquals(listOf("r1c0", "r2c0"), selected())
        rule.onNodeWithText("r2c0").assertIsNotFocused()
        tap(centerOf("r1c0"))
        assertEquals(listOf("r2c0"), selected())
        tap(centerOf("r2c0"))
        assertTrue(selected().isEmpty())
        assertNull(bar)
    }

    @Test fun a_tap_outside_the_table_closes_the_mode_and_changes_no_text() {
        show(table)
        val before = md()
        select("r1c0", "r2c1")
        tap(Offset(4f, 4f))
        assertNull(bar)
        assertTrue(selected().isEmpty())
        assertEquals(before, md())
        assertTrue(host().editor.isFocused)
    }

    @Test fun a_tap_on_the_table_beside_its_cells_closes_the_mode() {
        show(twoTables)
        select("r1c0")
        val c = centerOf("r1c1")
        tap(Offset(host().width - 8f, c.y))
        assertNull(bar)
        assertTrue(selected().isEmpty())
    }

    @Test fun a_new_long_press_in_the_mode_replaces_the_rectangle_of_the_same_table() {
        show(table)
        select("r1c0", "r2c1")
        assertEquals(listOf("r1c0", "r1c1", "r2c0", "r2c1"), selected())
        select("r3c2")
        assertEquals(listOf("r3c2"), selected())
        assertTrue(bar!!.selecting)
    }

    @Test fun the_mode_ends_when_the_table_goes_while_the_finger_is_still_down() {
        show(table)
        val at = centerOf("r1c1")
        down(at)
        rule.runOnUiThread { host().editor.let { it.deleteObjectAt(it.tableZones()[0].ps) } }
        drawn()
        idle(800)
        drawn()
        assertFalse(bar?.selecting ?: false)
        assertTrue(selected().isEmpty())
    }

    @Test fun the_bar_does_not_flicker_to_the_table_that_lost_the_focus_when_the_mode_starts_in_another() {
        show(twoTables)
        rule.onNodeWithText("r1c0").performClick()
        drawn()
        val published = ArrayList<Boolean?>()
        onBar = { published += it?.selecting }
        select("p2")
        val fromStart = published.dropWhile { it != true }
        assertTrue("$published", fromStart.isNotEmpty() && fromStart.all { it == true })
    }

    @Test fun the_exit_button_of_the_bar_closes_the_mode_and_changes_no_text() {
        show(table)
        val before = md()
        select("r1c0", "r2c1")
        bar!!.onExitSelection()
        drawn()
        assertNull(bar)
        assertTrue(selected().isEmpty())
        assertEquals(before, md())
    }

    @Test fun a_focus_that_comes_another_way_closes_the_mode() {
        show(table)
        select("r1c0")
        rule.onNodeWithText("r3c2").performClick()
        drawn()
        assertFalse(bar?.selecting ?: false)
        assertTrue(selected().isEmpty())
    }

    @Test fun removing_the_last_row_trims_the_selection() {
        show(table)
        select("r2c0", "r3c1")
        assertEquals(listOf("r2c0", "r2c1", "r3c0", "r3c1"), selected())
        bar!!.onRemoveRow()
        drawn()
        assertEquals(listOf("r2c0", "r2c1"), selected())
        assertTrue(bar!!.selecting)
    }

    @Test fun removing_the_row_of_the_only_selected_cell_closes_the_mode() {
        show(table)
        select("r3c0")
        bar!!.onRemoveRow()
        drawn()
        assertNull(bar)
        assertTrue(selected().isEmpty())
    }

    @Test fun removing_the_last_column_trims_the_selection() {
        show(table)
        select("r1c1", "r2c2")
        bar!!.onRemoveColumn()
        drawn()
        assertEquals(listOf("r1c1", "r2c1"), selected())
        select("r1c1")
        assertEquals(listOf("r1c1"), selected())
        bar!!.onRemoveColumn()
        drawn()
        assertNull(bar)
    }

    @Test fun an_undo_that_removes_the_selected_row_closes_the_mode() {
        show(table)
        select("r3c0")
        bar!!.onAddRow()
        drawn()
        val newRow = centerOf("r3c0")
        val rowHeight = with(rule.density) { 32.dp.toPx() }
        tap(Offset(newRow.x, newRow.y + rowHeight))
        assertEquals(2, rule.onAllNodes(SemanticsMatcher("selected") { it.config.getOrNull(SemanticsProperties.StateDescription) == "Selected" }).fetchSemanticsNodes().size)
        rule.runOnUiThread { actions!!.undo() }
        drawn()
        drawn()
        assertEquals(listOf("r3c0"), selected())
        assertTrue(bar!!.selecting)
        bar!!.onAddRow()
        drawn()
        tap(Offset(newRow.x, newRow.y + rowHeight))
        tap(centerOf("r3c0"))
        assertEquals(1, rule.onAllNodes(SemanticsMatcher("selected") { it.config.getOrNull(SemanticsProperties.StateDescription) == "Selected" }).fetchSemanticsNodes().size)
        rule.runOnUiThread { actions!!.undo() }
        drawn()
        drawn()
        assertTrue(selected().isEmpty())
        assertFalse(bar?.selecting ?: false)
    }

    @Test fun bold_goes_on_the_whole_text_of_every_filled_selected_cell_in_one_step() {
        show(withEmpties)
        select("r1c0", "r2c1")
        assertTrue(format().canFormat)
        assertFalse(Mark.Bold in format().active)
        format().onToggleMark(Mark.Bold)
        drawn()
        val after = md()
        assertTrue(after, after.contains("**r1c0**") && after.contains("**r2c0**") && after.contains("**r2c1**"))
        assertFalse(after, after.contains("**r1c2**") || after.contains("**r2c2**"))
        assertTrue(Mark.Bold in format().active)
        rule.runOnUiThread { actions!!.undo() }
        drawn()
        assertFalse(md(), md().contains("**"))
    }

    @Test fun a_selection_with_the_header_row_is_formatted_and_aligned_in_one_step_each() {
        show(table)
        select("h0", "r1c1")
        assertEquals(listOf("h0", "h1", "r1c0", "r1c1"), selected())
        format().onToggleMark(Mark.Bold)
        drawn()
        val bold = md()
        assertTrue(bold, bold.contains("**h0**") && bold.contains("**h1**") && bold.contains("**r1c0**") && bold.contains("**r1c1**"))
        rule.runOnUiThread { actions!!.undo() }
        drawn()
        assertFalse(md(), md().contains("**"))
        format().onAlign(app.tessera.core.text.markdownblocks.CellAlign.Center)
        drawn()
        assertTrue(md(), md().contains("align=ccl,ccl,lll,lll"))
        rule.runOnUiThread { actions!!.undo() }
        drawn()
        assertFalse(md(), md().contains("align"))
    }

    @Test fun bold_pressed_again_takes_the_mark_off_and_plain_clears_it() {
        show(table)
        select("r1c0", "r1c1")
        format().onToggleMark(Mark.Bold)
        drawn()
        assertTrue(md().contains("**r1c0**") && md().contains("**r1c1**"))
        format().onToggleMark(Mark.Bold)
        drawn()
        assertFalse(md(), md().contains("**"))
        format().onToggleMark(Mark.Italic)
        drawn()
        assertTrue(md(), md().contains("*r1c0*"))
        format().onPlain()
        drawn()
        assertFalse(md(), md().contains("*r1c0*"))
    }

    @Test fun with_only_empty_cells_selected_the_mark_buttons_are_off_and_align_still_works() {
        show(onlyEmpties)
        val first = centerOf("r1c0")
        val colWidth = with(rule.density) { 120.dp.toPx() }
        val from = Offset(first.x + colWidth, first.y)
        val to = Offset(first.x + 2 * colWidth, first.y + with(rule.density) { 32.dp.toPx() })
        longPress(from)
        move(Offset((from.x + to.x) / 2, (from.y + to.y) / 2))
        move(to)
        up(to)
        assertTrue(bar!!.selecting)
        assertFalse(format().canFormat)
        format().onAlign(app.tessera.core.text.markdownblocks.CellAlign.Center)
        drawn()
        assertTrue(md(), md().contains("align=lll,lcc,lcc"))
    }

    @Test fun align_goes_on_every_selected_cell_in_one_step_and_the_button_follows_the_selection() {
        show(table)
        select("r1c0", "r2c0")
        assertEquals(app.tessera.core.text.markdownblocks.CellAlign.Left, format().align)
        format().onAlign(app.tessera.core.text.markdownblocks.CellAlign.Right)
        drawn()
        assertTrue(md(), md().contains("align=lll,rll,rll,lll"))
        assertEquals(app.tessera.core.text.markdownblocks.CellAlign.Right, format().align)
        tap(centerOf("r1c1"))
        assertNull(format().align)
        rule.runOnUiThread { actions!!.undo() }
        drawn()
        assertFalse(md(), md().contains("align"))
    }

    @Test fun a_horizontal_drag_scrolls_the_table_and_starts_no_mode() {
        show(wide)
        val at = centerOf("r1c0")
        val before = rule.onNodeWithText("r1c0").fetchSemanticsNode().boundsInWindow.left
        down(at)
        for (dx in listOf(-15f, -30f, -50f, -80f)) move(Offset(at.x + dx, at.y))
        up(Offset(at.x - 80f, at.y))
        val after = rule.onNodeWithText("r1c0").fetchSemanticsNode().boundsInWindow.left
        assertTrue("$before -> $after", after < before)
        assertNull(bar)
    }

    @Test fun a_tap_on_a_cell_outside_the_mode_focuses_it() {
        show(table)
        tap(centerOf("r1c1"))
        rule.onNodeWithText("r1c1").assertIsFocused()
        assertFalse(bar!!.selecting)
    }

    @Test fun a_long_press_in_another_table_takes_the_focus_of_the_cell_of_the_first() {
        show(twoTables)
        rule.onNodeWithText("r1c0").performClick()
        drawn()
        rule.onNodeWithText("r1c0").assertIsFocused()
        select("p2")
        rule.onNodeWithText("r1c0").assertIsNotFocused()
        assertEquals(listOf("p2"), selected())
        assertTrue(bar!!.selecting)
    }

    @Test fun the_timer_of_a_long_press_dies_with_the_host() {
        show(table)
        val at = centerOf("r1c1")
        val host = host()
        down(at)
        rule.runOnUiThread { (host.parent as ViewGroup).removeView(host) }
        idle(800)
        rule.waitForIdle()
        assertFalse(bar?.selecting ?: false)
    }
}
