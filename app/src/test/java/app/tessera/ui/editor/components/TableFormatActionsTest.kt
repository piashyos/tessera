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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import app.tessera.core.text.markdownblocks.CellAlign
import app.tessera.core.text.notedoc.Mark
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class TableFormatActionsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var actions: RichBodyActions? = null
    private var bar by mutableStateOf<TableBarState?>(null)
    private var markdown = ""

    private fun host(): TableOverlayHost {
        fun find(v: View): TableOverlayHost? =
            if (v is TableOverlayHost) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(rule.activity.window.decorView) ?: error("no TableOverlayHost")
    }

    private fun drawn() {
        rule.waitForIdle()
        rule.runOnUiThread { host().viewTreeObserver.dispatchOnPreDraw() }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60))
        rule.waitForIdle()
    }

    private fun show(md: String) {
        markdown = md
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                NoteBody(
                    markdown = md,
                    onMarkdownChange = { markdown = it },
                    onActionsReady = { actions = it },
                    onFormatStateChanged = {},
                    editable = true,
                    onTableBarChanged = { bar = it },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        drawn()
    }

    private fun format() = bar!!.format!!

    private fun md(): String {
        rule.runOnUiThread { host().commitCells(); host().editor.flushPendingEdit() }
        drawn()
        return markdown
    }

    private fun selectionOf(text: String): TextRange =
        rule.onNodeWithText(text).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]

    private val table = "top\n| a | b |\n| --- | --- |\n| hello | 2 |\nbottom"

    @Test fun bold_goes_on_the_selection_and_the_focus_and_the_selection_stay() {
        show(table)
        rule.onNodeWithText("hello").performClick()
        drawn()
        rule.onNodeWithText("hello").performTextInputSelection(TextRange(1, 3))
        drawn()
        format().onToggleMark(Mark.Bold)
        drawn()
        assertTrue(md(), md().contains("| h**el**lo | 2 |"))
        rule.onNodeWithText("hello").assertIsFocused()
        assertEquals(TextRange(1, 3), selectionOf("hello"))
        assertNotNull(bar)
        assertTrue(Mark.Bold in format().active)
    }

    @Test fun bold_with_only_a_caret_goes_on_the_whole_cell() {
        show(table)
        rule.onNodeWithText("hello").performClick()
        drawn()
        rule.onNodeWithText("hello").performTextInputSelection(TextRange(2))
        drawn()
        format().onToggleMark(Mark.Bold)
        drawn()
        assertTrue(md(), md().contains("| **hello** | 2 |"))
        rule.onNodeWithText("hello").assertIsFocused()
    }

    @Test fun in_an_empty_cell_the_button_sets_the_pending_mark_that_the_typed_text_gets() {
        show("top\n| a | b |\n| --- | --- |\n|  | 2 |\nbottom")
        rule.onAllNodes(hasSetTextAction())[2].performClick()
        drawn()
        assertTrue(format().canFormat)
        assertFalse(Mark.Bold in format().active)
        format().onToggleMark(Mark.Bold)
        drawn()
        assertTrue(Mark.Bold in format().active)
        rule.onAllNodes(hasSetTextAction())[2].performTextInput("x")
        drawn()
        assertTrue(md(), md().contains("| **x** | 2 |"))
        assertTrue(Mark.Bold in format().active)
    }

    @Test fun plain_takes_off_the_four_marks_and_keeps_a_link_and_a_code() {
        show("top\n| **a** [l](https://example.com) `c` | b |\n| --- | --- |\n| x | y |\nbottom")
        rule.onNodeWithText("a l c").performClick()
        drawn()
        format().onPlain()
        drawn()
        assertTrue(md(), md().contains("| a [l](https://example.com) `c` | b |"))
    }

    @Test fun align_writes_the_align_key_of_the_note() {
        show(table)
        rule.onNodeWithText("hello").performClick()
        drawn()
        assertEquals(CellAlign.Left, format().align)
        format().onAlign(CellAlign.Center)
        drawn()
        assertTrue(md(), md().contains("<!-- tessera:align=ll,cl -->"))
        assertEquals(CellAlign.Center, format().align)
        rule.onNodeWithText("hello").assertIsFocused()
    }

    @Test fun one_press_is_one_step_of_the_history() {
        show(table)
        rule.onNodeWithText("hello").performClick()
        drawn()
        format().onToggleMark(Mark.Bold)
        drawn()
        assertTrue(md(), md().contains("| **hello** | 2 |"))
        rule.runOnUiThread { actions!!.undo() }
        drawn()
        assertTrue(md(), md().contains("| hello | 2 |"))
        assertFalse(md(), md().contains("**"))
    }

    @Test fun the_text_typed_before_the_press_is_a_step_of_its_own() {
        show(table)
        rule.onNodeWithText("hello").performClick()
        drawn()
        rule.onNodeWithText("hello").performTextInput("!")
        format().onToggleMark(Mark.Bold)
        drawn()
        assertTrue(md(), md().contains("| **hello!** | 2 |"))
        rule.runOnUiThread { actions!!.undo() }
        drawn()
        assertTrue(md(), md().contains("| hello! | 2 |"))
        rule.runOnUiThread { actions!!.undo() }
        drawn()
        assertTrue(md(), md().contains("| hello | 2 |"))
    }

    @Test fun align_of_a_header_cell_is_one_step_of_the_history() {
        show(table)
        rule.onNodeWithText("a").performClick()
        drawn()
        format().onAlign(CellAlign.Center)
        drawn()
        assertTrue(md(), md().contains("<!-- tessera:align=cl,ll -->"))
        rule.runOnUiThread { actions!!.undo() }
        drawn()
        assertFalse(md(), md().contains("align"))
    }

    @Test fun removing_the_row_with_the_focus_leaves_no_format_group_on_the_bar() {
        show(table)
        rule.onNodeWithText("hello").performClick()
        drawn()
        assertNotNull(bar!!.format)
        bar!!.onRemoveRow()
        drawn()
        assertTrue(bar == null || bar!!.format == null)
    }
}
