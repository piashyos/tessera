package app.tessera.core.text.notedoc

import app.tessera.core.text.markdownblocks.TableGrid
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** One test group per rule of §4 "Каноничный NoteDoc". */
class NoteDocNormalizeTest {

    private fun body(t: String, vararg m: MarkRange) = NoteBlock.Text(ParagraphKind.Body, Inline(t, m.toList()))
    private fun norm(vararg b: NoteBlock) = normalize(NoteDoc(b.toList())).blocks
    private fun marksOf(vararg m: MarkRange): List<MarkRange> =
        (norm(body("0123456789", *m)).single() as NoteBlock.Text).content.marks

    private fun mr(a: Int, b: Int, m: Mark) = MarkRange(a, b, m)

    // 1
    @Test fun `overlapping and adjacent marks of one kind merge, empty ones go`() {
        assertEquals(listOf(mr(0, 6, Mark.Bold)), marksOf(mr(0, 3, Mark.Bold), mr(2, 6, Mark.Bold)))
        assertEquals(listOf(mr(0, 6, Mark.Bold)), marksOf(mr(0, 3, Mark.Bold), mr(3, 6, Mark.Bold)))
        assertEquals(listOf(mr(0, 2, Mark.Bold), mr(3, 5, Mark.Bold)), marksOf(mr(0, 2, Mark.Bold), mr(3, 5, Mark.Bold)))
        assertEquals(emptyList<MarkRange>(), marksOf(mr(4, 4, Mark.Bold), mr(6, 2, Mark.Italic)))
        assertEquals(listOf(mr(0, 10, Mark.Bold)), marksOf(mr(-5, 50, Mark.Bold)))
    }

    // 2
    @Test fun `marks do not start or end with whitespace`() {
        val b = norm(body("a b  c", mr(0, 2, Mark.Bold), mr(2, 6, Mark.Italic), mr(1, 2, Mark.Underline))).single() as NoteBlock.Text
        assertEquals(listOf(mr(0, 1, Mark.Bold), mr(2, 6, Mark.Italic)), b.content.marks)
    }

    @Test fun `whitespace-only mark disappears and nbsp counts as whitespace`() {
        assertEquals(emptyList<MarkRange>(), (norm(body("a   b", mr(1, 4, Mark.Bold))).single() as NoteBlock.Text).content.marks)
        assertEquals(listOf(mr(1, 2, Mark.Bold)), (norm(body(" x ", mr(0, 3, Mark.Bold))).single() as NoteBlock.Text).content.marks)
    }

    // 3
    @Test fun `a mark partly crossing code is cut at its boundary`() {
        assertEquals(listOf(mr(0, 3, Mark.Bold), mr(3, 6, Mark.Code)), marksOf(mr(0, 5, Mark.Bold), mr(3, 6, Mark.Code)))
        assertEquals(listOf(mr(2, 5, Mark.Code), mr(5, 8, Mark.Bold)), marksOf(mr(2, 5, Mark.Code), mr(3, 8, Mark.Bold)))
    }

    @Test fun `a mark covering code stays and one inside code goes`() {
        assertEquals(listOf(mr(0, 8, Mark.Bold), mr(2, 5, Mark.Code)), marksOf(mr(0, 8, Mark.Bold), mr(2, 5, Mark.Code)))
        assertEquals(listOf(mr(2, 5, Mark.Code)), marksOf(mr(2, 5, Mark.Code), mr(3, 4, Mark.Italic)))
    }

    @Test fun `several codes`() {
        assertEquals(
            listOf(mr(0, 5, Mark.Bold), mr(2, 4, Mark.Code), mr(4, 6, Mark.Italic), mr(6, 8, Mark.Code)),
            marksOf(mr(0, 5, Mark.Bold), mr(2, 4, Mark.Code), mr(6, 8, Mark.Code), mr(4, 7, Mark.Italic)),
        )
    }

    // 4
    @Test fun `mono paragraph has no marks`() {
        val b = norm(NoteBlock.Text(ParagraphKind.Mono, Inline("abc", listOf(mr(0, 2, Mark.Bold))))).single()
        assertEquals(NoteBlock.Text(ParagraphKind.Mono, Inline("abc")), b)
    }

