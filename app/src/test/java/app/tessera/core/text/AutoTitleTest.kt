package app.tessera.core.text

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoTitleTest {
    @Test fun `picks first non-blank line`() {
        assertEquals("Hello", deriveTitleFromContent("\n  \nHello\nworld"))
    }

    @Test fun `strips heading markers`() {
        assertEquals("Plans", deriveTitleFromContent("# Plans\n- a"))
        assertEquals("Plans", deriveTitleFromContent("## Plans"))
    }

    @Test fun `strips list bullets and checklist boxes`() {
        assertEquals("Buy milk", deriveTitleFromContent("- Buy milk\n- Eggs"))
        assertEquals("Buy milk", deriveTitleFromContent("- [ ] Buy milk"))
        assertEquals("Buy milk", deriveTitleFromContent("- [x] Buy milk"))
    }

    @Test fun `strips inline emphasis and code markers`() {
        assertEquals("Bold plan", deriveTitleFromContent("**Bold** plan"))
        assertEquals("hint text", deriveTitleFromContent("*hint* text"))
        assertEquals("old text", deriveTitleFromContent("~~old~~ text"))
        assertEquals("run gradlew now", deriveTitleFromContent("run `gradlew` now"))
    }

    @Test fun `strips ordered list and quote markers`() {
        assertEquals("First step", deriveTitleFromContent("1. First step\n2. Second"))
        assertEquals("Quoted line", deriveTitleFromContent("> Quoted line"))
    }

    @Test fun `returns empty when content is blank`() {
        assertEquals("", deriveTitleFromContent(""))
        assertEquals("", deriveTitleFromContent("   \n\n"))
    }

    @Test fun `caps title length`() {
        val long = "a".repeat(200)
        assertEquals(120, deriveTitleFromContent(long).length)
    }

    @Test fun `note starting with a table titles from cell text, not pipe markup`() {
        val md = "| Task | Owner |\n| --- | --- |\n| Design | Ann |"
        assertEquals("Task Owner", deriveTitleFromContent(md))
    }

    @Test fun `table sizing metadata comment never becomes the title`() {
        val md = "<!-- tessera:cols=115,264;rows=44,44 -->\n| Task | Owner |\n| --- | --- |"
        assertEquals("Task Owner", deriveTitleFromContent(md))
    }

    @Test fun `formatted table cells and the align key give a plain title`() {
        assertEquals("a", deriveTitleFromContent("| **a** |\n| --- |"))
        assertEquals("Task Owner", deriveTitleFromContent("<!-- tessera:align=cr,ll -->\n| **Task** | <u>Owner</u> |\n| --- | --- |\n| a | b |"))
    }

    @Test fun `angle brackets that are not tags of the note stay in the title`() {
        assertEquals("if a < b and c > d", deriveTitleFromContent("if a < b and c > d"))
        assertEquals("List<String> vs Map<K, V>", deriveTitleFromContent("List<String> vs Map<K, V>"))
    }

    @Test fun `a block marker without text is not the title`() {
        for (md in listOf("# \nHello", "- [ ] \nHello", "> \nHello", "1. \nHello", "---\nHello", "## \n\n- \nHello")) {
            assertEquals(md, "Hello", deriveTitleFromContent(md))
        }
        // a bare `#` is body text in the editor, so it is the title
        assertEquals("#", deriveTitleFromContent("#\nHello"))
    }

    @Test fun `a link is its text and a card is its address`() {
        assertEquals("Read the docs", deriveTitleFromContent("[Read the docs](https://example.com/a)"))
        assertEquals("example.com/a", deriveTitleFromContent("<https://example.com/a>\nsome text"))
        assertEquals("Plans", deriveTitleFromContent("# [Plans](https://example.com)"))
    }
}
