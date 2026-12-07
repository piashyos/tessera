package app.tessera.core.text.notedoc

import app.tessera.core.text.markdownblocks.CellAlign
import app.tessera.core.text.markdownblocks.TableGrid
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

class TableCellFormatTest {
    private fun mr(a: Int, b: Int, m: Mark) = MarkRange(a, b, m)
    private val bold = Mark.Bold
    private val italic = Mark.Italic
    private val under = Mark.Underline
    private val strike = Mark.Strike
    private val link = Mark.Link("https://example.com")

    private fun edit(old: Inline, text: String, pending: Set<Mark> = emptySet()) = editInline(old, text, pending)

    @Test fun `text that did not change keeps the same inline`() {
        val i = Inline("ab", listOf(mr(0, 2, bold)))
        assertSame(i, edit(i, "ab"))
    }

    @Test fun `typing at the end of a bold mark extends it`() {
        assertEquals(Inline("abcd", listOf(mr(0, 4, bold))), edit(Inline("abc", listOf(mr(0, 3, bold))), "abcd"))
    }

    @Test fun `typing inside a mark extends it`() {
        assertEquals(Inline("axbc", listOf(mr(0, 4, bold))), edit(Inline("abc", listOf(mr(0, 3, bold))), "axbc"))
    }

    @Test fun `typing at the start of a mark stays outside and shifts it`() {
        assertEquals(Inline("xabc", listOf(mr(1, 4, bold))), edit(Inline("abc", listOf(mr(0, 3, bold))), "xabc"))
    }

    @Test fun `typing before a mark shifts it`() {
        assertEquals(Inline("xabc", listOf(mr(2, 4, italic))), edit(Inline("abc", listOf(mr(1, 3, italic))), "xabc"))
    }

    @Test fun `typing at the end of a mark inherits even with text after it`() {
        assertEquals(Inline("abxc", listOf(mr(0, 3, bold))), edit(Inline("abc", listOf(mr(0, 2, bold))), "abxc"))
    }

    @Test fun `all four marks inherit inside and at the end, not at the start`() {
        for (m in listOf(bold, italic, under, strike)) {
            val old = Inline("abc", listOf(mr(1, 3, m)))
            assertEquals(Inline("abcx", listOf(mr(1, 4, m))), edit(old, "abcx"), "end $m")
            assertEquals(Inline("abxc", listOf(mr(1, 4, m))), edit(old, "abxc"), "inside $m")
            assertEquals(Inline("axbc", listOf(mr(2, 4, m))), edit(old, "axbc"), "start $m")
        }
    }

    @Test fun `a link and a code grow only from the inside`() {
        for (m in listOf(link, Mark.Code)) {
            val old = Inline("abcd", listOf(mr(1, 3, m)))
            assertEquals(Inline("abxcd", listOf(mr(1, 4, m))), edit(old, "abxcd"), "inside $m")
            assertEquals(Inline("abcxd", listOf(mr(1, 3, m))), edit(old, "abcxd"), "end $m")
            assertEquals(Inline("axbcd", listOf(mr(2, 4, m))), edit(old, "axbcd"), "start $m")
        }
    }

    @Test fun `typing after a link at the end of the cell does not extend it`() {
        assertEquals(Inline("abx", listOf(mr(0, 2, link))), edit(Inline("ab", listOf(mr(0, 2, link))), "abx"))
    }

    @Test fun `deleted text leaves the marks`() {
        assertEquals(Inline("ac", listOf(mr(0, 2, bold))), edit(Inline("abc", listOf(mr(0, 3, bold))), "ac"))
        assertEquals(Inline("abd", listOf(mr(0, 2, bold), mr(2, 3, italic))), edit(Inline("abcd", listOf(mr(0, 2, bold), mr(2, 4, italic))), "abd"))
    }