    // 5
    @Test fun `checked only for check items and level is clamped`() {
        fun item(t: ListType, level: Int, c: Boolean) = NoteBlock.Text(ParagraphKind.ListItem(t, level, c), Inline("x"))
        assertEquals(
            listOf(item(ListType.Bullet, 4, false), item(ListType.Number, 0, false), item(ListType.Check, 2, true)),
            norm(item(ListType.Bullet, 9, true), item(ListType.Number, -3, true), item(ListType.Check, 2, true)),
        )
    }

    // 6
    @Test fun `marks are sorted by start end and kind order`() {
        assertEquals(
            listOf(mr(0, 2, Mark.Italic), mr(0, 3, Mark.Bold), mr(0, 3, Mark.Underline), mr(1, 4, Mark.Strike)),
            marksOf(mr(1, 4, Mark.Strike), mr(0, 3, Mark.Underline), mr(0, 2, Mark.Italic), mr(0, 3, Mark.Bold)),
        )
        assertEquals(
            listOf(mr(0, 3, Mark.Bold), mr(0, 3, Mark.Italic), mr(0, 3, Mark.Underline), mr(0, 3, Mark.Strike), mr(0, 3, Mark.Code)),
            marksOf(mr(0, 3, Mark.Code), mr(0, 3, Mark.Strike), mr(0, 3, Mark.Underline), mr(0, 3, Mark.Italic), mr(0, 3, Mark.Bold)),
        )
    }

    // 7
    @Test fun `empty document is one empty body`() {
        assertEquals(listOf(body("")), norm())
    }

    // 8
    @Test fun `table is what its own serialization parses to`() {
        val g = TableGrid(listOf(" A ", "B"), listOf(listOf("1", " 2 ")), colWidths = listOf(140.4f, 80.6f), rowHeights = listOf(44f, 30f, 99f))
        val t = norm(NoteBlock.Table(g)).single() as NoteBlock.Table
        assertEquals(listOf("A", "B"), t.grid.headers)
        assertEquals(listOf(listOf("1", "2")), t.grid.rows)
        assertEquals(listOf(140f, 81f), t.grid.colWidths)
        assertEquals(null, t.grid.rowHeights)   // wrong count (3 != rows + 1) is dropped
    }

    @Test fun `table sizes survive when counts match`() {
        val g = TableGrid(listOf("A"), listOf(listOf("1")), colWidths = listOf(99.6f), rowHeights = listOf(40.2f, 41f))
        val t = norm(NoteBlock.Table(g)).single() as NoteBlock.Table
        assertEquals(listOf(100f), t.grid.colWidths)
        assertEquals(listOf(40f, 41f), t.grid.rowHeights)
    }

    // 9
    @Test fun `empty body between consecutive tables`() {
        val t = NoteBlock.Table(TableGrid(listOf("A"), listOf(listOf("1"))))
        assertEquals(listOf(t, body(""), t), norm(t, t))
        assertEquals(listOf(t, body("x"), t), norm(t, body("x"), t))
        assertEquals(listOf(t, body(""), t, body(""), t), norm(t, t, body(""), t))
    }

    // 10
    @Test fun `image with an invalid source becomes body text`() {
        assertEquals(listOf(body("![](http://x)")), norm(NoteBlock.Image("http://x")))
        assertEquals(listOf(body("![]()")), norm(NoteBlock.Image("")))
        assertEquals(listOf(body("![](tessera-img://)")), norm(NoteBlock.Image("tessera-img://")))
        assertEquals(listOf(NoteBlock.Image("tessera-img://a-1?w=5&rot=90")), norm(NoteBlock.Image("tessera-img://a-1?w=5&rot=90")))
    }

    @Test fun `normalize is idempotent`() {
        for (d in NoteDocFixtures.sampleDocs + NoteDocFixtures.randomDocs(7, 300)) {
            val n = normalize(d)
            assertEquals(n, normalize(n))
        }
    }

