package app.tessera.core.text

import app.tessera.core.text.markdownblocks.TESSERA_META
import app.tessera.core.text.markdownblocks.parseCells
import app.tessera.core.text.notedoc.DIVIDER
import app.tessera.core.text.notedoc.Mark
import app.tessera.core.text.notedoc.cardLineUrl
import app.tessera.core.text.notedoc.linksAsText
import app.tessera.core.text.notedoc.parseInline

private val BLOCK_PREFIX = Regex("""^\s*(?:#{1,6}\s+|[-*]\s+\[[ xX]?]\s+|[-*+]\s+|>\s+|\d+\.\s+)""")
// Non-greedy with non-space boundaries: content may contain lone markers ("**220 000 * 0.2**"),
// but "2 * 2 * 2" must not be treated as emphasis (openers/closers can't touch whitespace).
private val INLINE_BOLD = Regex("""\*\*(?=\S)(.+?)(?<=\S)\*\*""")
private val INLINE_ITALIC = Regex("""(?<!\*)\*(?=[^\s*])([^*]+?)(?<=\S)\*(?!\*)""")
// One or two tildes (GFM; the mac client writes `~x~`), the closing run as long as the opening one.
private val INLINE_STRIKE = Regex("""(?<!~)(~~?)(?=[^\s~])(.+?)(?<=[^\s~])\1(?!~)""")
private val INLINE_CODE = Regex("""`([^`]+)`""")
// Only the tags of the note dialect: any other `<…>` is text in the editor too ("List<String>", "a < b and c > d").
private val DIALECT_TAG = Regex("""</?[ubis]>""")
private const val MARK_PROBE = "<mark"
private const val FENCE = "```"

internal fun hasMarkTag(s: String) = MARK_PROBE in s

internal fun markedLineText(line: String, withLinkUrls: Boolean): String {
    val trimmed = line.trim()
    val cells = if (trimmed.startsWith("|")) parseCells(trimmed) else null
    val parts = cells ?: listOf(line.replace(BLOCK_PREFIX, ""))
    return parts.joinToString(" ") { part ->
        val inline = parseInline(part)
        if (!withLinkUrls) inline.text
        else inline.text + inline.marks.mapNotNull { (it.mark as? Mark.Link)?.url }.joinToString("") { " $it" }
    }
}

internal fun searchableBody(body: String): String {
    if (!hasMarkTag(body)) return body
    var inFence = false
    return body.lineSequence().joinToString("\n") { line ->
        if (line.trim().startsWith(FENCE)) { inFence = !inFence; line }
        else if (inFence || !hasMarkTag(line)) line
        else markedLineText(line, withLinkUrls = true)
    }
}
private val WHITESPACE = Regex("""\s+""")
// `\` before ASCII punctuation is a Markdown escape (notedoc dialect). Escaped characters are swapped for
// private-use code points while the emphasis/tag regexes run, so `\*x\*` is not mistaken for italic.
// Code spans are matched first and returned as is: `\` is a literal there (and inside fences).
private val ESCAPE = Regex("""`[^`]+`|\\([!-/:-@\[-`{-~])""")
private const val ESCAPED_BASE = 0xE000
// A link of the dialect shows its text (`linksAsText`: the scanner of the editor, not a regex — a regex dies on an address of 10 000 characters).
private val URL_SCHEME = Regex("^https?://")
private val IMAGE_REF_LINE = Regex("""^!\[[^\]]*]\(tessera-img://[^)]*\)$""")

/**
 * Produces a single-line, marker-free preview of canonical Markdown for note-card display.
 * Picks the first non-blank line, strips supported block prefixes (#, ##, -, - [ ], - [x], 1.),
 * unwraps inline emphasis (**bold**, *italic*, ~~strike~~, `code`) and links (`[text](https://…)` shows `text`; a card line `<https://x.y/z>` shows `x.y/z`), removes the dialect's own tags
 * (`<u>` `<b>` `<i>` `<s>`), and collapses internal whitespace. A block marker without text (`# `, `- [ ] `)
 * and divider lines show nothing and are skipped, as are the table sizing comment and
 * image-ref lines (`![](tessera-img://…)`). Returns "" for genuinely
 * empty/blank input; if the only content was image refs, returns "📷" so image-only notes still
 * show something on the card.
 */
