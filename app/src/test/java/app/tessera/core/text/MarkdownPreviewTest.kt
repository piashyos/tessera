package app.tessera.core.text

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MarkdownPreviewTest {

    @Test
    fun `empty markdown maps to empty`() {
        assertEquals("", markdownToPreviewPlainText(""))
    }

    @Test
    fun `plain paragraph survives unchanged`() {
        assertEquals("Just some text.", markdownToPreviewPlainText("Just some text."))
    }

    @Test
    fun `h1 marker is stripped`() {
        assertEquals("Title", markdownToPreviewPlainText("# Title"))
    }

    @Test
    fun `h2 marker is stripped`() {
        assertEquals("Subtitle", markdownToPreviewPlainText("## Subtitle"))
    }

    @Test
    fun `bullet marker is stripped`() {
        assertEquals("item one", markdownToPreviewPlainText("- item one"))
    }

    @Test
    fun `unchecked task marker is stripped`() {
        assertEquals("buy milk", markdownToPreviewPlainText("- [ ] buy milk"))
    }

    @Test
    fun `checked task marker is stripped`() {
        assertEquals("call mom", markdownToPreviewPlainText("- [x] call mom"))
    }

    @Test
    fun `bold inline markers are stripped`() {
        assertEquals("important text", markdownToPreviewPlainText("**important** text"))
    }

    @Test
    fun `italic inline markers are stripped`() {
        assertEquals("hint text", markdownToPreviewPlainText("*hint* text"))
    }

    @Test
    fun `strikethrough inline markers are stripped`() {
        assertEquals("old text", markdownToPreviewPlainText("~~old~~ text"))
    }

    @Test
    fun `html tags are stripped`() {
        assertEquals("bold text", markdownToPreviewPlainText("<b>bold</b> text"))
    }

    @Test
    fun `only the tags of the note dialect are stripped`() {
        assertEquals("u b i s", markdownToPreviewPlainText("<u>u</u> <b>b</b> <i>i</i> <s>s</s>"))
        assertEquals("if a < b and c > d", markdownToPreviewPlainText("if a < b and c > d"))
        assertEquals("List<String> vs Map<K, V>", markdownToPreviewPlainText("List<String> vs Map<K, V>"))
        assertEquals("<strong>x</strong> <br>", markdownToPreviewPlainText("<strong>x</strong> <br>"))
    }

    @Test
    fun `block markers without text are skipped by title and body previews`() {
        val md = "# \n---\n- [ ] \nHello\n> \n***\n1. \n- \nworld"
        assertEquals("Hello", markdownToPreviewPlainText(md))
        assertEquals("world", markdownBodyPreviewPlainText(md))
        assertEquals("#", markdownToPreviewPlainText("#\nHello"))
        assertEquals("---", markdownToPreviewPlainText("```\n---\n```"))
    }

    @Test
    fun `single tilde strikethrough is stripped`() {
        assertEquals("done task", markdownToPreviewPlainText("~done~ task"))
        assertEquals("~5 min, ~/a and ~/b", markdownToPreviewPlainText("~5 min, ~/a and ~/b"))
        assertEquals("~~~x~~~", markdownToPreviewPlainText("~~~x~~~"))
    }

    @Test
    fun `first non-blank line wins, leading blanks skipped`() {
        val md = "\n\n# First heading\nignored second line"
        assertEquals("First heading", markdownToPreviewPlainText(md))
    }

    @Test
    fun `whitespace inside the line is preserved as a single space`() {
        assertEquals("a b c", markdownToPreviewPlainText("a   b\tc"))
    }

    @Test
    fun `combined markers strip cleanly`() {
        assertEquals("bold heading", markdownToPreviewPlainText("# **bold** heading"))
    }

    @Test
    fun `ordered list marker is stripped`() {
        assertEquals("first step", markdownToPreviewPlainText("1. first step"))
        assertEquals("later step", markdownToPreviewPlainText("12. later step"))
    }

    @Test
    fun `inline code backticks are stripped`() {
        assertEquals("run gradlew now", markdownToPreviewPlainText("run `gradlew` now"))
    }

    @Test
    fun `code fence lines are skipped, code text shows`() {
        val md = "```kotlin\nval x = 1\n```\nafter"
        assertEquals("val x = 1", markdownToPreviewPlainText(md))
        assertEquals("after", markdownBodyPreviewPlainText(md))
    }

    @Test
    fun `bold containing a lone asterisk is stripped`() {
        // Regression: "**220 000 * 0.2**" leaked raw markers onto note cards because the
        // bold pattern refused any inner asterisk.
        assertEquals(
            "Откладывать ежемесячно 220 000 * 0.2",
            markdownToPreviewPlainText("Откладывать ежемесячно **220 000 * 0.2**"),
        )
    }

    @Test
    fun `strikethrough containing a lone tilde is stripped`() {
        assertEquals("a ~ b", markdownToPreviewPlainText("~~a ~ b~~"))
    }

    @Test
    fun `lone asterisks between spaces are not italic`() {
        assertEquals("2 * 2 * 2", markdownToPreviewPlainText("2 * 2 * 2"))
    }

    @Test
    fun `multiple bold runs strip independently`() {
        assertEquals("a b c", markdownToPreviewPlainText("**a** b **c**"))
    }

    @Test
    fun `table markup flattens to cell text in title and body previews`() {
        val md = "| Task | Owner |\n| --- | --- |\n| Design | Ann |\nnotes below"
        assertEquals("Task Owner", markdownToPreviewPlainText(md))
        // Body preview: the separator row is dropped, the next content row is cell text.
        assertEquals("Design Ann", markdownBodyPreviewPlainText(md))
    }

    @Test
    fun `table sizing metadata comment is invisible to previews`() {
        val md = "<!-- tessera:cols=115,264;rows=44,44 -->\n| Task | Owner |\n| --- | --- |\n| Design | Ann |"
        assertEquals("Task Owner", markdownToPreviewPlainText(md))
        assertEquals("Design Ann", markdownBodyPreviewPlainText(md))
    }

    @Test
    fun `formatted table cells and the align key show plain text`() {
        val md = "<!-- tessera:cols=115,264;align=lc,rl -->\n| **Task** | <u>Owner</u> |\n| --- | --- |\n| *Design* | ~~Ann~~ |"
        assertEquals("Task Owner", markdownToPreviewPlainText(md))
        assertEquals("Design Ann", markdownBodyPreviewPlainText(md))
        assertEquals("a", markdownToPreviewPlainText("| **a** |\n| --- |"))
    }

    @Test
    fun `image-only note falls back to camera emoji`() {
        assertEquals("📷", markdownToPreviewPlainText("![](tessera-img://abc-123)"))
    }

    @Test
    fun `mixed text and image previews the text with image lines dropped`() {
        val md = "Some text\n![](tessera-img://abc-123)\nmore text"
        val preview = markdownToPreviewPlainText(md)
        assertEquals("Some text", preview)
        assert(!preview.contains("tessera-img")) { "preview leaked raw image ref: $preview" }
        assert(!preview.contains("![")) { "preview leaked raw image markup: $preview" }
    }

    @Test
    fun `backslash before ascii punctuation is an escape and is dropped`() {
        assertEquals("2024. год", markdownToPreviewPlainText("2024\\. год"))
        assertEquals("- text", markdownToPreviewPlainText("\\- text"))
        assertEquals("# not a heading", markdownToPreviewPlainText("\\# not a heading"))
        assertEquals("*not italic* here", markdownToPreviewPlainText("\\*not italic\\* here"))
        assertEquals("a <b> c", markdownToPreviewPlainText("a \\<b> c"))
        assertEquals("C:\\Users \\ end\\", markdownToPreviewPlainText("C:\\Users \\ end\\"))
        assertEquals("a\\b", markdownToPreviewPlainText("a\\\\b"))
    }

    @Test
    fun `backslash stays literal inside code spans and fences`() {
        assertEquals("\\d+\\.", markdownToPreviewPlainText("`\\d+\\.`"))
        assertEquals("a *b* \\d", markdownToPreviewPlainText("a \\*b\\* `\\d`"))
        assertEquals("C\\.x", markdownToPreviewPlainText("```\nC\\.x\n```"))
        assertEquals("in \\* fence", markdownBodyPreviewPlainText("t\n```\nin \\* fence\n```"))
    }

    @Test
    fun `a link shows its text`() {
        assertEquals("see site now", markdownToPreviewPlainText("see [site](https://x.io/a?b=1) now"))
        assertEquals("site", markdownToPreviewPlainText("[site](<https://x.io/a)b>)"))
        assertEquals("site", markdownToPreviewPlainText("[site](https://x.io/(a)b)"))
        assertEquals("bold link", markdownToPreviewPlainText("**bold** [link](https://x.io/**a****b**)"))
        assertEquals("a [b] c", markdownToPreviewPlainText("[a \\[b\\] c](https://x.io)"))
        assertEquals("note", markdownToPreviewPlainText("- [note](https://x.io)"))
    }

    @Test
    fun `text that only looks like a link is kept`() {
        assertEquals("[a](b)", markdownToPreviewPlainText("[a](b)"))
        assertEquals("[x](javascript:alert(1))", markdownToPreviewPlainText("[x](javascript:alert(1))"))
        assertEquals("[a](https://b)", markdownToPreviewPlainText("\\[a](https://b)"))
        assertEquals("[a](https://b)", markdownToPreviewPlainText("```\n[a](https://b)\n```"))
    }

    @Test
    fun `a card line shows its address without the scheme`() {
        assertEquals("example.com/path?q=1", markdownToPreviewPlainText("<https://example.com/path?q=1>"))
        assertEquals("example.com", markdownToPreviewPlainText("<http://example.com>"))
        assertEquals("title", markdownToPreviewPlainText("title\n<https://example.com>"))
        assertEquals("example.com", markdownBodyPreviewPlainText("title\n<https://example.com>"))
        // not a card: the line is text as it is
        assertEquals("<https://example.com>", markdownToPreviewPlainText("- <https://example.com>"))
        assertEquals("a <https://x> b", markdownToPreviewPlainText("a <https://x> b"))
    }

    @Test
    fun `an address of any length does not break the preview`() {
        val long = "https://x.io/" + "b".repeat(200_000)
        // longer than an address may be: not a link, so the text stays as it is; the point is that nothing throws
        assertEquals("[a](", markdownToPreviewPlainText("[a]($long)").take(4))
        assertEquals("[a](", markdownToPreviewPlainText("[a](<$long>)").take(4))
        markdownToPreviewPlainText("[a](https://x.io/" + "(b)".repeat(70_000) + ")")
        deriveTitleFromContent("[note]($long)")
        assertEquals("note", markdownToPreviewPlainText("[note](https://x.io/" + "b".repeat(1500) + ")"))
    }

    @Test
    fun `the preview reads links as the editor does`() {
        assertEquals("[x](https://a@b)", markdownToPreviewPlainText("[x](https://a@b)"))
        assertEquals("[a](https://x)", markdownToPreviewPlainText("`[a](https://x)`"))
        assertEquals("a [b](https://u1)", markdownToPreviewPlainText("[a [b](https://u1)](https://u2)"))
        assertEquals("[a b", markdownToPreviewPlainText("[a [b](https://u1)"))
    }

    @Test
    fun `highlight tags of every color are stripped`() {
        for (c in app.tessera.core.text.notedoc.HighlightColor.entries) {
            assertEquals("a phrase b", markdownToPreviewPlainText("a <mark class=\"${c.cssClass}\">phrase</mark> b"))
        }
        assertEquals("wordpart", markdownToPreviewPlainText("word<mark class=\"pink\">part</mark>"))
        assertEquals("bold in mark", markdownToPreviewPlainText("**bold** <mark class=\"blue\">in</mark> mark"))
        assertEquals("first", markdownBodyPreviewPlainText("title\n<mark class=\"blue\">first</mark>"))
    }

    @Test
    fun `an unknown mark tag stays text`() {
        assertEquals("<mark class=\"yellow\">x</mark>", markdownToPreviewPlainText("<mark class=\"yellow\">x</mark>"))
        assertEquals("a <mark>x</mark>", markdownToPreviewPlainText("a <mark>x</mark>"))
        assertEquals("<MARK class=\"pink\">x</MARK>", markdownToPreviewPlainText("<MARK class=\"pink\">x</MARK>"))
    }

    @Test
    fun `an escaped mark tag is text`() {
        assertEquals("<mark class=\"pink\">x</mark>", markdownToPreviewPlainText("\\<mark class=\"pink\">x\\</mark>"))
    }

    @Test
    fun `an unclosed canonical mark tag is visible text`() {
        assertEquals("a <mark class=\"pink\">b", markdownToPreviewPlainText("a <mark class=\"pink\">b"))
        assertEquals("a</mark> b", markdownToPreviewPlainText("a</mark> b"))
    }

    @Test
    fun `a mark tag does not pair across lines`() {
        val md = "<mark class=\"pink\">a\n<mark class=\"blue\">b</mark>"
        assertEquals("<mark class=\"pink\">a", markdownToPreviewPlainText(md))
        assertEquals("b", markdownBodyPreviewPlainText(md))
        assertEquals("b</mark>", markdownBodyPreviewPlainText("<mark class=\"pink\">a\nb</mark>"))
    }

    @Test
    fun `a mark tag in a code span is text`() {
        assertEquals("<mark class=\"pink\">x</mark>", markdownToPreviewPlainText("`<mark class=\"pink\">x</mark>`"))
    }

    @Test
    fun `a mark tag in a fence is text`() {
        assertEquals("<mark class=\"pink\">x</mark>", markdownToPreviewPlainText("```\n<mark class=\"pink\">x</mark>\n```"))
    }

    @Test
    fun `a mark tag does not pair across table cells`() {
        assertEquals("<mark class=\"pink\">a b</mark>", markdownToPreviewPlainText("| <mark class=\"pink\">a | b</mark> |"))
        assertEquals("a b", markdownToPreviewPlainText("| <mark class=\"pink\">a</mark> | b |"))
    }

    @Test
    fun `a nested mark construction is shown whole`() {
        val md = "<mark class=\"pink\">x<mark class=\"blue\">y</mark>z</mark>"
        assertEquals(md, markdownToPreviewPlainText(md))
        val open = "<mark class=\"pink\">a <mark class=\"blue\">b</mark>"
        assertEquals(open, markdownToPreviewPlainText(open))
    }

    @Test
    fun `a body without a mark tag keeps its preview`() {
        assertEquals("x", markdownToPreviewPlainText("`<u>x</u>`"))
        assertEquals("x link", markdownToPreviewPlainText("<u>x</u> [link](https://q.com/a)"))
    }

    @Test
    fun `a marked line shows the text of the link and the marks of the editor`() {
        assertEquals("see link and bold", markdownToPreviewPlainText("see [link](https://q.com/a) <mark class=\"pink\">and</mark> **bold**"))
    }
}