    @Test fun `a mark whose text was all deleted is gone`() {
        assertEquals(Inline("ad"), edit(Inline("abcd", listOf(mr(1, 3, bold))), "ad"))
        assertEquals(Inline(""), edit(Inline("ab", listOf(mr(0, 2, bold), mr(0, 2, link))), ""))
    }

    @Test fun `a mark after the edit shifts by the length difference`() {
        assertEquals(Inline("aXYZcd", listOf(mr(4, 6, bold))), edit(Inline("abcd", listOf(mr(2, 4, bold))), "aXYZcd"))
        assertEquals(Inline("ad", listOf(mr(1, 2, bold))), edit(Inline("abcd", listOf(mr(3, 4, bold))), "ad"))
    }

    @Test fun `replacing a selection inside a mark keeps the mark over the new text`() {
        assertEquals(Inline("axc", listOf(mr(0, 3, bold))), edit(Inline("abc", listOf(mr(0, 3, bold))), "axc"))
        assertEquals(Inline("axyc", listOf(mr(0, 4, bold))), edit(Inline("abc", listOf(mr(0, 3, bold))), "axyc"))
    }

    @Test fun `a replacement that ends inside the mark after it keeps the rest of the mark`() {
        assertEquals(Inline("aXcd", listOf(mr(0, 4, bold))), edit(Inline("abcd", listOf(mr(0, 4, bold))), "aXcd"))
        assertEquals(Inline("aXd", listOf(mr(0, 3, bold))), edit(Inline("abcd", listOf(mr(0, 4, bold))), "aXd"))
    }

    @Test fun `a mark of zero length is removed`() {
        assertEquals(Inline("x"), edit(Inline("", listOf(mr(0, 0, bold))), "x"))
        assertEquals(Inline("abc"), edit(Inline("ab", listOf(mr(1, 1, bold))), "abc"))
    }

    @Test fun `pending marks go to the text typed into an empty cell`() {
        assertEquals(setOf(mr(0, 1, bold), mr(0, 1, italic)), edit(Inline(""), "a", setOf(bold, italic)).marks.toSet())
        assertEquals(Inline("abc", listOf(mr(0, 3, under))), edit(Inline(""), "abc", setOf(under)))
    }

    @Test fun `pending marks are for an empty cell only`() {
        assertEquals(Inline("ab"), edit(Inline("a"), "ab", setOf(bold)))
        assertEquals(Inline(""), edit(Inline(""), "", setOf(bold)))
    }

    @Test fun `pending marks can be toggled`() {
        assertEquals(setOf(bold), toggled(emptySet(), bold))
        assertEquals(setOf(bold, italic), toggled(setOf(bold), italic))
        assertEquals(emptySet<Mark>(), toggled(setOf(bold), bold))
    }

    @Test fun `a boundary of the edit does not split a surrogate pair`() {
        val grin = "\uD83D\uDE01"
        val smile = "\uD83D\uDE00"
        assertEquals(Inline("x$smile$grin", listOf(mr(3, 5, bold))), edit(Inline("x$grin", listOf(mr(1, 3, bold))), "x$smile$grin"))
        assertEquals(Inline("x$smile$grin", listOf(mr(0, 3, bold))), edit(Inline("x$grin", listOf(mr(0, 1, bold))), "x$smile$grin"))
    }

    @Test fun `the caret tells where the edit is when the letters at the border of a mark repeat`() {
        assertEquals(Inline("ab", listOf(mr(0, 1, bold))), editInline(Inline("abb", listOf(mr(0, 2, bold))), "ab", caret = 1))
        assertEquals(Inline("aab", listOf(mr(1, 3, bold))), editInline(Inline("ab", listOf(mr(0, 2, bold))), "aab", caret = 1))
        assertEquals(Inline("ab", listOf(mr(0, 2, bold))), editInline(Inline("aab", listOf(mr(1, 3, bold))), "ab", caret = 0))
    }

