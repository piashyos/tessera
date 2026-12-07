package app.tessera.ui.editor.components

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.editor.engine.tableZones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The table overlay in `NoteBody` (phase 2 spec §4, variant A): it shows the note's table, commits an edit as one step, is inactive for a viewer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteBodyTableTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val md = "top\n| a | b |\n| --- | --- |\n| 1 | 2 |\nbottom"
    private var markdown by mutableStateOf(md)
    private var shown by mutableStateOf(true)
    private var editable by mutableStateOf(true)
    private val emitted = mutableListOf<String>()
    private var actions: RichBodyActions? = null
    private val bars = mutableListOf<TableBarState?>()

    private fun setContent() = rule.setContent {
        TesseraTheme(darkTheme = false, dynamicColor = false) {
            if (shown) {
                NoteBody(
                    markdown = markdown,
                    onMarkdownChange = { emitted += it },
                    onActionsReady = { actions = it },
                    onFormatStateChanged = {},
                    editable = editable,
                    onTableBarChanged = { bars += it },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    private fun host(): TableOverlayHost {
        fun find(v: View): TableOverlayHost? =
            if (v is TableOverlayHost) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(rule.activity.window.decorView) ?: error("no TableOverlayHost")
    }

    private fun editor(): TesseraEditText = host().editor

    private fun pass(ms: Long) {
        rule.runOnUiThread { editor().emitExecutor = java.util.concurrent.Executor { it.run() } }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        rule.waitForIdle()
    }

    @Test fun a_table_gets_an_overlay_that_shows_its_cells() {
        setContent()
        rule.waitForIdle()
        assertEquals("the editor and one overlay", 2, host().childCount)
        rule.onNodeWithText("a").assertExists()
        rule.onNodeWithText("2").assertExists()
    }

    @Test fun opening_and_closing_a_note_with_a_table_emits_nothing() {
        setContent()
        rule.waitForIdle()
        pass(1000)
        shown = false
        rule.waitForIdle()
        assertTrue("nothing is emitted: $emitted", emitted.isEmpty())
    }

    @Test fun a_cell_edit_is_committed_after_the_pause_as_one_step() {
        setContent()
        rule.waitForIdle()
        rule.onNodeWithText("1").performTextReplacement("one")
        rule.waitForIdle()
        assertTrue("not committed at once", editor().markdown().contains("| 1 |"))
        pass(500)
        assertTrue(editor().markdown().contains("| one |"))
        pass(400)
        assertEquals(1, emitted.size)
        rule.runOnUiThread { actions!!.undo() }
        assertTrue("one undo gives the cell back", editor().markdown().contains("| 1 |"))
    }

    @Test fun an_edit_that_waits_is_committed_when_the_note_is_left() {
        setContent()
        rule.waitForIdle()
        rule.onNodeWithText("1").performTextReplacement("kept")
        rule.waitForIdle()
        shown = false
        rule.waitForIdle()
        assertTrue("the edit is in the emitted note: $emitted", emitted.lastOrNull()?.contains("| kept |") == true)
    }

    @Test fun a_viewer_sees_the_table_and_cannot_edit_it() {
        editable = false
        setContent()
        rule.waitForIdle()
        rule.onNodeWithText("a").assertIsNotEnabled()
        assertTrue(bars.all { it == null })
    }

    @Test fun the_span_reserves_the_height_the_overlay_measured() {
        setContent()
        rule.waitForIdle()
        val overlay = host().getChildAt(1)
        assertTrue("the overlay has a height", overlay.height > 0)
        assertEquals("the span reserves it", overlay.height, editor().tableZones().single().rect.height())
    }

    private fun reservedHeights(): List<Int> {
        val t = editor().text!!
        return t.getSpans(0, t.length, app.tessera.ui.editor.engine.spans.ObjectSpan::class.java)
            .filter { it.block is app.tessera.core.text.notedoc.NoteBlock.Table }
            .sortedBy { t.getSpanStart(it) }
            .map { it.tableHeightPx }
    }

    @Test fun each_span_reserves_the_height_of_its_own_table_when_new_overlays_come_in_one_pass() {
        setContent()
        rule.waitForIdle()
        val disagreements = mutableListOf<String>()
        val probe = android.view.ViewTreeObserver.OnPreDrawListener {
            val reserved = reservedHeights()
            for (i in reserved.indices) {
                val o = host().getChildAt(i + 1) ?: continue
                if (o.height > 0 && o.height != reserved[i]) disagreements += "table $i: overlay ${o.height}, span ${reserved[i]}"
            }
            true
        }
        rule.runOnUiThread { host().viewTreeObserver.addOnPreDrawListener(probe) }
        markdown = "$md\nmid\n| c | d |\n| --- | --- |\n| 3 | 4 |\n| 5 | 6 |\n| 7 | 8 |\nlast\n| e |\n| --- |\n| 9 |\nbottom"
        drawn()
        pass(1000)
        rule.runOnUiThread { host().viewTreeObserver.removeOnPreDrawListener(probe) }
        assertEquals(3, editor().tableZones().size)
        assertEquals("three overlays and the editor", 4, host().childCount)
        assertEquals("no frame shows a span of another height than its overlay: $disagreements", emptyList<String>(), disagreements)
        assertEquals((1..3).map { host().getChildAt(it).height }, reservedHeights())
    }

    @Test fun a_table_that_arrives_from_outside_gets_its_overlay_without_a_touch_or_a_manual_pass() {
        markdown = "plain"
        setContent()
        rule.waitForIdle()
        assertEquals("only the editor", 1, host().childCount)
        markdown = md
        rule.waitForIdle()
        pass(1500)
        assertEquals("the editor and the overlay of the table that came", 2, host().childCount)
    }

    @Test fun the_insert_action_adds_a_table() {
        markdown = "one"
        setContent()
        rule.waitForIdle()
        rule.runOnUiThread { actions!!.insertTable() }
        rule.waitForIdle()
        rule.runOnUiThread { host().viewTreeObserver.dispatchOnPreDraw() } // Robolectric draws on its own schedule: this is the pass the window would make
        rule.waitForIdle()
        assertEquals("the editor and one overlay", 2, host().childCount)
        assertFalse(editor().markdown() == "one")
    }

    private fun drawn() {
        rule.waitForIdle()
        rule.runOnUiThread { host().viewTreeObserver.dispatchOnPreDraw() } // Robolectric draws on its own schedule: this is the pass the window would make
        rule.waitForIdle()
    }

    @Test fun flushing_commits_a_cell_edit_that_waits_and_it_goes_out() { // the Back path: the screen flushes the editor
        setContent()
        rule.waitForIdle()
        rule.onNodeWithText("1").performTextReplacement("back")
        rule.waitForIdle()
        rule.runOnUiThread { actions!!.flushPendingEdit() }
        assertTrue("the edit is emitted at once: $emitted", emitted.lastOrNull()?.contains("| back |") == true)
    }

    @Test fun on_stop_commits_a_cell_edit_that_waits_and_it_goes_out() {
        setContent()
        rule.waitForIdle()
        rule.onNodeWithText("1").performTextReplacement("stopped")
        rule.waitForIdle()
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED) // ON_STOP
        rule.waitForIdle()
        assertTrue("the edit is emitted: $emitted", emitted.lastOrNull()?.contains("| stopped |") == true)
    }

    @Test fun a_value_from_outside_does_not_swallow_a_cell_edit_that_waits() {
        setContent()
        rule.waitForIdle()
        rule.onNodeWithText("1").performTextReplacement("mine")
        rule.waitForIdle()
        markdown = "$md\nby a collaborator" // a new value before the pause is over
        drawn()
        pass(1000)
        assertTrue("the edit is in the document", editor().markdown().contains("| mine |"))
        assertTrue("and goes out: $emitted", emitted.lastOrNull()?.contains("| mine |") == true)
    }

    @Test fun a_table_inserted_above_does_not_move_the_focused_cell_to_another_table() {
        val first = "| w1 | w2 |\n| --- | --- |\n| a | b |\n"
        val rest = "| x1 | x2 |\n| --- | --- |\n| c | d |\nmid\n| y1 | y2 |\n| --- | --- |\n| e | f |\nend"
        markdown = "top\n$rest"
        setContent()
        drawn()
        rule.onNodeWithText("y1").performClick()
        rule.waitForIdle()
        markdown = "top\n$first$rest" // a collaborator inserted a table above the focused one
        drawn()
        rule.onNode(isFocused()).performTextInput("Z")
        rule.waitForIdle()
        pass(600)
        val md = editor().markdown()
        assertTrue("the text went to the table it was typed into (now the third): $md", md.contains("y1Z") || md.contains("Zy1"))
        assertFalse("not into the first ones", md.substringBefore("| y1").contains("Z"))
    }

    private var bar by mutableStateOf<TableBarState?>(null)
    private var fstate by mutableStateOf<app.tessera.ui.editor.engine.FormatState?>(null)

    @Test fun a_tap_past_the_text_puts_the_caret_at_the_end_also_when_the_screen_shows_the_table_bar() {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                    NoteBody(
                        markdown = md, onMarkdownChange = { emitted += it }, onActionsReady = { actions = it }, onFormatStateChanged = { fstate = it },
                        editable = true, onTableBarChanged = { bar = it }, modifier = Modifier.weight(1f),
                    )
                    // what the screen does: the table bar replaces the format bar while a cell has the focus
                    if (bar != null) androidx.compose.material3.Text("table bar ${bar!!.canRemoveRow}") else androidx.compose.material3.Text("format bar ${fstate?.canUndo}")
                }
            }
        }
        drawn()
        rule.onNodeWithText("1").performClick()
        drawn()
        rule.onNodeWithText("table bar true").assertExists()
        rule.onNode(isFocused()).performTextInput("X")
        rule.waitForIdle()
        pass(600)
        assertTrue("the letter went to the end of the cell: ${editor().markdown()}", editor().markdown().contains("| 1X |"))
    }

    private fun overlay(i: Int = 1) = host().getChildAt(i)

    @Test fun a_table_taller_than_the_note_area_is_not_cut_to_it_and_the_span_reserves_all_of_it() {
        val rows = (1..14).joinToString("\n") { "| a$it | b$it |" }
        markdown = "top\n| h1 | h2 |\n| --- | --- |\n$rows\nbottom"
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                NoteBody(markdown = markdown, onMarkdownChange = {}, onActionsReady = {}, onFormatStateChanged = {}, editable = true, modifier = Modifier.height(200.dp))
            }
        }
        drawn()
        drawn()
        val area = host().height
        assertTrue("the overlay is higher than the area it is in (${overlay().height} > $area)", overlay().height > area)
        assertEquals("the span reserves what the overlay is", overlay().height, editor().tableZones().single().rect.height())
    }

    @Test fun a_table_that_scrolled_above_the_area_is_clipped_to_it() {
        val rows = (1..14).joinToString("\n") { "| a$it | b$it |" }
        markdown = "top\n| h1 | h2 |\n| --- | --- |\n$rows\n" + (1..30).joinToString("\n") { "line $it" }
        setContent()
        drawn()
        rule.runOnUiThread { editor().scrollTo(0, 150) }
        drawn()
        val clip = overlay().clipBounds
        assertTrue("the part above the area is not drawn: $clip", clip != null && clip.top > 0 && clip.bottom > clip.top)
        rule.runOnUiThread { editor().scrollTo(0, 100000) }
        drawn()
        assertTrue("a table that is wholly above the area is not drawn at all", overlay().clipBounds?.isEmpty == true)
    }

    @Test fun the_table_bar_comes_back_at_every_focus_after_structure_edits_and_undos() {
        setContent()
        drawn()
        repeat(6) { round ->
            rule.onNodeWithText("1").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus) // a tap would bring the text magnifier, which Robolectric cannot show
            drawn()
            assertTrue("round $round: the bar is there while a cell has the focus", bars.lastOrNull() != null)
            bars.last()!!.onAddRow()
            rule.runOnUiThread { editor().requestFocus() } // a tap in the text
            drawn()
            pass(50)
            assertTrue("round $round: no bar once the focus is in the text", bars.last() == null)
            rule.runOnUiThread { actions!!.undo() }
            drawn()
        }
    }

    @Test fun the_editor_shows_no_handle_of_its_own_while_a_cell_has_the_focus() {
        setContent()
        drawn()
        rule.onNodeWithText("1").performClick()
        drawn()
        assertTrue(editor().handlesHidden)
        rule.runOnUiThread { editor().requestFocus() }
        drawn()
        pass(50)
        assertFalse(editor().handlesHidden)
    }

    @Test fun a_table_on_the_first_layout_of_a_short_note_has_its_height_and_its_cells() {
        markdown = "Title\n| a | b |\n| --- | --- |\n| 1 | 2 |\nafter"
        setContent()
        rule.runOnUiThread { host().viewTreeObserver.dispatchOnPreDraw() } // one pass of the window, no frame after it
        assertTrue("the overlay is measured in the pass that added it (${overlay().height})", overlay().height > 0)
        assertEquals(overlay().height, editor().tableZones().single().rect.height())
        rule.onNodeWithText("a").assertExists()
    }
}
