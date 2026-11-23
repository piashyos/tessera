package app.tessera.ui.editor.engine

import android.text.Spanned
import app.tessera.core.text.notedoc.NoteBlock
import app.tessera.ui.editor.engine.spans.LinkCardState
import app.tessera.ui.editor.engine.spans.ObjectSpan

/**
 * The life of the link cards of a text (link spec §4.5), the neighbour of [ImageObjects] with the same contract: [sync] asks the source for the cards
 * that have no content for their address, a result goes to the span that is still in the text and still asks for that address ([deliver] sets it again,
 * quietly), a load is cancelled when its span leaves the text and in [cancelAll]. A rebuild of the text (undo, an update from outside) does not cancel
 * the loads of the old spans, and the content they had is not lost: the new spans of the same address take both over ([carryOver], [sync]); what no new
 * span took is cancelled at the end of the first [sync]. So an undo does not blink the placeholder and does not ask again.
 */
internal class LinkCardObjects(private val deliver: (ObjectSpan) -> Unit) {
    private var source: LinkCardSource? = null
    private val inflight = LinkedHashSet<LinkCardState>()
    private val carriedLoads = HashMap<String, LinkCardState>()
    private var carry: Map<String, LinkCardContent>? = null

    fun setSource(value: LinkCardSource?) {
        if (source === value) return
        cancelAll()
        source = value
    }

    /** The text is replaced: what its cards show and wait for is offered to the cards of the new text. Nothing is cancelled yet. */
    fun carryOver(old: Spanned?) {
        val kept = HashMap<String, LinkCardContent>()
        if (old != null) for (o in old.getSpans(0, old.length, ObjectSpan::class.java)) {
            val st = o.card ?: continue
            val url = (o.block as? NoteBlock.LinkCard)?.url ?: continue
            st.content?.let { kept[url] = it }
        }
        for (key in carriedLoads.keys.toList()) carriedLoads.remove(key)?.let { it.cancel?.invoke(); it.cancel = null; it.requested = null }
        for (st in inflight) st.requested?.let { carriedLoads.putIfAbsent(it, st) }
        for (st in carriedLoads.values) inflight.remove(st)
        carry = kept.takeIf { it.isNotEmpty() }
    }

    fun cancelAll() {
        for (st in inflight) { st.cancel?.invoke(); st.cancel = null; st.requested = null }
        for (st in carriedLoads.values) { st.cancel?.invoke(); st.cancel = null; st.requested = null }
        inflight.clear()
        carriedLoads.clear()
        carry = null
    }

    /** Brings the cards up to date with [spans]; returns the spans whose content changed (they are set again). */
    fun sync(text: Spanned, spans: Array<ObjectSpan>): List<ObjectSpan> {
        if (inflight.isNotEmpty()) {
            val gone = inflight.filter { st -> st.span?.let { text.getSpanStart(it) < 0 } ?: true }
            for (st in gone) { st.cancel?.invoke(); st.cancel = null; st.requested = null; inflight.remove(st) }
        }
        var changed: ArrayList<ObjectSpan>? = null
        val src = source
        for (o in spans) {
            val st = o.card ?: continue
            val url = (o.block as? NoteBlock.LinkCard)?.url ?: continue
            if (src == null) continue // asked again when a source is set
            if (st.requested == url) continue
            st.cancel?.invoke(); st.cancel = null; inflight.remove(st)
            st.requested = url
            val final = src.peek(url)
            val known = final ?: carry?.get(url)
            if (known != null) st.content = known
            val taken = carriedLoads.remove(url)
            if (final != null) {
                taken?.let { it.cancel?.invoke(); it.cancel = null }
            } else if (taken != null) { // the same address was loading in the old text: that load is this span's
                taken.forward = st
                st.cancel = taken.cancel
                taken.cancel = null
                inflight += st
            } else {
                start(st, src, url)
            }
            (changed ?: ArrayList<ObjectSpan>().also { changed = it }) += o
        }
        if (src != null) {
            for (st in carriedLoads.values) { st.cancel?.invoke(); st.cancel = null; st.requested = null }
            carriedLoads.clear()
            if (inflight.isEmpty()) carry = null
        }
        return changed ?: emptyList()
    }

    private fun start(st: LinkCardState, src: LinkCardSource, url: String) {
        inflight += st
        st.cancel = src.load(url) { content ->
            val dest = st.resolve() // the state that waits for this load now (a rebuild may have passed it on)
            if (dest.requested != url) return@load // another address was asked for since
            val span = dest.span ?: return@load
            dest.content = content
            deliver(span)
        }
    }
}
