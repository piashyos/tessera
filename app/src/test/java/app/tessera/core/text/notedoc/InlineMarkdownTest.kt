package app.tessera.core.text.notedoc

import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import java.time.Duration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class InlineMarkdownTest {

    private fun marks(vararg m: Triple<Int, Int, Mark>) = m.map { MarkRange(it.first, it.second, it.third) }
    private fun inl(t: String, vararg m: Triple<Int, Int, Mark>) = Inline(t, marks(*m))
    private fun p(s: String) = parseInline(s)
    private fun b(a: Int, e: Int) = Triple(a, e, Mark.Bold)
    private fun i(a: Int, e: Int) = Triple(a, e, Mark.Italic)
    private fun s(a: Int, e: Int) = Triple(a, e, Mark.Strike)

    // ---- delimiter runs (CommonMark flanking, §5.3) ----

    @Test fun `simple emphasis`() {
        assertEquals(inl("bar", i(0, 3)), p("*bar*"))
        assertEquals(inl("bar", b(0, 3)), p("**bar**"))
        assertEquals(inl("bar", Triple(0, 3, Mark.Strike)), p("~~bar~~"))
        assertEquals(inl("bar", Triple(0, 3, Mark.Underline)), p("<u>bar</u>"))
    }

    @Test fun `strong plus emphasis share a range`() =
        assertEquals(inl("x", b(0, 1), i(0, 1)), p("***x***"))

    @Test fun `nested emphasis`() = assertEquals(inl("a b c", i(0, 5), b(2, 3)), p("*a **b** c*"))

    @Test fun `intraword star emphasis`() = assertEquals(inl("foobarbaz", i(3, 6)), p("foo*bar*baz"))

    @Test fun `flanking rules keep stray markers literal`() {
        for (s in listOf("a*\"foo\"*", "2 * 3 * 4", "**\"x\"**a", "* a *", "~~ x ~~", "a ~~ b")) {
            assertEquals(Inline(s), p(s), s)
        }
    }

    @Test fun `one or two tildes strike, three or more and unpaired ones are literal`() {
        assertEquals(inl("x", s(0, 1)), p("~x~"))
        assertEquals(inl("done task", s(0, 4)), p("~done~ task"))
        assertEquals(inl("xyz", s(1, 2)), p("x~y~z"))
        assertEquals(inl("a~b", s(0, 3)), p("~~a~b~~"))
        for (s in listOf("~~~x~~~", "a~~~b", "~5 min", "a ~ b", "x~y", "~~a~", "~a~~", "~/a and ~/b")) assertEquals(Inline(s), p(s), s)
    }

    @Test fun `underscores are literal`() {
        for (s in listOf("_к_", "__ж__", "snake_case_name", "__init__", "_a_ __b__")) assertEquals(Inline(s), p(s), s)
    }

    @Test fun `rule of three`() {
        // CommonMark: *foo**bar* is <em>foo**bar</em>
        assertEquals(inl("foo**bar", i(0, 8)), p("*foo**bar*"))
    }

    @Test fun `unmatched delimiters stay literal inside a match`() =
        assertEquals(inl("a*b c", b(0, 5)), p("**a\\*b c**"))

    // ---- tags ----

    @Test fun `legacy tags`() {
        assertEquals(inl("x", b(0, 1)), p("<b>x</b>"))
        assertEquals(inl("x", i(0, 1)), p("<i>x</i>"))
        assertEquals(inl("x", Triple(0, 1, Mark.Strike)), p("<s>x</s>"))
        assertEquals(inl("x", b(0, 1), Triple(0, 1, Mark.Underline)), p("<u>**x**</u>"))
    }

    @Test fun `tags may hold whitespace edges that normalize trims`() =
        assertEquals(inl(" x ", b(1, 2)), p("<b> x </b>"))

    @Test fun `other tags are literal`() {
        for (s in listOf("<strong>x</strong>", "<em>x</em>", "<del>x</del>", "<strike>x</strike>", "<U>x</U>", "a <fake> tag", "5 < 3 & 7 > 2", "<b>x", "x</b>")) {
            assertEquals(Inline(s), p(s), s)
        }
    }

    @Test fun `unmatched inner tag is literal`() = assertEquals(inl("<i>x y", b(5, 6)), p("<i>x <b>y</b>"))

    // ---- code spans ----

    @Test fun `code spans`() {
        assertEquals(inl("code", Triple(0, 4, Mark.Code)), p("`code`"))
        assertEquals(inl("a`b", Triple(0, 3, Mark.Code)), p("``a`b``"))
        assertEquals(inl("`a", Triple(0, 2, Mark.Code)), p("`` `a ``"))
        assertEquals(inl("a < b && c", Triple(0, 10, Mark.Code)), p("`a < b && c`"))
    }

    @Test fun `code content is literal`() {
        assertEquals(inl("*a* \\* <b>", Triple(0, 10, Mark.Code)), p("`*a* \\* <b>`"))
    }

    @Test fun `unclosed or mismatched backtick runs are literal`() {
        for (s in listOf("`", "``a`", "a ``` b", "`a``")) assertEquals(Inline(s), p(s), s)
    }

    @Test fun `escaped backtick is literal`() = assertEquals(Inline("`a`"), p("\\`a\\`"))

    @Test fun `all-space code content is not stripped`() = assertEquals(Inline(" "), p("` `"))

    @Test fun `other marks inside code are not recognized`() =
        assertEquals(inl("x**a**y", Triple(1, 6, Mark.Code)), p("x`**a**`y"))

    // ---- escapes ----

    @Test fun `escapes before ascii punctuation only`() {
        assertEquals(Inline("*a*"), p("\\*a\\*"))
        assertEquals(Inline("\\a"), p("\\a"))
        assertEquals(Inline("\\"), p("\\"))
        assertEquals(Inline("\\"), p("\\\\"))
        assertEquals(Inline("\\я"), p("\\я"))
        assertEquals(Inline("<b>x</b>"), p("\\<b>x\\</b>"))
    }

    // ---- writing ----

    private fun ser(i: Inline) = serializeInline(i)

    @Test fun `plain text is written as is`() {
        for (s in listOf("2 * 3 * 4", "snake_case_name", "__init__", "a <fake> tag", "5 < 3 & 7 > 2", "~~~", "C:\\Users", "<strong>x</strong>", "**\"x\"**a")) {
            assertEquals(s, ser(Inline(s)), s)
        }
    }

    @Test fun `marks use delimiters`() {
        assertEquals("**a** b", ser(inl("a b", b(0, 1))))
        assertEquals("*a*", ser(inl("a", i(0, 1))))
        assertEquals("~~a~~", ser(inl("a", Triple(0, 1, Mark.Strike))))
        assertEquals("<u>a</u>", ser(inl("a", Triple(0, 1, Mark.Underline))))
        assertEquals("x`a`", ser(inl("xa", Triple(1, 2, Mark.Code))))
    }

    @Test fun `delimiters failing the re-parse switch to tags and escapes`() {
        assertEquals("<b>\"x\"</b>a", ser(inl("\"x\"a", b(0, 3))))
        assertEquals("\\*\\*x\\*\\* <b>y</b>", ser(inl("**x** y", b(6, 7))))
        assertEquals("a\\\\\\*<i>b</i>", ser(inl("a\\*b", i(3, 4))))
        assertEquals("\\<u>x\\</u> <i>y</i>", ser(inl("<u>x</u> y", i(9, 10))))
    }

    @Test fun `fallback escapes backslash star tilde backtick angle bracket`() {
        val text = "\\*~`<[ x"
        val d = inl(text, b(7, 8))
        val md = ser(d)
        assertEquals("\\\\\\*\\~\\`\\<\\[ <b>x</b>", md)
        assertEquals(d, p(md))
    }

    @Test fun `overlapping marks are written nested and read back`() {
        val d = inl("abcdef", b(0, 4), i(2, 6))
        assertEquals(normalizeInline(d), p(ser(d)))
        val d2 = inl("abc", Triple(0, 3, Mark.Underline), b(0, 1), i(1, 2), Triple(2, 3, Mark.Strike))
        assertEquals(normalizeInline(d2), p(ser(d2)))
    }

    @Test fun `marks are normalized before writing`() {
        assertEquals("**a b**", ser(inl("a b", b(0, 1), b(1, 3))))
        assertEquals("**a** b", ser(inl("a b", b(0, 2))))
    }

    @Test fun `bold words around punctuation keep the delimiters`() =
        assertEquals("**a**, **b**", ser(inl("a, b", b(0, 1), b(3, 4))))

    @Test fun `literal single tildes that would pair are escaped and lone ones are not`() {
        assertEquals("x\\~y z\\~w", ser(Inline("x~y z~w")))
        assertEquals("~5 min", ser(Inline("~5 min")))
    }

    @Test fun `accept callback may reject the primary form`() {
        val md = serializeInline(inl("a", b(0, 1))) { !it.contains("**") }
        assertEquals("<b>a</b>", md)
    }

    // ---- legacy emphasis (Aztec-era stored forms) ----

    @Test fun `blanks on the inner side of a pair move outside`() {
        assertEquals(inl("bold text", b(0, 4)), p("**bold **text"))
        assertEquals(inl(" bold", b(1, 5)), p("** bold**"))
        assertEquals(inl("s x", Triple(0, 1, Mark.Strike)), p("~~s ~~x"))
        assertEquals(inl("a b", i(0, 1)), p("*a *b"))
        assertEquals(inl(" foo bar", b(1, 8)), p("** foo bar**"))
        assertEquals(inl("a  foo bar", i(3, 10)), p("a * foo bar*"))
    }

    @Test fun `a closer and the next opener are not a padded pair`() {
        assertEquals(inl("a, b", b(0, 1), b(3, 4)), p("**a**, **b**"))
        assertEquals(inl("Pros: fast, Cons: slow", b(0, 4), b(12, 16)), p("**Pros**: fast, **Cons**: slow"))
        assertEquals(inl("a (b)", b(0, 1), b(3, 4)), p("**a** (**b**)"))
        assertEquals(inl("a, b", i(0, 1), i(3, 4)), p("*a*, *b*"))
        assertEquals(inl("a, b", s(0, 1), s(3, 4)), p("~~a~~, ~~b~~"))
        assertEquals(inl("ab c", b(0, 1), b(3, 4)), p("**a**b **c**"))
        assertEquals(inl("a, bold text", b(0, 1), b(3, 7)), p("**a**, **bold **text"))
    }

    @Test fun `blanks do not move between runs that make no pair`() {
        for (s in listOf("a**, **b", "a*, *b", "a~~, ~~b")) assertEquals(Inline(s), p(s), s)
    }

    @Test fun `adjacent pairs of one kind merge`() {
        assertEquals(inl("ab", b(0, 2)), p("**a****b**"))
        assertEquals(inl("ab", Triple(0, 2, Mark.Strike)), p("~~a~~~~b~~"))
    }

    @Test fun `legacy pass leaves literals and code alone`() {
        for (s in listOf("2 * 3 * 4", "a ** b ** c", "a ~~ b ~~ c", "****", "x ****y")) assertEquals(Inline(s), p(s), s)
        assertEquals(inl("** a **", Triple(0, 7, Mark.Code)), p("`** a **`"))
        assertEquals(Inline("** a**"), p("\\*\\* a\\*\\*"))
    }

    @Test fun `star a double star b star is not touched by the legacy pass`() =
        assertEquals(inl("a**b", i(0, 4)), p("*a**b*"))

    // ---- links (link spec §3.2) ----

    private fun lk(url: String, a: Int, e: Int) = Triple(a, e, Mark.Link(url))

    @Test fun `a link in both destination forms`() {
        assertEquals(inl("a", lk("https://b", 0, 1)), p("[a](https://b)"))
        assertEquals(inl("a", lk("https://b", 0, 1)), p("[a](<https://b>)"))
        assertEquals(inl("see a now", lk("https://b/x?y=1#z", 4, 5)), p("see [a](https://b/x?y=1#z) now"))
        assertEquals(inl("a b", lk("https://b/c", 0, 1), lk("https://d", 2, 3)), p("[a](https://b/c) [b](https://d)"))
    }

    @Test fun `parentheses in the destination`() {
        assertEquals(inl("a", lk("https://x/(a)b", 0, 1)), p("[a](https://x/(a)b)"))
        assertEquals(inl("a", lk("https://x/a)b(", 0, 1)), p("[a](<https://x/a)b(>)"))
        assertEquals("[a](https://x/(a)b)", ser(inl("a", lk("https://x/(a)b", 0, 1))))
        assertEquals("[a](<https://x/a)b(>)", ser(inl("a", lk("https://x/a)b(", 0, 1))))
        assertEquals("[a](<https://x/a(b>)", ser(inl("a", lk("https://x/a(b", 0, 1))))
    }

    @Test fun `the destination is not markup`() {
        for (url in listOf("https://x/**a****b**", "https://x/~~a~~", "https://u_v/%60c%60/", "https://x/a\\b", "https://x/*a")) {
            val md = "[a](<$url>)"
            assertEquals(inl("a", lk(url, 0, 1)), p(md), md)
            assertEquals(inl("a", lk(url, 0, 1)), p("[a]($url)"), url)
            assertEquals(inl("a", lk(url, 0, 1)), p(ser(inl("a", lk(url, 0, 1)))), url)
        }
        // the legacy pass must not touch the address: `**a****b**` stays
        assertEquals("[a](https://x/**a****b**)", ser(inl("a", lk("https://x/**a****b**", 0, 1))))
    }

    @Test fun `other marks and code inside a link`() {
        assertEquals(inl("bold c", b(0, 4), lk("https://x", 0, 6)), p("[**bold** c](https://x)"))
        assertEquals(inl("a code", lk("https://x", 0, 6), Triple(2, 6, Mark.Code)), p("[a `code`](https://x)"))
        assertEquals(inl("a b", i(0, 3), lk("https://x", 0, 3)), p("*[a b](https://x)*"))
        assertEquals(inl("x link y", b(0, 8), lk("https://x", 2, 6)), p("**x [link](https://x) y**"))
    }

    @Test fun `a mark that crosses the link edge`() {
        val doc = inl("ab cd", b(0, 4), lk("https://x", 2, 5))
        assertEquals(normalizeInline(doc), p(ser(doc)), ser(doc))
    }

    @Test fun `link brackets pair by balance, escapes and code do not count`() {
        assertEquals(inl("a [b](https://u1)", lk("https://u2", 0, 17)), p("[a [b](https://u1)](https://u2)"))
        assertEquals(inl("[a b", lk("https://u1", 3, 4)), p("[a [b](https://u1)"))
        assertEquals(inl("a [b]", lk("https://x", 0, 5)), p("[a \\[b\\]](https://x)"))
        assertEquals(inl("a ]b", lk("https://x", 0, 4), Triple(2, 3, Mark.Code)), p("[a `]`b](https://x)"))
        assertEquals(inl("!alt", lk("https://x", 1, 4)), p("![alt](https://x)"))
    }

    @Test fun `code binds tighter, an escape makes a literal`() {
        assertEquals(inl("[a](https://b)", Triple(0, 14, Mark.Code)), p("`[a](https://b)`"))
        assertEquals(Inline("[a](https://b)"), p("\\[a](https://b)"))
        assertEquals(Inline("[a](https://b)"), p("[a\\](https://b)"))
        // the backtick in the address pairs with the one before it: the link never starts
        assertEquals(inl("[a b](https://x/)", Triple(3, 16, Mark.Code)), p("[a `b](https://x/`)"))
        assertEquals(inl(" [a](https://x/)", Triple(1, 15, Mark.Code)), p("` [a](https://x/`)"))
    }

    @Test fun `what is not a link stays literal`() {
        for (s in NoteDocFixtures.oldLinkLiterals.filterNot { it.startsWith("- ") || it.startsWith("> ") || it.startsWith("# ") }) {
            assertEquals(emptyList<MarkRange>(), p(s).marks, s)
            assertEquals(s, p(s).text, s)
        }
    }

    @Test fun `a backtick in the address makes no link, the address of a link has none`() {
        assertEquals(Inline("[a](https://x/`) y"), p("[a](https://x/`) y"), "a raw backtick is text")
        assertEquals("[a](https://x/`)", p("[a](https://x/`)").text)
        assertEquals(inl("a", lk("https://x/%60", 0, 1)), p("[a](https://x/%60)"), "the address with %60 is a link")
    }

    @Test fun `adjacent links to one address merge`() =
        assertEquals(inl("ab", lk("https://x", 0, 2)), p("[a](https://x)[b](https://x)"))

    @Test fun `links are written outermost and read back`() {
        for (doc in listOf(
            inl("a b c", lk("https://x", 2, 3)),
            inl("ab cd", b(0, 4), lk("https://x", 2, 5)),
            inl("ab cd", i(1, 5), lk("https://x", 0, 2), lk("https://y", 3, 5)),
            inl("x [y] z", lk("https://x", 0, 7)),
            inl("a\\", lk("https://x", 0, 2)),
            inl("a code", lk("https://x", 0, 6), Triple(2, 6, Mark.Code)),
            inl("[a](https://b)"),
            inl("a]b[c"),
            inl("before [a](https://b)", lk("https://x", 0, 6)),
        )) {
            val md = ser(doc)
            assertEquals(normalizeInline(doc), p(md), "<$md>")
        }
    }

    @Test fun `link text brackets are always escaped`() {
        assertEquals("[x \\[y\\] z](https://x)", ser(inl("x [y] z", lk("https://x", 0, 7))))
        assertEquals("a [b](https://x)]", ser(inl("a b]", lk("https://x", 2, 3))))
    }

    @Test fun `literal link-looking text is written escaped`() {
        assertEquals("\\[a\\](https://b)", ser(Inline("[a](https://b)")))
        assertEquals("[a](b)", ser(Inline("[a](b)")))
        assertEquals("\\[a\\](https://b) [c](https://d)", ser(inl("[a](https://b) c", lk("https://d", 15, 16))))
        assertEquals("[x] and a]", ser(Inline("[x] and a]")))
    }

    @Test fun `fallback form writes a link and escapes brackets`() {
        val doc = inl("ab", b(0, 1), lk("https://x", 0, 2))
        assertEquals("[<b>a</b>b](https://x)", serializeInline(doc) { !it.contains("**") })
        assertEquals(normalizeInline(doc), p("[<b>a</b>b](https://x)"))
        assertEquals("\\[a\\]\\*", serializeInline(Inline("[a]*")) { !it.contains("[a]*") })
    }

    @Test fun `a mark that covers the whole link stays open over it`() {
        assertEquals("**a [b](https://u)**", ser(inl("a b", b(0, 3), lk("https://u", 2, 3))))
        assertEquals("**[a](https://u) b**", ser(inl("a b", b(0, 3), lk("https://u", 0, 1))))
        assertEquals("*one **two** three*", ser(inl("one two three", i(0, 13), b(4, 7))))
        assertEquals("**one [two](https://x) three**", ser(inl("one two three", b(0, 13), lk("https://x", 4, 7))))
        assertEquals("**a [b](https://u)** c", ser(inl("a b c", b(0, 3), lk("https://u", 2, 3))))
    }

    @Test fun `a mark inside a link stays inside, one that crosses an edge closes and opens again`() {
        assertEquals("[a **b** c](https://u)", ser(inl("a b c", lk("https://u", 0, 5), b(2, 3))))
        val crossing = listOf(inl("ab cd", b(0, 4), lk("https://u", 3, 5)), inl("ab cd", b(3, 5), lk("https://u", 0, 4)), inl("ab cd ef", i(0, 7), lk("https://u", 3, 5), b(4, 8)))
        for (d in crossing) assertEquals(normalizeInline(d), p(ser(d)), ser(d))
    }

    private fun hl(c: HighlightColor, a: Int, e: Int) = Triple(a, e, Mark.Highlight(c))
    private fun tag(c: HighlightColor) = "<mark class=\"${c.cssClass}\">"

    @Test fun `every color is read and written in the canonical record`() {
        for (c in HighlightColor.entries) {
            val md = "${tag(c)}x</mark>"
            assertEquals(inl("x", hl(c, 0, 1)), p(md))
            assertEquals(md, ser(inl("x", hl(c, 0, 1))))
        }
    }

    @Test fun `a highlight keeps blanks at its edges and is not a strike`() {
        val d = inl(" a b ", hl(HighlightColor.Pink, 0, 5))
        assertEquals("<mark class=\"pink\"> a b </mark>", ser(d))
        assertEquals(d, p(ser(d)))
        assertEquals(inl("  ", hl(HighlightColor.Blue, 0, 2)), p("<mark class=\"blue\">  </mark>"))
    }

    @Test fun `highlights around and inside other marks, links and code read back`() {
        val pink = HighlightColor.Pink
        val docs = listOf(
            inl("ab cd", hl(pink, 0, 5), b(1, 3)),
            inl("ab cd", hl(pink, 1, 4), b(0, 2), i(3, 5)),
            inl("ab cd", b(0, 5), hl(pink, 1, 4)),
            inl("ab cd", hl(pink, 0, 5), Triple(1, 3, Mark.Code)),
            inl("ab cd", hl(pink, 0, 5), Triple(0, 2, Mark.Link("https://u"))),
            inl("ab cd", Triple(0, 5, Mark.Link("https://u")), hl(pink, 1, 3)),
            inl("ab cd", hl(pink, 0, 2), hl(HighlightColor.Blue, 2, 5)),
            inl("ab cd", hl(pink, 0, 3), Triple(1, 5, Mark.Underline)),
            inl("ab cd", hl(pink, 0, 3), s(2, 5)),
            inl("a b", hl(pink, 0, 3), Triple(0, 3, Mark.Underline), b(0, 3), i(0, 3), s(0, 3)),
        )
        for (d in docs) {
            val n = normalizeInline(d)
            assertEquals(n, p(ser(d)), ser(d))
            assertEquals(ser(d), ser(p(ser(d))), ser(d))
        }
    }

    @Test fun `a highlight is written outside the underline and the other marks`() {
        val pink = HighlightColor.Pink
        assertEquals("<mark class=\"pink\"><u>ab</u></mark>", ser(inl("ab", hl(pink, 0, 2), Triple(0, 2, Mark.Underline))))
        assertEquals("<mark class=\"pink\">**ab**</mark>", ser(inl("ab", hl(pink, 0, 2), b(0, 2))))
        assertEquals("<mark class=\"pink\">~~ab~~</mark>", ser(inl("ab", hl(pink, 0, 2), s(0, 2))))
    }

    @Test fun `only the canonical tag is a highlight, the rest is literal text`() {
        val literals = listOf(
            "<mark>x</mark>", "<mark class=\"yellow\">x</mark>", "<mark class=\"pink\" id=\"a\">x</mark>", "<mark id=\"a\" class=\"pink\">x</mark>",
            "<MARK class=\"pink\">x</MARK>", "<mark class='pink'>x</mark>", "<mark  class=\"pink\">x</mark>", "<mark class=\"Pink\">x</mark>",
            "<mark class=\"pink\"x</mark>", "<mark class=\"pink\" >x</mark>", "<mark class=\"\">x</mark>", "<mark class=pink>x</mark>",
            "<mark class=\"pink\">x", "x</mark>", "</mark>x<mark class=\"pink\">", "<mark class=\"pink\">", "</mark>", "<mark", "<mark class=\"pink",
        )
        for (md in literals) {
            val read = p(md)
            assertEquals(md, read.text, "visible text of <$md>")
            assertEquals(emptyList<MarkRange>(), read.marks, "marks of <$md>")
            assertEquals(read, p(ser(read)), "reread of <$md>")
        }
        assertEquals(inl("<mark class=\"yellow\">x</mark>"), p("<mark class=\"yellow\">x</mark>"))
    }

    @Test fun `an unmatched tag with an attribute comes back whole and with its source length`() {
        val md = "a <mark class=\"pink\">b <mark class=\"blue\">c"
        assertEquals(inl(md), p(md))
        assertEquals(inl(md), p(ser(p(md))))
        assertEquals(inl("a <mark class=\"pink\">b <mark class=\"blue\">c"), p("a \\<mark class=\"pink\">b \\<mark class=\"blue\">c"))
        assertEquals(inl("<mark class=\"pink\">"), p("\\<mark class=\"pink\">"))
        assertEquals(inl("x</mark>y"), p("x</mark>y"))
    }

    @Test fun `a mark tag opened inside an open mark tag makes the whole construction literal`() {
        val pink = tag(HighlightColor.Pink)
        val blue = tag(HighlightColor.Blue)
        val inputs = listOf(
            "${pink}a${blue}b</mark>c</mark>",
            "${pink}a${pink}b</mark>c</mark>",
            "${pink}a${blue}b${pink}c</mark>d</mark>e</mark>",
            "${pink}a${blue}b</mark>c",
            "${pink}a${blue}b",
            "x ${pink}a<b>${blue}b</b></mark>c</mark> y",
        )
        for (md in inputs) {
            val read = p(md)
            assertEquals(emptyList<MarkRange>(), read.marks.filter { it.mark is Mark.Highlight }, md)
            assertEquals(read, p(ser(read)), md)
        }
        for (md in inputs.take(5)) {
            assertEquals(inl(md), p(md), md)
        }
        assertEquals("x ${pink}a${blue}b</mark>c</mark> y", p(inputs.last()).text)
    }

    @Test fun `a nested construction next to an ordinary pair leaves the pair colored`() {
        val pink = tag(HighlightColor.Pink)
        val blue = tag(HighlightColor.Blue)
        val md = "${pink}x</mark> ${pink}a${blue}b</mark>c</mark>"
        val read = p(md)
        assertEquals("x ${pink}a${blue}b</mark>c</mark>", read.text)
        assertEquals(listOf(MarkRange(0, 1, Mark.Highlight(HighlightColor.Pink))), read.marks)
        assertEquals(read, p(ser(read)))
        val after = "${pink}a${blue}b</mark>c</mark> ${blue}y</mark>"
        val read2 = p(after)
        assertEquals("${pink}a${blue}b</mark>c</mark> y", read2.text)
        assertEquals(listOf(MarkRange(read2.text.length - 1, read2.text.length, Mark.Highlight(HighlightColor.Blue))), read2.marks)
        assertEquals(read2, p(ser(read2)))
    }

    @Test fun `other tags next to a nested mark construction are read as before`() {
        val pink = tag(HighlightColor.Pink)
        val blue = tag(HighlightColor.Blue)
        val read = p("<u>a ${pink}b${blue}c</mark>d</mark> e</u>")
        assertEquals(listOf(MarkRange(0, read.text.length, Mark.Underline)), read.marks)
        assertEquals("a ${pink}b${blue}c</mark>d</mark> e", read.text)
        assertEquals(read, p(ser(read)))
    }

    @Test fun `a foreign closing tag inside a highlight stays literal`() {
        val read = p("${tag(HighlightColor.Pink)}a</b>b</mark>")
        assertEquals(listOf(MarkRange(0, 6, Mark.Highlight(HighlightColor.Pink))), read.marks)
        assertEquals("a</b>b", read.text)
        assertEquals(read, p(ser(read)))
    }

    @Test fun `a typed tag literal is written escaped and read back as text`() {
        val d = inl("<mark class=\"pink\">x</mark>")
        val md = ser(d)
        assertEquals("\\<mark class=\"pink\">x\\</mark>", md)
        assertEquals(d, p(md))
    }

    @Test fun `the fallback form of a paragraph with a highlight and literal star, backslash and angle bracket reads back`() {
        val pink = HighlightColor.Pink
        val docs = listOf(
            inl("*x* y<z\\w", hl(pink, 0, 3)),
            inl("a*b*c", hl(pink, 0, 5), b(1, 4)),
            inl("**a** <b> \\ `q`", hl(HighlightColor.Mint, 2, 9), s(0, 6)),
            inl("*a* b", hl(pink, 0, 5), i(2, 5)),
            inl("~x~ <u> \\\\", hl(HighlightColor.Blue, 1, 6), Triple(0, 9, Mark.Underline)),
        )
        for (d in docs) {
            val md = ser(d)
            assertEquals(normalizeInline(d), p(md), md)
            assertEquals(true, !md.contains("</m>"), md)
        }
        val md = ser(inl("*x* y<z\\w", hl(pink, 0, 3)))
        assertEquals("<mark class=\"pink\">\\*x\\*</mark> y\\<z\\\\w", md)
    }

    @Test fun `the fallback close token of a highlight is the mark close tag`() {
        val d = inl("*a* b", hl(HighlightColor.Orange, 0, 3), b(0, 1))
        val md = ser(d)
        assertEquals(true, md.contains("</mark>"), md)
        assertEquals(normalizeInline(d), p(md), md)
    }

    @Test fun `ten thousand highlights and ten thousand open tags are read and written in linear time`() {
        val many = (0 until 10_000).joinToString(" ") { "${tag(HighlightColor.entries[it % 5])}a$it</mark>" }
        assertTimeoutPreemptively(Duration.ofSeconds(2)) {
            val read = p(many)
            assertEquals(10_000, read.marks.size)
            assertEquals(many, ser(read))
            assertEquals(read, p(ser(read)))
        }
        val open = tag(HighlightColor.Pink).repeat(10_000)
        assertTimeoutPreemptively(Duration.ofSeconds(2)) {
            val read = p(open)
            assertEquals(open, read.text)
            assertEquals(emptyList<MarkRange>(), read.marks)
            assertEquals(read, p(ser(read)))
        }
    }
}