    @Test fun `without the caret the edit is the common prefix and suffix`() {
        assertEquals(Inline("ab", listOf(mr(0, 2, bold))), edit(Inline("abb", listOf(mr(0, 2, bold))), "ab"))
        assertEquals(Inline("axbc", listOf(mr(0, 4, bold))), editInline(Inline("abc", listOf(mr(0, 3, bold))), "axbc", caret = 2))
    }

    @Test fun `a caret out of the text is taken at its edge`() {
        assertEquals(Inline("abcd", listOf(mr(0, 4, bold))), editInline(Inline("abc", listOf(mr(0, 3, bold))), "abcd", caret = 99))
        assertEquals(Inline("xabc", listOf(mr(1, 4, bold))), editInline(Inline("abc", listOf(mr(0, 3, bold))), "xabc", caret = -5))
    }

    @Test fun `pending marks go to the text typed into a cell of blanks`() {
        assertEquals(Inline(" a", listOf(mr(0, 2, bold))), edit(Inline(" "), " a", setOf(bold)))
        assertEquals(Inline("a", listOf(mr(0, 1, bold))), edit(Inline("   "), "a", setOf(bold)))
        assertEquals(Inline(""), edit(Inline(" "), "", setOf(bold)))
    }

    @Test fun `a replaced range takes the marks of its first character`() {
        assertEquals(Inline("x", listOf(mr(0, 1, bold))), edit(Inline("abc", listOf(mr(0, 3, bold))), "x"))
        assertEquals(Inline("Hello", listOf(mr(0, 5, bold))), edit(Inline("hello", listOf(mr(0, 5, bold))), "Hello"))
        assertEquals(Inline("axd", listOf(mr(1, 2, bold))), edit(Inline("abcd", listOf(mr(1, 3, bold))), "axd"))
        assertEquals(Inline("axcd", listOf(mr(2, 4, bold))), edit(Inline("abcd", listOf(mr(2, 4, bold))), "axcd"))
    }

    @Test fun `a replacement that starts after a mark is plain, a pure insertion at the start of a mark stays outside`() {
        assertEquals(Inline("abxd", listOf(mr(0, 2, bold))), edit(Inline("abcd", listOf(mr(0, 2, bold))), "abxd"))
        assertEquals(Inline("xabc", listOf(mr(1, 4, bold))), edit(Inline("abc", listOf(mr(0, 3, bold))), "xabc"))
    }

    private fun one(i: Inline, a: Int = 0, b: Int = i.text.length) = listOf(FormatTarget(i, a, b))

    @Test fun `toggle puts the mark on the range when it is not covered`() {
        val r = toggleMark(one(Inline("hello world"), 0, 5), bold).single()
        assertEquals(Inline("hello world", listOf(mr(0, 5, bold))), r)
    }

    @Test fun `toggle takes the mark off the range when it covers it`() {
        val r = toggleMark(one(Inline("hello world", listOf(mr(0, 11, bold))), 3, 7), bold).single()
        assertEquals(Inline("hello world", listOf(mr(0, 3, bold), mr(7, 11, bold))), r)
        assertEquals(Inline("hello", emptyList()), toggleMark(one(Inline("hello", listOf(mr(0, 5, bold)))), bold).single())
    }

    @Test fun `toggle on a part of a mark extends it to the whole range`() {
        val r = toggleMark(one(Inline("hello world", listOf(mr(0, 5, bold))), 3, 8), bold).single()
        assertEquals(listOf(mr(0, 8, bold)), normalizeInline(r).marks)
    }

    @Test fun `toggle leaves the other marks`() {
        val r = toggleMark(one(Inline("hello", listOf(mr(0, 5, italic), mr(0, 5, link))), 0, 5), bold).single()
        assertEquals(setOf(italic, link, bold), r.marks.map { it.mark }.toSet())
        val off = toggleMark(one(r), bold).single()
        assertEquals(setOf(italic, link), off.marks.map { it.mark }.toSet())
    }

