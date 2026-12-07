package app.tessera.ui.editor.components

import app.tessera.core.text.notedoc.parseInline
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import app.tessera.core.text.markdownblocks.CellAlign
import app.tessera.core.text.markdownblocks.TableGrid
import app.tessera.core.text.notedoc.Mark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TableCellFormatCellTest {
    @get:Rule val composeRule = createComposeRule()

    private val states = mutableMapOf<Pair<Int, Int>, TableCellState>()
    private var grid by mutableStateOf(TableGrid(listOf("H1", "H2"), listOf(listOf("a", "b"))))

    private fun show(g: TableGrid) {
        grid = g
        states.clear()
        composeRule.setContent {
            CompositionLocalProvider(LocalTableCellRegistry provides { r, c, s, focused -> if (focused) states[r to c] = s }) {
                TableBlockEditor(grid = grid, onGridChange = { grid = it })
            }
        }
        composeRule.waitForIdle()
    }

    private fun field(i: Int) = composeRule.onAllNodes(hasSetTextAction())[i]

    private fun layoutOf(i: Int): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        val node = field(i).fetchSemanticsNode()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.single()
    }

    @Test fun `a cell draws the marks and the alignment`() {
        show(
            TableGrid(
                listOf("**b**", "x"),
                listOf(listOf("*i* <u>u</u> ~~s~~ `c` [l](https://example.com)", "y")),
                aligns = listOf(listOf(CellAlign.Center, CellAlign.Left), listOf(CellAlign.Right, CellAlign.Left)),
            ),
        )
        val header = layoutOf(0)
        assertEquals("b", header.layoutInput.text.text)
        assertEquals(TextAlign.Center, header.layoutInput.style.textAlign)
        assertEquals(FontWeight.Bold, header.layoutInput.text.spanStyles.single().item.fontWeight)
        val body = layoutOf(2)
        assertEquals(TextAlign.Right, body.layoutInput.style.textAlign)
        val text = body.layoutInput.text
        assertEquals("i u s c l", text.text)
        val styles = text.spanStyles.associate { text.text.substring(it.start, it.end) to it.item }
        assertEquals(FontStyle.Italic, styles.getValue("i").fontStyle)
        assertEquals(TextDecoration.Underline, styles.getValue("u").textDecoration)
        assertEquals(TextDecoration.LineThrough, styles.getValue("s").textDecoration)
        assertTrue(styles.getValue("c").fontFamily != null)
        assertTrue(styles.getValue("l").textDecoration == TextDecoration.Underline)
        assertTrue(styles.getValue("l").color != androidx.compose.ui.graphics.Color.Unspecified)
        assertEquals(TextAlign.Left, layoutOf(1).layoutInput.style.textAlign)
    }

    @Test fun `a cell without alignment is left`() {
        show(TableGrid(listOf("A"), listOf(listOf("1"))))
        assertEquals(TextAlign.Left, layoutOf(0).layoutInput.style.textAlign)
    }

    private fun typeAt(cell: Int, at: Int?, text: String) {
        field(cell).performClick()
        if (at != null) field(cell).performTextInputSelection(TextRange(at))
        field(cell).performTextInput(text)
        composeRule.waitForIdle()
    }

    @Test fun `typing at the end of a bold word stays bold`() {
        show(TableGrid(listOf("**hello**"), listOf(listOf("x"))))
        typeAt(0, null, "!")
        assertEquals("**hello!**", grid.headers[0])
    }

    @Test fun `typing inside a bold word stays bold`() {
        show(TableGrid(listOf("**hello**"), listOf(listOf("x"))))
        typeAt(0, 2, "Z")
        assertEquals("**heZllo**", grid.headers[0])
    }

    @Test fun `typing at the start of a bold word is not bold`() {
        show(TableGrid(listOf("**hello**"), listOf(listOf("x"))))
        typeAt(0, 0, "Z")
        assertEquals("Z**hello**", grid.headers[0])
    }

    @Test fun `typing right after a link does not extend it`() {
        show(TableGrid(listOf("[ab](https://example.com)"), listOf(listOf("x"))))
        typeAt(0, null, "Z")
        assertEquals("[ab](https://example.com)Z", grid.headers[0])
    }

    @Test fun `a space inside a bold phrase does not break the bold`() {
        show(TableGrid(listOf("**hello**"), listOf(listOf("x"))))
        typeAt(0, null, " ")
        field(0).performTextInput("world")
        composeRule.waitForIdle()
        assertEquals("**hello world**", grid.headers[0])
    }

    @Test fun `a change of the string from outside rebuilds the cell`() {
        show(TableGrid(listOf("plain"), listOf(listOf("x"))))
        field(0).performClick()
        composeRule.runOnIdle { grid = grid.setHeader(0, "*it* ok") }
        composeRule.waitForIdle()
        val inline = states.getValue(0 to 0).inline
        assertEquals("it ok", inline.text)
        assertEquals(listOf(Mark.Italic), inline.marks.map { it.mark })
        assertEquals("it ok", layoutOf(0).layoutInput.text.text)
    }

    @Test fun `the own edit does not rebuild the cell`() {
        show(TableGrid(listOf("**hello**"), listOf(listOf("x"))))
        typeAt(0, null, " ")
        val before = states.getValue(0 to 0)
        assertEquals("hello ", before.inline.text)
        assertEquals(1, before.inline.marks.size)
        assertEquals(6, before.inline.marks.single().end)
    }

    @Test fun `bold is active by the non-blank characters of the cell`() {
        show(TableGrid(listOf("**hello** "), listOf(listOf("x"))))
        field(0).performClick()
        val cell = states.getValue(0 to 0)
        assertEquals(setOf(Mark.Bold), cell.active)
        assertTrue(cell.canFormat)
    }

    @Test fun `the buttons are off for a selection of blanks and on for a cell of blanks`() {
        show(TableGrid(listOf("a   b", "   "), listOf(listOf("x", "y"))))
        field(0).performClick()
        field(0).performTextInputSelection(TextRange(1, 4))
        val cell = states.getValue(0 to 0)
        assertEquals(false, cell.canFormat)
        field(1).performClick()
        assertEquals(true, states.getValue(0 to 1).canFormat)
    }

    @Test fun `a cell that is taken out of the table leaves the registry`() {
        val gone = mutableListOf<Pair<Int, Int>>()
        grid = TableGrid(listOf("A", "B"), listOf(listOf("1", "2")))
        composeRule.setContent {
            CompositionLocalProvider(LocalTableCellRegistry provides { r, c, _, focused -> if (!focused) gone += r to c }) {
                TableBlockEditor(grid = grid, onGridChange = { grid = it })
            }
        }
        composeRule.waitForIdle()
        field(3).performClick()
        composeRule.runOnIdle { grid = grid.removeRow(0) }
        composeRule.waitForIdle()
        assertTrue(gone.toString(), (1 to 1) in gone)
    }

    @Test fun `pending marks go to what is typed into an empty cell`() {
        show(TableGrid(listOf(""), listOf(listOf("x"))))
        field(0).performClick()
        composeRule.runOnIdle { states.getValue(0 to 0).pending = setOf(Mark.Bold) }
        field(0).performTextInput("ab")
        composeRule.waitForIdle()
        assertEquals("**ab**", grid.headers[0])
    }

    @Test fun `pending marks are dropped when the cell loses the focus`() {
        show(TableGrid(listOf("", ""), listOf(listOf("x", "y"))))
        field(0).performClick()
        composeRule.runOnIdle { states.getValue(0 to 0).pending = setOf(Mark.Bold) }
        field(1).performClick()
        composeRule.waitForIdle()
        assertEquals(emptySet<Mark>(), states.getValue(0 to 0).pending)
    }

    @Test fun a_bold_on_a_part_of_a_code_is_written_for_the_whole_code_and_drawn_as_written() {
        val s = TableCellState("`code`")
        s.field = TextFieldValue("code", TextRange(1, 3))
        val written = s.toggle(Mark.Bold)
        assertTrue(written != null)
        assertEquals(parseInline(written!!).marks.toSet(), s.inline.marks.toSet())
        assertTrue(Mark.Bold in s.active)
    }

    @Test fun a_bold_that_would_cut_a_code_leaves_the_cell_as_the_note_reads_it() {
        val s = TableCellState("a `bc` d")
        s.field = TextFieldValue("a bc d", TextRange(0, 3))
        val written = s.toggle(Mark.Bold)
        assertEquals(parseInline(written!!).marks.toSet(), s.inline.marks.toSet())
        assertEquals(written, s.emitted)
    }

    @Test fun the_pending_mark_is_gone_once_it_lay_on_a_text() {
        val s = TableCellState("")
        s.toggle(Mark.Bold)
        s.edit(TextFieldValue("ab", TextRange(2)))
        s.plain()
        s.edit(TextFieldValue("", TextRange(0)))
        assertTrue(s.takesPending)
        assertTrue(s.active.isEmpty())
        s.edit(TextFieldValue("c", TextRange(1)))
        assertTrue(s.inline.marks.isEmpty())
        assertEquals("c", s.emitted)
    }
}
