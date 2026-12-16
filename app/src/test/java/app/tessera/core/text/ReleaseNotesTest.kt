package app.tessera.core.text

import app.tessera.test.fakes.ReleaseFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesTest {
    private fun blocksText(blocks: List<ReleaseNoteBlock>) = blocks.joinToString("\n") { it.content.text }

    @Test
    fun v0171BodyHasNoRawMarkdown() {
        val text = blocksText(parseReleaseNotes(ReleaseFixtures.V0_17_1_BODY))

        assertFalse(text.contains("**"))
        assertFalse(text.contains("## "))
        assertFalse(text.contains("`"))
        assertFalse(text.contains("]("))
    }

    @Test
    fun v0171BodyHeadingsAreWhatsNewAndFixes() {
        val headings = parseReleaseNotes(ReleaseFixtures.V0_17_1_BODY).filterIsInstance<ReleaseNoteBlock.Heading>()

        assertEquals(listOf("What's new", "Fixes"), headings.map { it.content.text })
    }

    @Test
    fun v0171BodyHasNineBullets() {
        val bullets = parseReleaseNotes(ReleaseFixtures.V0_17_1_BODY).filterIsInstance<ReleaseNoteBlock.Bullet>()

        assertEquals(9, bullets.size)
    }

    @Test
    fun v0171BodyIntroIsAParagraphBeforeTheFirstHeading() {
        val first = parseReleaseNotes(ReleaseFixtures.V0_17_1_BODY).first()

        assertTrue(first is ReleaseNoteBlock.Paragraph)
        assertTrue(first.content.text.startsWith("This release adds photo covers"))
    }

    @Test
    fun v0171BodyBoldSpanSitsOnTheLeadOfABullet() {
        val bullet = parseReleaseNotes(ReleaseFixtures.V0_17_1_BODY)
            .filterIsInstance<ReleaseNoteBlock.Bullet>()
            .first { it.content.text.startsWith("Note covers from Unsplash.") }
        val bold = bullet.content.spans.single { it.style == ReleaseSpanStyle.Bold }

        assertEquals("Note covers from Unsplash.", bullet.content.text.substring(bold.start, bold.end))
    }

    @Test
    fun v0171BodyItalicSpanSitsOnTheAuthor() {
        val bullet = parseReleaseNotes(ReleaseFixtures.V0_17_1_BODY)
            .filterIsInstance<ReleaseNoteBlock.Bullet>()
            .first { it.content.text.startsWith("Photo credit.") }
        val italic = bullet.content.spans.single { it.style == ReleaseSpanStyle.Italic }

        assertEquals("author", bullet.content.text.substring(italic.start, italic.end))
    }

    @Test
    fun v0171BodyDropsTheInstallSection() {
        val text = blocksText(parseReleaseNotes(ReleaseFixtures.V0_17_1_BODY))

        assertFalse(text.contains("Install"))
        assertFalse(text.contains("below and open it"))
        assertFalse(text.contains("tessera-0.17.1.apk"))
    }

    @Test
    fun italicSyntheticBecomesAnItalicSpanOnTheWord() {
        val block = parseReleaseNotes("- *a* b").single()

        val span = block.content.spans.single()
        assertEquals(ReleaseSpanStyle.Italic, span.style)
        assertEquals("a", block.content.text.substring(span.start, span.end))
    }

    @Test
    fun linkBecomesItsTextWithoutAnySpan() {
        val block = parseReleaseNotes("See [GitHub](https://github.com) now").single()

        assertEquals("See GitHub now", block.content.text)
        assertFalse(block.content.text.contains("]("))
        assertTrue(block.content.spans.isEmpty())
    }

    @Test
    fun inlineCodeBecomesPlainText() {
        val block = parseReleaseNotes("- run `tessera` now").single()

        assertEquals("run tessera now", block.content.text)
        assertTrue(block.content.spans.isEmpty())
    }

    @Test
    fun lowercaseInstallHeadingIsHidden() {
        val blocks = parseReleaseNotes("## Notes\n- one\n\n## install\n- two\n- three\n")

        assertEquals(listOf("Notes", "one"), blocks.map { it.content.text })
    }

    @Test
    fun installInTheMiddleHidesOnlyItsOwnSection() {
        val blocks = parseReleaseNotes("## Fixes\n- one\n\n## Install\nDownload it\n- two\n\n## Notes\n- three\n")

        assertEquals(listOf("Fixes", "one", "Notes", "three"), blocks.map { it.content.text })
        assertTrue(blocks[3] is ReleaseNoteBlock.Bullet)
    }

    @Test
    fun bodyOfOnlyInstallIsEmpty() {
        assertTrue(parseReleaseNotes("## Install\nDownload it\n- one\n- two\n").isEmpty())
    }

    @Test
    fun emptyBodyIsEmpty() {
        assertTrue(parseReleaseNotes("").isEmpty())
        assertTrue(parseReleaseNotes("\n\n  \n").isEmpty())
    }

    @Test
    fun consecutiveLinesJoinIntoOneParagraph() {
        val blocks = parseReleaseNotes("first line\nsecond line\n\nnext")

        assertEquals(listOf("first line second line", "next"), blocks.map { it.content.text })
    }

    @Test
    fun paragraphBeforeInstallHeadingIsKept() {
        val blocks = parseReleaseNotes("intro\n## Install\nhidden")

        assertEquals(listOf("intro"), blocks.map { it.content.text })
    }
}