    @Test fun `plain takes off the four marks only`() {
        val i = Inline("hello", listOf(mr(0, 5, bold), mr(0, 5, italic), mr(0, 5, under), mr(0, 5, strike), mr(0, 5, link), mr(1, 3, Mark.Code)))
        assertEquals(listOf(mr(0, 5, link), mr(1, 3, Mark.Code)), clearMarks(one(i)).single().marks.sortedBy { it.start })
    }

    @Test fun `plain on a range cuts the marks at its edges`() {
        val i = Inline("hello world", listOf(mr(0, 11, bold), mr(0, 11, link)))
        val r = clearMarks(one(i, 3, 7)).single()
        assertEquals(setOf(mr(0, 3, bold), mr(7, 11, bold), mr(0, 11, link)), r.marks.toSet())
    }

    @Test fun `active marks of a range are the ones that cover it`() {
        val i = Inline("hello world", listOf(mr(0, 5, bold), mr(0, 11, italic)))
        assertEquals(setOf(bold, italic), activeMarks(one(i, 0, 5)))
        assertEquals(setOf(italic), activeMarks(one(i, 0, 11)))
        assertEquals(setOf(italic), activeMarks(one(i, 3, 8)))
        assertEquals(emptySet<Mark>(), activeMarks(one(Inline("abc"))))
    }

    @Test fun `active marks look at non-blank characters only`() {
        val i = Inline("hello ", listOf(mr(0, 5, bold)))
        assertEquals(setOf(bold), activeMarks(one(i)))
        assertEquals(setOf(bold), activeMarks(one(Inline(" hello", listOf(mr(1, 6, bold))))))
        assertEquals(setOf(bold), activeMarks(one(Inline("a b", listOf(mr(0, 1, bold), mr(2, 3, bold))))))
    }

    @Test fun `a range of blanks is no target`() {
        val i = Inline("a   b", listOf(mr(0, 5, bold)))
        assertEquals(emptySet<Mark>(), activeMarks(one(i, 1, 4)))
        assertFalse(hasFormattableText(one(i, 1, 4)))
        assertSame(i, toggleMark(one(i, 1, 4), italic).single())
        assertSame(i, toggleMark(one(i, 1, 4), bold).single())
        assertSame(i, clearMarks(one(i, 1, 4)).single())
        assertTrue(hasFormattableText(one(i)))
        assertFalse(hasFormattableText(one(Inline(""))))
        assertFalse(hasFormattableText(emptyList()))
    }

    @Test fun `an empty range is no target`() {
        val i = Inline("abc")
        assertSame(i, toggleMark(one(i, 2, 2), bold).single())
        assertEquals(emptySet<Mark>(), activeMarks(one(i, 2, 2)))
    }

    @Test fun `a reversed range works as the straight one`() {
        assertEquals(listOf(mr(1, 3, bold)), toggleMark(one(Inline("abcd"), 3, 1), bold).single().marks)
    }

    @Test fun `active marks of many targets are the ones every filled target has`() {
        val a = Inline("aa", listOf(mr(0, 2, bold), mr(0, 2, italic)))
        val b = Inline("bb", listOf(mr(0, 2, bold)))
        val blank = Inline("  ")
        val empty = Inline("")
        assertEquals(setOf(bold), activeMarks(listOf(a, b, blank, empty).map { FormatTarget(it) }))
        assertEquals(setOf(bold, italic), activeMarks(listOf(a, blank, empty).map { FormatTarget(it) }))
        assertEquals(emptySet<Mark>(), activeMarks(listOf(blank, empty).map { FormatTarget(it) }))
    }

    @Test fun `toggle over many targets takes the mark off all when it covers every filled one`() {
        val a = Inline("aa", listOf(mr(0, 2, bold)))
        val b = Inline("bb", listOf(mr(0, 2, bold)))
        val skipped = Inline(" ")
        val r = toggleMark(listOf(a, b, skipped).map { FormatTarget(it) }, bold)
        assertEquals(listOf(Inline("aa"), Inline("bb")), r.take(2))
        assertSame(skipped, r[2])
    }