fun markdownToPreviewPlainText(markdown: String): String {
    val preview = previewLines(markdown).firstOrNull() ?: ""
    if (preview.isNotEmpty()) return preview
    val hadImageRef = markdown.lineSequence().map(String::trim).any(IMAGE_REF_LINE::matches)
    return if (hadImageRef) "📷" else ""
}

/**
 * Preview-friendly line stream: trimmed, non-empty, table markup flattened to plain cell text
 * (`| a | b |` -> "a b") with separator rows (`|---|---|`) dropped entirely, then sanitized.
 * Lines that sanitize to nothing are skipped so a card never shows an empty title/preview when
 * meaningful text follows.
 */
private fun previewLines(markdown: String): Sequence<String> = sequence {
    var inFence = false
    for (raw in markdown.lineSequence()) {
        val line = raw.trim()
        if (line.startsWith(FENCE)) { inFence = !inFence; continue }
        if (line.isEmpty() || isTableSeparatorRow(line) || IMAGE_REF_LINE.matches(line) || TESSERA_META.matches(line)) continue
        if (!inFence && DIVIDER.matches(raw)) continue
        val card = if (inFence) null else cardLineUrl(raw) // a link card shows its address without the scheme
        if (card != null) { yield(card.replace(URL_SCHEME, "")); continue }
        // the block marker is matched before the trailing blanks go: `# ` is an empty heading, a bare `#` is text
        val text = if (!inFence && hasMarkTag(raw)) markedLineText(raw.trimStart(), withLinkUrls = false).replace(WHITESPACE, " ").trim()
        else sanitizePreviewLine(stripTableMarkup(raw.trimStart()), unescape = !inFence)
        if (text.isNotEmpty()) yield(text)
    }
}

/** A markdown table alignment row: only pipes, dashes, colons and spaces. */
private fun isTableSeparatorRow(line: String): Boolean =
    line.startsWith("|") && line.any { it == '-' } && line.all { it == '|' || it == '-' || it == ':' || it == ' ' }

/** Flattens a table content row to its cell text: `| a | b |` -> "a b". */
private fun stripTableMarkup(line: String): String =
    if (line.startsWith("|")) {
        line.trim('|').split('|').joinToString(" ") { it.trim() }.trim()
    } else {
        line
    }

/**
 * Like [markdownToPreviewPlainText] but skips the first non-blank line — that line is
 * the auto-derived title, so showing it twice on a note card is duplication.
 */
fun markdownBodyPreviewPlainText(markdown: String): String =
    previewLines(markdown).drop(1).firstOrNull() ?: ""

private fun sanitizePreviewLine(line: String, unescape: Boolean): String =
    line
        .replace(BLOCK_PREFIX, "")
        .let { l -> if (unescape) linksAsText(l) else l } // before the escapes are taken off: `\[` is no bracket
        .let { l ->
            if (!unescape) l
            else l.replace(ESCAPE) { m ->
                val c = m.groupValues[1]
                if (c.isEmpty()) m.value else (ESCAPED_BASE + c[0].code).toChar().toString()
            }
        }
        .replace(INLINE_BOLD) { it.groupValues[1] }
        .replace(INLINE_ITALIC) { it.groupValues[1] }
        .replace(INLINE_STRIKE) { it.groupValues[2] }
        .replace(INLINE_CODE) { it.groupValues[1] }
        .replace(DIALECT_TAG, "")
        .replace(WHITESPACE, " ")
        .trim()
        .map { if (it.code in ESCAPED_BASE + 33..ESCAPED_BASE + 126) (it.code - ESCAPED_BASE).toChar() else it }
        .joinToString("")