    // 11
    @Test fun `line breaks become spaces in text, source and cells`() {
        assertEquals(listOf(body("a b c")), norm(body("a\nb\rc")))
        assertEquals(listOf(NoteBlock.Text(ParagraphKind.Mono, Inline("a b"))), norm(NoteBlock.Text(ParagraphKind.Mono, Inline("a\nb"))))
        assertEquals(listOf(body("![](tessera-img://a b)")), norm(NoteBlock.Image("tessera-img://a\nb")))
        val t = norm(NoteBlock.Table(TableGrid(listOf("h\n1"), listOf(listOf("x\ry"))))).single() as NoteBlock.Table
        assertEquals(listOf("h 1"), t.grid.headers)
        assertEquals(listOf(listOf("x y")), t.grid.rows)
    }

    // 12
    @Test fun `mark boundaries do not split a surrogate pair`() {
        val smile = "\uD83D\uDE00"
        // "a😀b": indices a0 high1 low2 b3
        assertEquals(listOf(mr(0, 1, Mark.Bold)), (norm(body("a${smile}b", mr(0, 2, Mark.Bold))).single() as NoteBlock.Text).content.marks)
        assertEquals(listOf(mr(1, 4, Mark.Bold)), (norm(body("a${smile}b", mr(2, 4, Mark.Bold))).single() as NoteBlock.Text).content.marks)
    }

    // 13
    @Test fun `the object placeholder is not text of a paragraph and the marks around it stay whole`() {
        fun text(b: NoteBlock) = (b as NoteBlock.Text).content
        assertEquals("ab", text(norm(body("a\uFFFCb")).single()).text)
        // "ab\uFFFCcdef": bold over "ab", the placeholder and "c"; italic over the placeholder and "cde"
        val c = text(norm(body("ab\uFFFCcdef", mr(0, 4, Mark.Bold), mr(2, 6, Mark.Italic))).single())
        assertEquals("abcdef", c.text)
        assertEquals(listOf(mr(0, 3, Mark.Bold), mr(2, 5, Mark.Italic)), c.marks)
        // a mark on the placeholder alone is empty and goes; marks on both sides of it join into one range
        val d = text(norm(body("a\uFFFCb", mr(1, 2, Mark.Bold), mr(0, 1, Mark.Italic), mr(2, 3, Mark.Italic))).single())
        assertEquals("ab", d.text)
        assertEquals(listOf(mr(0, 2, Mark.Italic)), d.marks)
        // a mono line and a list item lose it too
        assertEquals("x", text(norm(NoteBlock.Text(ParagraphKind.Mono, Inline("\uFFFCx\uFFFC"))).single()).text)
        assertEquals("", text(norm(NoteBlock.Text(ParagraphKind.ListItem(ListType.Bullet, 0), Inline("\uFFFC"))).single()).text)
        // an object block is untouched
        assertEquals(listOf(NoteBlock.Divider), norm(NoteBlock.Divider))
    }

    // 14-16 (link spec §3.3)

    private fun links(vararg m: MarkRange): List<MarkRange> =
        (norm(body("0123456789", *m)).single() as NoteBlock.Text).content.marks.filter { it.mark is Mark.Link }

    private fun lk(a: Int, b: Int, url: String) = mr(a, b, Mark.Link(url))

    // 14
    @Test fun `a link with a non-canonical address goes`() {
        assertEquals(emptyList<MarkRange>(), links(lk(0, 3, "example.com"), lk(4, 6, "HTTPS://x"), lk(1, 2, ""), lk(5, 7, "javascript:1"), lk(2, 4, "https://a b")))
        assertEquals(listOf(lk(0, 3, "https://x")), links(lk(0, 3, "https://x")))
    }

    // 15 (b)
    @Test fun `links to one address that touch or overlap merge, a gap keeps them apart`() {
        assertEquals(listOf(lk(0, 6, "https://x")), links(lk(0, 3, "https://x"), lk(3, 6, "https://x")))
        assertEquals(listOf(lk(0, 6, "https://x")), links(lk(0, 4, "https://x"), lk(2, 6, "https://x")))
        assertEquals(listOf(lk(0, 2, "https://x"), lk(3, 5, "https://x")), links(lk(0, 2, "https://x"), lk(3, 5, "https://x")))
    }

