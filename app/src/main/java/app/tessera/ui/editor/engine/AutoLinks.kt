package app.tessera.ui.editor.engine

import android.text.Editable
import android.text.Spanned
import app.tessera.core.text.findUrls
import app.tessera.core.text.normalizeLinkUrl
import app.tessera.core.text.notedoc.Mark
import app.tessera.core.text.notedoc.ParagraphKind
import app.tessera.ui.editor.engine.spans.AutoLinkSpan
import app.tessera.ui.editor.engine.spans.MarkSpan

/**
 * The look of bare web addresses (link spec §4.2): an [AutoLinkSpan] over each address in the paragraphs it is asked about, none in a mono
 * paragraph, an object, inside `Code` or a link. Not a mark: nothing here is a change of the document (no `version`, no history step).
 */
internal object AutoLinks {

    /** Puts the spans right on the paragraphs of [from]..[to]; spans that are right already are left as they are. */
    fun refresh(e: Editable, from: Int, to: Int, style: EditorStyle) {
        if (e.isEmpty()) return
        val limit = to.coerceIn(0, e.length)
        var ps = paragraphStart(e, from.coerceIn(0, e.length))
        while (true) {
            val pe = paragraphEnd(e, ps)
            refreshParagraph(e, ps, pe, style)
            if (pe >= e.length || pe + 1 > limit) break
            ps = pe + 1
        }
    }

    private data class Want(val start: Int, val end: Int, val url: String)

    private fun refreshParagraph(e: Editable, ps: Int, pe: Int, style: EditorStyle) {
        val have = e.getSpans(ps, pe, AutoLinkSpan::class.java)
        val missing = HashMap<Want, Int>() // what is wanted and not there yet: one lookup per span that is there
        for (w in wanted(e, ps, pe)) missing.merge(w, 1, Int::plus)
        for (s in have) {
            val key = Want(e.getSpanStart(s), e.getSpanEnd(s), s.url)
            val left = missing[key]
            if (left == null) e.removeSpan(s) else if (left == 1) missing.remove(key) else missing[key] = left - 1
        }
        for ((w, n) in missing) repeat(n) { e.setSpan(AutoLinkSpan(w.url, style), w.start, w.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }

    private fun wanted(e: Editable, ps: Int, pe: Int): List<Want> {
        if (pe - ps < MIN_ADDRESS || kindOf(e, ps) == ParagraphKind.Mono || isObjectParagraph(e, ps)) return emptyList()
        val text = e.subSequence(ps, pe).toString()
        return findUrls(text).mapNotNull { r ->
            val a = ps + r.first
            val b = ps + r.last + 1
            val url = normalizeLinkUrl(text.substring(r.first, r.last + 1)) ?: return@mapNotNull null
            val covered = e.getSpans(a, b, MarkSpan::class.java).any { it.mark is Mark.Link || it.mark == Mark.Code }
            if (covered) null else Want(a, b, url)
        }
    }

    /** `http://a` — nothing shorter is an address. */
    private const val MIN_ADDRESS = 8
}
