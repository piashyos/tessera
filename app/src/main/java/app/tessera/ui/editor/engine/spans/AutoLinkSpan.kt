package app.tessera.ui.editor.engine.spans

import android.text.TextPaint
import android.text.style.ClickableSpan
import android.view.View
import app.tessera.ui.editor.engine.EditorStyle
import app.tessera.ui.editor.engine.TesseraEditText

/**
 * The look of a bare web address in the text (link spec §4.2): as a link, but no mark — `DocBinder.read` does not see it, the document is
 * not changed by it. Put and taken away by `AutoLinks`; [url] is the canonical address.
 */
class AutoLinkSpan(val url: String, val style: EditorStyle) : ClickableSpan() {
    override fun onClick(widget: View) = openLinkOf(widget, url)

    override fun updateDrawState(ds: TextPaint) {
        if (!ds.underHighlight()) ds.color = style.linkColor
        ds.isUnderlineText = true
    }
}

/** What a [android.text.style.ClickableSpan] does for TalkBack: the host's callback of the editor it is in. */
internal fun openLinkOf(widget: View, url: String) {
    (widget as? TesseraEditText)?.openLink(url)
}
