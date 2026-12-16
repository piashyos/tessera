package app.tessera.ui.editor.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.text.notedoc.Mark
import app.tessera.core.text.notedoc.parseInline
import app.tessera.core.text.notedoc.serializeInline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TableCellHighlightTest {
    private val fills = listOf(Color(0xFF111111), Color(0xFF222222), Color(0xFF333333), Color(0xFF444444), Color(0xFF555555))
    private val link = Color(0xFF0000AA)
    private val codeBackground = Color(0xFFAAAAAA)
    private val colors = CellMarkColors(link, codeBackground, fills)

    private fun styles(md: String) = styledCellText(parseInline(md), colors).spanStyles

    private fun state(md: String, from: Int, to: Int = from) = TableCellState(md).also {
        it.field = TextFieldValue(it.inline.text, TextRange(from, to))
    }

    private fun typed(state: TableCellState, at: Int, text: String): String? {
        val old = state.field.text
        return state.edit(TextFieldValue(old.substring(0, at) + text + old.substring(at), TextRange(at + text.length)))
    }

    @Test fun `every marker color paints its own fill behind the text`() {
        HighlightColor.entries.forEach { color ->
            val spans = styles("a<mark class=\"${color.cssClass}\">b</mark>c")
            assertEquals(1, spans.size)
            assertEquals(fills[color.ordinal], spans.single().item.background)
            assertEquals(1, spans.single().start)
            assertEquals(2, spans.single().end)
        }
    }

    @Test fun `a cell without a marker has no background`() {
        assertTrue(styles("a **b** c").all { it.item.background == Color.Unspecified })
    }

    @Test fun `an empty list of marker colors gives no fill`() {
        val plain = styledCellText(parseInline("<mark class=\"pink\">b</mark>"), CellMarkColors(link, codeBackground, emptyList()))
        assertTrue(plain.spanStyles.all { it.item.background == Color.Unspecified })
    }

    @Test fun `a link under a marker keeps the underline and takes the marker fill and the text color`() {
        val style = styles("<mark class=\"pink\">[l](https://example.com)</mark>").single().item
        assertEquals(fills[HighlightColor.Pink.ordinal], style.background)
        assertEquals(Color.Unspecified, style.color)
        assertEquals(TextDecoration.Underline, style.textDecoration)
    }

    @Test fun `a link without a marker is still blue`() {
        val style = styles("[l](https://example.com)").single().item
        assertEquals(link, style.color)
        assertEquals(Color.Unspecified, style.background)
    }

    @Test fun `code under a marker takes the marker fill and stays monospace`() {
        val style = styles("<mark class=\"blue\">`c`</mark>").single().item
        assertEquals(fills[HighlightColor.Blue.ordinal], style.background)
        assertEquals(FontFamily.Monospace, style.fontFamily)
    }

    @Test fun `code without a marker keeps its own background`() {
        assertEquals(codeBackground, styles("`c`").single().item.background)
    }

    @Test fun `typing inside a colored fragment stays colored`() {
        val s = state("a<mark class=\"pink\">bc</mark>d", from = 2)
        val written = typed(s, at = 2, text = "X")
        assertEquals("a<mark class=\"pink\">bXc</mark>d", written)
    }

    @Test fun `typing at the end of a colored fragment grows it like bold`() {
        val marked = state("a<mark class=\"pink\">bc</mark>d", from = 3)
        val bold = state("a**bc**d", from = 3)
        assertEquals("a<mark class=\"pink\">bcX</mark>d", typed(marked, at = 3, text = "X"))
        assertEquals("a**bcX**d", typed(bold, at = 3, text = "X"))
    }

    @Test fun `typing at the start of a colored fragment stays outside like bold`() {
        assertEquals("aX<mark class=\"pink\">bc</mark>d", typed(state("a<mark class=\"pink\">bc</mark>d", from = 1), 1, "X"))
        assertEquals("aX**bc**d", typed(state("a**bc**d", from = 1), 1, "X"))
    }

    @Test fun `plain clears bold and keeps the marker`() {
        val s = state("<mark class=\"pink\">**ab**</mark>", from = 0, to = 2)
        val written = s.plain()
        assertEquals("<mark class=\"pink\">ab</mark>", written)
        assertFalse(s.inline.marks.any { it.mark == Mark.Bold })
        assertTrue(s.inline.marks.any { it.mark is Mark.Highlight })
    }

    @Test fun `plain on a marker only cell changes nothing`() {
        val s = state("<mark class=\"pink\">ab</mark>", from = 0, to = 2)
        assertEquals(null, s.plain())
        assertTrue(s.inline.marks.any { it.mark is Mark.Highlight })
    }

    @Test fun `a colored space survives a write and a read`() {
        val md = "a<mark class=\"pink\">b </mark>c"
        val inline = parseInline(md)
        assertEquals("ab c", inline.text)
        val again = serializeInline(inline)
        assertEquals(md, again)
        assertEquals(inline, parseInline(again))
    }

    @Test fun `bold weight and marker fill sit in one span`() {
        val style = styles("<mark class=\"orange\">**b**</mark>").single().item
        assertEquals(FontWeight.Bold, style.fontWeight)
        assertEquals(fills[HighlightColor.Orange.ordinal], style.background)
    }
}