    @Test fun `toggle over many targets puts the mark on all when one lacks it`() {
        val a = Inline("aa", listOf(mr(0, 2, bold)))
        val b = Inline("bb")
        val r = toggleMark(listOf(a, b).map { FormatTarget(it) }, bold)
        assertEquals(listOf(mr(0, 2, bold)), normalizeInline(r[0]).marks)
        assertEquals(listOf(mr(0, 2, bold)), normalizeInline(r[1]).marks)
    }

    @Test fun `plain over many targets`() {
        val a = Inline("aa", listOf(mr(0, 2, bold), mr(0, 2, link)))
        val r = clearMarks(listOf(a, Inline("")).map { FormatTarget(it) })
        assertEquals(listOf(mr(0, 2, link)), r[0].marks)
        assertEquals(Inline(""), r[1])
    }

    @Test fun `the cell string goes through the pure functions`() {
        val cells = listOf("**hello**", "plain", "")
        val targets = cells.map { FormatTarget(parseInline(it)) }
        assertEquals(emptySet<Mark>(), activeMarks(targets))
        val bolded = toggleMark(targets, bold).map(::serializeInline)
        assertEquals(listOf("**hello**", "**plain**", ""), bolded)
        val back = toggleMark(bolded.map { FormatTarget(parseInline(it)) }, bold).map(::serializeInline)
        assertEquals(listOf("hello", "plain", ""), back)
        assertEquals(listOf("hello", "plain", ""), clearMarks(bolded.map { FormatTarget(parseInline(it)) }).map(::serializeInline))
    }

    companion object {
        @JvmStatic fun cellInlines(): List<Inline> {
            val bold = Mark.Bold
            val italic = Mark.Italic
            val under = Mark.Underline
            val strike = Mark.Strike
            val link = Mark.Link("https://example.com")
            fun m(a: Int, b: Int, mark: Mark) = MarkRange(a, b, mark)
            return listOf(
                Inline("plain"),
                Inline("a|b"),
                Inline("a|b", listOf(m(0, 3, bold))),
                Inline("||"),
                Inline("a\\|b"),
                Inline("a\\\\|b", listOf(m(0, 5, italic))),
                Inline("a\\"),
                Inline("a\\", listOf(m(0, 2, bold))),
                Inline("\\"),
                Inline("x\\|"),
                Inline("a`b"),
                Inline("code|x", listOf(m(0, 6, Mark.Code))),
                Inline("co`de", listOf(m(0, 5, Mark.Code))),
                Inline("`", listOf(m(0, 1, Mark.Code))),
                Inline("under", listOf(m(0, 5, under))),
                Inline("<u>raw</u>"),
                Inline("2*3*4"),
                Inline("a~b~c"),
                Inline("~~x~~"),
                Inline("**x**"),
                Inline("*", listOf(m(0, 1, bold))),
                Inline("link text", listOf(m(0, 9, link))),
                Inline("a|b", listOf(m(0, 3, link))),
                Inline("see link now", listOf(m(4, 8, link))),
                Inline("[x](y)"),
                Inline("bold italic under strike", listOf(m(0, 4, bold), m(5, 11, italic), m(12, 17, under), m(18, 24, strike))),
                Inline("all four marks", listOf(m(0, 14, bold), m(0, 14, italic), m(0, 14, under), m(0, 14, strike))),
                Inline("a|b\\c*d~e`f<u>", listOf(m(0, 3, bold), m(2, 8, italic), m(6, 12, strike), m(1, 9, under))),
                Inline("pipe | in link|", listOf(m(0, 15, bold), m(5, 12, link))),
                Inline("0123456789", listOf(m(0, 6, bold), m(3, 9, italic), m(2, 7, under), m(4, 10, strike), m(1, 5, link))),
            )
        }
    }

