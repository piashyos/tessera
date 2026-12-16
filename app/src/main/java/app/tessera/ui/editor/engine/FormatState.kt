package app.tessera.ui.editor.engine

import android.text.Spanned
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.text.notedoc.Mark
import app.tessera.core.text.notedoc.ParagraphKind
import app.tessera.ui.editor.engine.spans.HighlightMarkSpan

/** The kind of the paragraphs under the selection: one, or [Mixed] when they differ (list items of one type are one kind). */
sealed interface ParagraphFormat {
    data class Single(val kind: ParagraphKind) : ParagraphFormat
    data object Mixed : ParagraphFormat
}

sealed interface HighlightSelection {
    data object None : HighlightSelection
    data class Single(val color: HighlightColor) : HighlightSelection
    data object Mixed : HighlightSelection
}

/** What the format bar shows (spec §7). `canUndo` / `canRedo` come from the history, the host fills them in. */
data class FormatState(
    val paragraph: ParagraphFormat = ParagraphFormat.Single(ParagraphKind.Body),
    val marks: Set<Mark> = emptySet(),
    val canIndent: Boolean = false,
    val canOutdent: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** The address of the link that the caret is in or at an edge of, or that covers the whole selection; `null` otherwise. */
    val link: String? = null,
    /** The link button works: the selection (the caret) is not only mono lines and objects. */
    val canLink: Boolean = true,
    val highlight: HighlightSelection = HighlightSelection.None,
    val highlightActive: Boolean = false,
    val canHighlight: Boolean = true,
) {
    companion object {
        val Empty = FormatState()

        /** A caret in a paragraph that holds text (an empty one too): not a mono line, not an object. */
        private fun canTypeAt(text: Spanned, caret: Int): Boolean {
            val ps = paragraphStart(text, caret)
            return kindOf(text, ps) != ParagraphKind.Mono && !isObjectParagraph(text, ps)
        }

        private fun linkOf(text: Spanned, s: Int, t: Int): String? {
            val links = text.getSpans(s, t, app.tessera.ui.editor.engine.spans.MarkSpan::class.java).filter { it.mark is Mark.Link }
            if (s == t) return links.minByOrNull { text.getSpanStart(it) }?.let { (it.mark as Mark.Link).url }
            return links.firstOrNull { text.getSpanStart(it) <= s && text.getSpanEnd(it) >= t }?.let { (it.mark as Mark.Link).url }
        }

        private fun highlightOf(text: Spanned, selStart: Int, selEnd: Int, typing: TypingAttributes): Pair<HighlightSelection, Boolean> {
            if (selEnd <= selStart) {
                val c = typing.highlightOf(text, selStart)
                return (if (c == null) HighlightSelection.None else HighlightSelection.Single(c)) to (c != null)
            }
            val ranges = MarkOps.eligibleRanges(text, selStart, selEnd)
            val total = ranges.sumOf { it.last + 1 - it.first }
            if (total == 0) return HighlightSelection.None to false
            var covered = 0
            val colors = HashSet<HighlightColor>()
            for (sp in text.getSpans(selStart, selEnd, HighlightMarkSpan::class.java)) {
                val s = text.getSpanStart(sp)
                val en = text.getSpanEnd(sp)
                var k = ranges.binarySearch { if (it.last < s) -1 else 1 }.let { -it - 1 }
                while (k < ranges.size && ranges[k].first < en) {
                    val n = minOf(en, ranges[k].last + 1) - maxOf(s, ranges[k].first)
                    if (n > 0) { covered += n; colors += sp.color }
                    k++
                }
            }
            return when {
                covered == 0 -> HighlightSelection.None to false
                covered >= total && colors.size == 1 -> HighlightSelection.Single(colors.first()) to true
                else -> HighlightSelection.Mixed to (covered >= total)
            }
        }

        /**
         * The state at [selStart]..[selEnd]. A mark is active when it covers the whole selection (line breaks, objects, sentinels
         * and mono lines do not count); without a selection it is the typing attributes at the caret.
         */
        fun of(text: Spanned, selStart: Int, selEnd: Int, typing: TypingAttributes): FormatState {
            val starts = touchedParagraphs(text, selStart, selEnd).filter { !isObjectParagraph(text, it) }
            val kinds = starts.map { kindOf(text, it) }
            val paragraph = when {
                kinds.isEmpty() -> ParagraphFormat.Single(ParagraphKind.Body)
                kinds.all { sameFamily(it, kinds.first()) } -> ParagraphFormat.Single(kinds.first())
                else -> ParagraphFormat.Mixed
            }
            val marks = if (selEnd > selStart) {
                val ranges = MarkOps.eligibleRanges(text, selStart, selEnd)
                MarkOps.ALL.filter { m ->
                    val rs = ranges.flatMap { MarkOps.effectiveRanges(text, it.first, it.last + 1, m) }
                    rs.isNotEmpty() && rs.all { MarkOps.covers(text, it.first, it.last + 1, m) }
                }.toSet()
            } else {
                typing.active(text, selStart).filterNot { it is Mark.Highlight }.toSet()
            }
            val items = kinds.filterIsInstance<ParagraphKind.ListItem>()
            val highlight = highlightOf(text, selStart, selEnd, typing)
            return FormatState(
                paragraph = paragraph,
                marks = marks,
                highlight = highlight.first,
                highlightActive = highlight.second,
                canHighlight = if (selEnd > selStart) MarkOps.eligibleRanges(text, selStart, selEnd).isNotEmpty() else canTypeAt(text, selStart) && !MarkOps.insideCode(text, selStart),
                canIndent = items.any { it.level < MAX_LEVEL },
                canOutdent = items.any { it.level > 0 },
                link = linkOf(text, selStart, selEnd),
                canLink = if (selEnd > selStart) MarkOps.eligibleRanges(text, selStart, selEnd).isNotEmpty() else canTypeAt(text, selStart),
            )
        }
    }
}