    // 15 (c)
    @Test fun `of two addresses that overlap the earlier one wins and the other is cut`() {
        assertEquals(listOf(lk(0, 4, "https://a"), lk(4, 7, "https://b")), links(lk(0, 4, "https://a"), lk(2, 7, "https://b")))
        assertEquals(listOf(lk(0, 4, "https://a"), lk(4, 7, "https://b")), links(lk(2, 7, "https://b"), lk(0, 4, "https://a")))
        // inside the winner: gone
        assertEquals(listOf(lk(0, 8, "https://a")), links(lk(0, 8, "https://a"), lk(2, 5, "https://b")))
        assertEquals(listOf(lk(0, 9, "https://b")), links(lk(1, 4, "https://a"), lk(0, 9, "https://b")))
    }

    @Test fun `equal start - the longer wins, equal range - the first in the input`() {
        assertEquals(listOf(lk(0, 6, "https://a")), links(lk(0, 6, "https://a"), lk(0, 5, "https://b")))
        assertEquals(listOf(lk(0, 6, "https://a")), links(lk(0, 5, "https://b"), lk(0, 6, "https://a")))
        assertEquals(listOf(lk(0, 4, "https://b")), links(lk(0, 4, "https://b"), lk(0, 4, "https://a")))
        assertEquals(listOf(lk(0, 4, "https://a")), links(lk(0, 4, "https://a"), lk(0, 4, "https://b")))
    }

    // 15 (d)
    @Test fun `a link does not start or end with whitespace and follows the code rule`() {
        val b = norm(body("a b  c", lk(0, 2, "https://x"), lk(2, 6, "https://y"))).single() as NoteBlock.Text
        assertEquals(listOf(lk(0, 1, "https://x"), lk(2, 6, "https://y")), b.content.marks)
        assertEquals(listOf(lk(0, 3, "https://x"), mr(3, 6, Mark.Code)), marksOf(lk(0, 5, "https://x"), mr(3, 6, Mark.Code)))
        assertEquals(listOf(lk(0, 8, "https://x"), mr(2, 5, Mark.Code)), marksOf(lk(0, 8, "https://x"), mr(2, 5, Mark.Code)))
        assertEquals(listOf(mr(2, 5, Mark.Code)), marksOf(mr(2, 5, Mark.Code), lk(3, 4, "https://x")))
    }

    @Test fun `a link ranks after code`() =
        assertEquals(listOf(mr(0, 3, Mark.Code), lk(0, 3, "https://x")), marksOf(lk(0, 3, "https://x"), mr(0, 3, Mark.Code)))

    @Test fun `normalization with links is idempotent`() {
        val ms = arrayOf(lk(0, 4, "https://a"), lk(2, 7, "https://b"), lk(6, 9, "https://a"), mr(1, 3, Mark.Code), mr(0, 5, Mark.Bold))
        val once = norm(body("0123456789", *ms))
        assertEquals(once, normalize(NoteDoc(once)).blocks)
    }

    // 16
    @Test fun `a card with a non-canonical address is a body line`() {
        assertEquals(listOf(body("<example.com>")), norm(NoteBlock.LinkCard("example.com")))
        assertEquals(listOf(body("<HTTPS://X>")), norm(NoteBlock.LinkCard("HTTPS://X")))
        assertEquals(listOf(NoteBlock.LinkCard("https://x")), norm(NoteBlock.LinkCard("https://x")))
    }

    @Test fun `a line break in a card address is a space first, so the card becomes a body line`() =
        assertEquals(listOf(body("<https://x y>")), norm(NoteBlock.LinkCard("https://x\ny")))

    @Test fun `the object character is gone from a card turned into text`() =
        assertEquals(listOf(body("<ab>")), norm(NoteBlock.LinkCard("a\uFFFCb")))

