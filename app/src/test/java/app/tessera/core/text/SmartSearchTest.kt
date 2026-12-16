package app.tessera.core.text

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SmartSearchTest {

    private fun score(title: String, body: String, query: String, tags: List<String> = emptyList()) =
        matchScore(title, body, tags, searchTerms(query))

    @Test
    fun `matches across Cyrillic case (different registers)`() {
        assertNotNull(score(title = "Свадьба", body = "", query = "свадьба"))
        assertNotNull(score(title = "свадьба", body = "", query = "СВАДЬБА"))
    }

    @Test
    fun `matches across Latin case`() {
        assertNotNull(score(title = "Meeting Notes", body = "", query = "meeting"))
        assertNotNull(score(title = "meeting notes", body = "", query = "NOTES"))
    }

    @Test
    fun `is diacritic-insensitive`() {
        assertNotNull(score(title = "Café résumé", body = "", query = "cafe resume"))
        // Russian ё folds to е
        assertNotNull(score(title = "Ёлка", body = "", query = "елка"))
    }

    @Test
    fun `prefix and substring match`() {
        assertNotNull(score(title = "Свадьба", body = "", query = "свад"))
        assertNotNull(score(title = "", body = "планирование бюджета", query = "бюдж"))
    }

    @Test
    fun `tolerates typos on longer terms`() {
        // transposition / missing letter in an 7-char word (budget 2)
        assertNotNull(score(title = "Свадьба", body = "", query = "свадба"))
        assertNotNull(score(title = "Свадьба", body = "", query = "свдьба"))
        // Latin typo
        assertNotNull(score(title = "Groceries", body = "", query = "grocries"))
    }

    @Test
    fun `does not fuzzy-match very short terms`() {
        // 3-char term, budget 0 → must be exact/substring, not fuzzy
        assertNull(score(title = "cat", body = "", query = "dog"))
    }

    @Test
    fun `multi-word query requires all terms to match`() {
        assertNotNull(score(title = "Wedding budget", body = "restaurant and dress", query = "wedding dress"))
        assertNull(score(title = "Wedding budget", body = "restaurant", query = "wedding holiday"))
    }

    @Test
    fun `unrelated query does not match`() {
        assertNull(score(title = "Свадьба", body = "ресторан платье", query = "автомобиль"))
    }

    @Test
    fun `title hits outrank body hits`() {
        val titleHit = score(title = "Kotlin", body = "nothing here", query = "kotlin")!!
        val bodyHit = score(title = "nothing here", body = "Kotlin", query = "kotlin")!!
        assertTrue(titleHit > bodyHit, "title match should score higher than body match")
    }

    @Test
    fun `exact match outranks fuzzy match`() {
        val exact = score(title = "Groceries", body = "", query = "groceries")!!
        val fuzzy = score(title = "Groceries", body = "", query = "grocries")!!
        assertTrue(exact > fuzzy, "exact match should score higher than a typo match")
    }

    @Test
    fun `empty query terms list scores zero (no filtering)`() {
        assertEquals(0, matchScore("anything", "anything", emptyList(), emptyList()))
        assertTrue(searchTerms("   ").isEmpty())
    }

    @Test
    fun `withinEditDistance respects the budget`() {
        assertTrue(withinEditDistance("svadba", "svadьba".lowercase(), 2))
        assertTrue(withinEditDistance("kitten", "sitten", 1))
        assertEquals(false, withinEditDistance("kitten", "sitting", 1))
        assertEquals(false, withinEditDistance("abc", "xyz", 0))
    }

    @Test
    fun `finds the text of a link and its address in the raw content`() {
        val body = "see [the docs](https://example.com/guide) and\n<https://other.org/page>"
        assertNotNull(score(title = "", body = body, query = "docs"))
        assertNotNull(score(title = "", body = body, query = "example guide"))
        assertNotNull(score(title = "", body = body, query = "other.org"))
    }

    private val markedBody = "<mark class=\"pink\">tree</mark> and <mark class=\"mint\">leaf</mark> <mark class=\"purple\">one</mark> <mark class=\"orange\">two</mark> <mark class=\"blue\">three</mark>"

    @Test
    fun `finds a note by the highlighted text`() {
        assertNotNull(score(title = "", body = markedBody, query = "tree"))
        assertNotNull(score(title = "", body = markedBody, query = "leaf"))
    }

    @Test
    fun `a tag does not break a word`() {
        assertNotNull(score(title = "", body = "слово<mark class=\"pink\">часть</mark>", query = "словочасть"))
        assertNotNull(score(title = "", body = "ab<mark class=\"blue\">cd</mark>ef", query = "abcdef"))
    }

    @Test
    fun `the markup of a highlight is no match`() {
        for (q in listOf("pink", "mint", "mark", "class", "park", "glass", "marks", "pinky", "purple", "orange", "blue")) {
            assertNull(score(title = "", body = markedBody, query = q), q)
        }
    }

    @Test
    fun `an unknown mark tag is visible text and is searched`() {
        val body = "<mark class=\"yellow\">tree</mark>"
        assertNotNull(score(title = "", body = body, query = "yellow"))
        assertNotNull(score(title = "", body = body, query = "mark"))
        assertNotNull(score(title = "", body = "<mark>tree</mark>", query = "mark"))
    }

    private fun found(body: String, query: String) = score(title = "", body = body, query = query) != null

    @Test
    fun `an unclosed canonical mark tag is searched as text`() {
        assertTrue(found("a <mark class=\"pink\">b", "pink"))
    }

    @Test
    fun `a mark tag does not pair across lines`() {
        val open = "<mark class=\"pink\">a\n<mark class=\"blue\">b</mark>"
        assertTrue(found(open, "pink"))
        assertTrue(!found(open, "blue"))
        assertTrue(found("<mark class=\"pink\">a\nb</mark>", "pink"))
        assertTrue(found("<mark class=\"pink\">a\nb</mark>", "mark"))
    }

    @Test
    fun `an escaped mark tag and one in a code span are searched as text`() {
        assertTrue(found("\\<mark class=\"pink\">x\\</mark>", "pink"))
        assertTrue(found("`<mark class=\"pink\">x</mark>`", "pink"))
    }

    @Test
    fun `a mark tag in a fence is searched as text`() {
        assertTrue(found("```\n<mark class=\"pink\">x</mark>\n```", "pink"))
        assertTrue(!found("<mark class=\"pink\">x</mark>", "pink"))
    }

    @Test
    fun `a mark tag does not pair across table cells`() {
        assertTrue(found("| <mark class=\"pink\">a | b</mark> |", "pink"))
        assertTrue(!found("| <mark class=\"pink\">a</mark> | b |", "pink"))
    }

    @Test
    fun `a nested mark construction is searched whole`() {
        val md = "<mark class=\"pink\">x<mark class=\"blue\">y</mark>z</mark>"
        assertTrue(found(md, "pink"))
        assertTrue(found(md, "blue"))
        assertTrue(found(md, "mark"))
        assertTrue(found("<mark class=\"pink\">a <mark class=\"blue\">b</mark>", "blue"))
    }

    @Test
    fun `the address of a link is still searched`() {
        assertTrue(found("[x](https://q.com/a)", "q.com"))
        assertTrue(found("<mark class=\"pink\">z</mark> [x](https://q.com/a)", "q.com"))
        assertTrue(found("<u>word</u>", "word"))
    }

    @Test
    fun `a body without a mark tag is searched as it is`() {
        val bodies = listOf(
            "<b>bold</b> and <u>under</u>",
            "\\<b> tag",
            "```\n<u>x</u>\n```",
            "| <b>a</b> | b |\n|---|---|",
            "[x](https://q.com/a) <i>it</i>",
        )
        for (b in bodies) assertEquals(b, searchableBody(b))
        assertTrue(found("\\<b> tag", "b"))
        assertTrue(found("<u>word</u>", "u"))
    }

    @Test
    fun `only the lines with a mark tag outside a fence are read by the editor`() {
        val body = "<b>x</b> <mark class=\"pink\">y</mark>\n\\<b> tag\n```\n<mark class=\"pink\">z</mark>\n```"
        val lines = searchableBody(body).split("\n")
        assertEquals("x y", lines[0])
        assertEquals("\\<b> tag", lines[1])
        assertEquals("<mark class=\"pink\">z</mark>", lines[3])
        assertTrue(found(body, "b"))
    }
}