    @ParameterizedTest @MethodSource("cellInlines")
    fun `a cell written into a table and read back is the normalized inline`(x: Inline) {
        val cell = serializeInline(x)
        val grid = TableGrid(listOf(cell, "h"), listOf(listOf("p", cell), listOf(cell, cell)))
        val md = NoteMarkdown.serialize(NoteDoc(listOf(NoteBlock.Table(grid))))
        val back = (NoteMarkdown.parse(md).blocks.single() as NoteBlock.Table).grid
        val expected = normalizeInline(x)
        assertEquals(expected, parseInline(back.headers[0]), md)
        assertEquals(expected, parseInline(back.rows[0][1]), md)
        assertEquals(expected, parseInline(back.rows[1][0]), md)
        assertEquals(expected, parseInline(back.rows[1][1]), md)
    }

    @ParameterizedTest @MethodSource("cellInlines")
    fun `a table of such cells with alignment is a fixed point of normalize`(x: Inline) {
        val cell = serializeInline(x)
        val grid = TableGrid(
            listOf(cell, "h"), listOf(listOf("p", cell), listOf(cell, cell)),
            colWidths = listOf(120f, 90f), rowHeights = listOf(32f, 32f, 32f),
            aligns = listOf(listOf(CellAlign.Center, CellAlign.Left), listOf(CellAlign.Left, CellAlign.Right), listOf(CellAlign.Right, CellAlign.Left)),
        )
        val doc = NoteDoc(listOf(NoteBlock.Table(grid)))
        assertEquals(doc, normalize(doc))
        assertEquals(doc, NoteMarkdown.parse(NoteMarkdown.serialize(doc)))
    }

    @TestFactory fun `the edit of a cell commits a table that normalize does not change`() =
        listOf("hello", "a|b", "a\\", "x*y", "q`r", "hello world", "a\uD83D\uDE00b").map { word ->
            DynamicTest.dynamicTest(word) {
                var inline = Inline("")
                for (ch in word) inline = editInline(inline, inline.text + ch, setOf(Mark.Bold, Mark.Italic))
                val cell = serializeInline(inline)
                val doc = NoteDoc(listOf(NoteBlock.Table(TableGrid(listOf(cell), listOf(listOf(cell))))))
                assertEquals(doc, normalize(doc))
                assertEquals(normalizeInline(Inline(word, listOf(mr(0, word.length, Mark.Bold), mr(0, word.length, Mark.Italic)))), parseInline(cell))
            }
        }

    private fun savedMatchesDrawn(inline: Inline, start: Int, end: Int, expected: List<MarkRange>) {
        val result = toggleMark(listOf(FormatTarget(inline, start, end)), bold).single()
        assertEquals(expected.toSet(), result.marks.toSet())
        assertEquals(normalizeInline(result), parseInline(serializeInline(result)))
    }

    @Test fun `a selection that ends inside a code takes the whole code`() {
        savedMatchesDrawn(parseInline("`code`"), 1, 3, listOf(mr(0, 4, Mark.Code), mr(0, 4, bold)))
    }

    @Test fun `a selection that starts or ends inside a code in a longer cell takes the whole code`() {
        savedMatchesDrawn(parseInline("a `bc` d"), 0, 3, listOf(mr(2, 4, Mark.Code), mr(0, 4, bold)))
        savedMatchesDrawn(parseInline("a `bc` d"), 3, 6, listOf(mr(2, 4, Mark.Code), mr(2, 6, bold)))
    }

    @Test fun `the bounds of a target are widened only inside a code`() {
        val inline = parseInline("a `bc` d")
        assertEquals(0 to 2, FormatTarget(inline, 0, 2).let { it.start to it.end })
        assertEquals(2 to 4, FormatTarget(inline, 2, 4).let { it.start to it.end })
        assertEquals(2 to 4, FormatTarget(inline, 3, 3).let { it.start to it.end })
    }
}
