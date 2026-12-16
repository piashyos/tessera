package app.tessera.core.text.notedoc

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** §5.3 fixed point on random documents (fixed seed, no dependencies). */
class NoteMarkdownPropertyTest {

    // NOTEDOC_PROPERTY_COUNT raises the number of documents for a long local run
    private val count = System.getenv("NOTEDOC_PROPERTY_COUNT")?.toIntOrNull() ?: 6000
    private val docs = NoteDocFixtures.randomDocs(seed = 20261106, count = count, links = true)

    @Test fun `parse of serialize is the normalized document, and the record is stable`() {
        assertTrue(docs.size >= 2000)
        for (doc in docs) {
            val md = NoteMarkdown.serialize(doc)
            val expected = normalize(doc)
            val back = NoteMarkdown.parse(md)
            assertEquals(expected, back, "parse(serialize(doc)) != normalize(doc)\ndoc = $doc\nmd = <$md>")
            assertEquals(md, NoteMarkdown.serialize(back), "serialize is not stable\ndoc = $doc\nmd = <$md>")
            assertEquals(expected, normalize(expected), "normalize is not idempotent\ndoc = $doc")
        }
    }

    @Test fun `generator reaches the interesting shapes`() {
        fun any(p: (NoteBlock) -> Boolean) = docs.any { d -> d.blocks.any(p) }
        assertTrue(any { it is NoteBlock.Table })
        assertTrue(any { it is NoteBlock.Image })
        assertTrue(any { it is NoteBlock.Divider })
        assertTrue(any { it is NoteBlock.LinkCard })
        assertTrue(docs.any { d -> d.blocks.any { it is NoteBlock.LinkCard && normalize(NoteDoc(listOf(it))).blocks.single() == it } })
        assertTrue(any { it is NoteBlock.Text && it.content.marks.any { m -> m.mark is Mark.Link } })
        // a link that survives normalization, one with parentheses in the address, one around other marks
        val kept = docs.flatMap { normalize(it).blocks }.filterIsInstance<NoteBlock.Text>().flatMap { b -> b.content.marks.filter { it.mark is Mark.Link } }
        assertTrue(kept.any { (it.mark as Mark.Link).url.let { u -> "(" in u || ")" in u } })
        assertTrue(kept.size > 200)
        assertTrue(any { it is NoteBlock.Text && it.kind == ParagraphKind.Mono })
        assertTrue(any { it is NoteBlock.Text && it.content.marks.any { m -> m.mark == Mark.Code } && it.content.text.contains('`') })
        assertTrue(docs.any { d -> d.blocks.zipWithNext().any { (a, b) -> a is NoteBlock.Table && b is NoteBlock.Text && b.kind == ParagraphKind.Body } })
        assertTrue(docs.any { d -> d.blocks.zipWithNext().any { (a, b) -> a is NoteBlock.Table && b is NoteBlock.Table } })
        for (level in 0..4) assertTrue(any { it is NoteBlock.Text && (it.kind as? ParagraphKind.ListItem)?.level == level })
        for (t in ListType.entries) assertTrue(any { it is NoteBlock.Text && (it.kind as? ParagraphKind.ListItem)?.type == t })
    }

    @Test fun `any markdown parses to a canonical document`() {
        val rnd = kotlin.random.Random(5)
        repeat(3000) {
            val md = List(rnd.nextInt(1, 6)) { NoteDocFixtures.randomText(rnd, links = true) }.joinToString("\n")
            val doc = NoteMarkdown.parse(md)
            assertEquals(doc, normalize(doc), md)
            assertEquals(doc, NoteMarkdown.parse(NoteMarkdown.serialize(doc)), "<$md>")
        }
    }

    @Test fun `generator reaches highlights of every color with blanks at the edges`() {
        val kept = docs.flatMap { normalize(it).blocks }.filterIsInstance<NoteBlock.Text>().flatMap { b -> b.content.marks.filter { it.mark is Mark.Highlight }.map { b.content.text to it } }
        for (c in HighlightColor.entries) assertTrue(kept.any { (_, m) -> m.mark == Mark.Highlight(c) }, "no kept highlight of $c")
        assertTrue(kept.size > 200)
        assertTrue(kept.any { (t, m) -> t[m.start] == ' ' || t[m.end - 1] == ' ' })
    }
}
