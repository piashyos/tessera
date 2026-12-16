package app.tessera.core.text

import app.tessera.core.text.notedoc.Mark
import app.tessera.core.text.notedoc.parseInline

enum class ReleaseSpanStyle { Bold, Italic }

data class ReleaseSpan(val start: Int, val end: Int, val style: ReleaseSpanStyle)

data class ReleaseText(val text: String, val spans: List<ReleaseSpan> = emptyList())

sealed interface ReleaseNoteBlock {
    val content: ReleaseText

    data class Heading(override val content: ReleaseText) : ReleaseNoteBlock

    data class Bullet(override val content: ReleaseText) : ReleaseNoteBlock

    data class Paragraph(override val content: ReleaseText) : ReleaseNoteBlock
}

private const val INSTALL_SECTION = "install"
private val HEADING = Regex("^#{1,6}\\s+(.*?)\\s*#*\\s*$")
private val BULLET = Regex("^[-*+]\\s+(.*)$")

fun parseReleaseNotes(body: String): List<ReleaseNoteBlock> {
    val blocks = ArrayList<ReleaseNoteBlock>()
    val paragraph = ArrayList<String>()
    var skippingInstall = false

    fun flushParagraph() {
        if (paragraph.isEmpty()) return
        blocks += ReleaseNoteBlock.Paragraph(readInline(paragraph.joinToString(" ")))
        paragraph.clear()
    }

    for (raw in body.lines()) {
        val line = raw.trim()
        val heading = HEADING.matchEntire(line)
        val isSectionStart = line.startsWith("## ")
        if (isSectionStart) {
            flushParagraph()
            skippingInstall = heading?.groupValues?.get(1)?.equals(INSTALL_SECTION, ignoreCase = true) == true
        }
        if (skippingInstall) continue
        when {
            line.isEmpty() -> flushParagraph()
            heading != null -> {
                flushParagraph()
                blocks += ReleaseNoteBlock.Heading(readInline(heading.groupValues[1]))
            }
            BULLET.matchEntire(line) != null -> {
                flushParagraph()
                blocks += ReleaseNoteBlock.Bullet(readInline(BULLET.matchEntire(line)!!.groupValues[1]))
            }
            else -> paragraph += line
        }
    }
    flushParagraph()
    return blocks
}

private fun readInline(source: String): ReleaseText {
    val inline = parseInline(source)
    val spans = inline.marks.mapNotNull { range ->
        when (range.mark) {
            Mark.Bold -> ReleaseSpan(range.start, range.end, ReleaseSpanStyle.Bold)
            Mark.Italic -> ReleaseSpan(range.start, range.end, ReleaseSpanStyle.Italic)
            else -> null
        }
    }
    return ReleaseText(inline.text, spans)
}