    private val pink = Mark.Highlight(HighlightColor.Pink)
    private val blue = Mark.Highlight(HighlightColor.Blue)

    @Test fun `a symbol has one highlight color, the one that starts earlier wins`() {
        assertEquals(listOf(mr(0, 5, pink), mr(5, 8, blue)), marksOf(mr(0, 5, pink), mr(3, 8, blue)))
        assertEquals(listOf(mr(0, 3, blue), mr(3, 8, pink)), marksOf(mr(3, 8, pink), mr(0, 3, blue)))
        assertEquals(listOf(mr(0, 8, pink)), marksOf(mr(0, 8, pink), mr(2, 4, blue)))
    }

    @Test fun `highlights of one color that touch or overlap merge`() {
        assertEquals(listOf(mr(0, 6, pink)), marksOf(mr(0, 3, pink), mr(3, 6, pink)))
        assertEquals(listOf(mr(0, 6, pink)), marksOf(mr(0, 4, pink), mr(2, 6, pink)))
        assertEquals(listOf(mr(0, 2, pink), mr(3, 5, pink)), marksOf(mr(0, 2, pink), mr(3, 5, pink)))
    }

    @Test fun `no two highlights of different colors overlap after normalize`() {
        val out = marksOf(mr(0, 6, pink), mr(2, 9, blue), mr(1, 4, Mark.Highlight(HighlightColor.Mint)), mr(5, 10, Mark.Highlight(HighlightColor.Orange)))
            .filter { it.mark is Mark.Highlight }
        for (i in 0 until 10) assertEquals(true, out.count { i >= it.start && i < it.end } <= 1, "symbol $i in $out")
    }

    @Test fun `a highlight keeps the blanks at its edges`() {
        val t = (norm(body("ab cd ef", mr(2, 6, pink))).single() as NoteBlock.Text).content
        assertEquals(listOf(mr(2, 6, pink)), t.marks)
        assertEquals(listOf(mr(0, 3, pink)), (norm(body("   ", mr(0, 3, pink))).single() as NoteBlock.Text).content.marks)
        assertEquals(listOf(mr(1, 2, Mark.Bold)), (norm(body(" a ", mr(0, 3, Mark.Bold))).single() as NoteBlock.Text).content.marks)
    }

    @Test fun `a highlight over a part of a code is cut at the code, over the whole code it stays`() {
        val code = mr(3, 7, Mark.Code)
        assertEquals(listOf(mr(0, 3, pink), code), marksOf(code, mr(0, 5, pink)))
        assertEquals(listOf(code, mr(7, 10, pink)), marksOf(code, mr(5, 10, pink)))
        assertEquals(listOf(mr(2, 8, pink), code), marksOf(code, mr(2, 8, pink)))
        assertEquals(listOf(code), marksOf(code, mr(4, 6, pink)))
        assertEquals(listOf(mr(0, 10, pink), code), marksOf(code, mr(0, 10, pink)))
    }

    @Test fun `a highlight boundary inside a surrogate pair moves to the start of the pair`() {
        val doc = body("a😀b", mr(0, 2, pink), mr(2, 4, blue))
        val marks = (norm(doc).single() as NoteBlock.Text).content.marks
        assertEquals(listOf(mr(0, 1, pink), mr(1, 4, blue)), marks)
    }

    @Test fun `highlight sorts after code and before a link on the same range`() {
        val link = Mark.Link("https://a.com")
        assertEquals(listOf(mr(0, 5, Mark.Code), mr(0, 5, pink), mr(0, 5, link)), marksOf(mr(0, 5, link), mr(0, 5, pink), mr(0, 5, Mark.Code)))
    }

    @Test fun `normalize does not drop a highlight and is idempotent`() {
        val d = NoteDoc(listOf(body("ab cd", mr(1, 4, pink), mr(0, 2, Mark.Bold))))
        assertEquals(normalize(d), normalize(normalize(d)))
        assertEquals(true, (normalize(d).blocks.single() as NoteBlock.Text).content.marks.any { it.mark == pink })
    }
}
