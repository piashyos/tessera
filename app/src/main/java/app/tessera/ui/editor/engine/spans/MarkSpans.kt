package app.tessera.ui.editor.engine.spans

import android.graphics.Typeface
import android.text.TextPaint
import android.view.View
import android.text.style.MetricAffectingSpan
import android.text.style.ClickableSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import app.tessera.core.text.notedoc.Mark
import app.tessera.ui.editor.engine.EditorStyle

/** Inline mark spans of the engine (spec §6.1). Set with `SPAN_EXCLUSIVE_EXCLUSIVE`; typing attributes continue them. */
interface MarkSpan {
    val mark: Mark
}

class BoldMarkSpan : StyleSpan(Typeface.BOLD), MarkSpan {
    override val mark: Mark get() = Mark.Bold
}

class ItalicMarkSpan : StyleSpan(Typeface.ITALIC), MarkSpan {
    override val mark: Mark get() = Mark.Italic
}

class UnderlineMarkSpan : UnderlineSpan(), MarkSpan {
    override val mark: Mark get() = Mark.Underline
}

class StrikeMarkSpan : StrikethroughSpan(), MarkSpan {
    override val mark: Mark get() = Mark.Strike
}

/** Inline code: monospace on a tinted background. */
class CodeMarkSpan(val style: EditorStyle) : MetricAffectingSpan(), MarkSpan {
    override val mark: Mark get() = Mark.Code
    override fun updateMeasureState(paint: TextPaint) {
        paint.typeface = Typeface.MONOSPACE
    }

    override fun updateDrawState(tp: TextPaint) {
        tp.typeface = Typeface.MONOSPACE
        tp.bgColor = style.codeBackgroundColor
    }
}

/**
 * A link (link spec §4.1). A tap of a finger is handled by `TesseraEditText.handleTouch`; [onClick] is what TalkBack calls (the same callback of the host).
 * The look is [EditorStyle.linkColor] and an underline.
 */
class LinkMarkSpan(val url: String, val style: EditorStyle) : ClickableSpan(), MarkSpan {
    override val mark: Mark get() = Mark.Link(url)
    override fun onClick(widget: View) = openLinkOf(widget, url)

    override fun updateDrawState(ds: TextPaint) {
        ds.color = style.linkColor
        ds.isUnderlineText = true
    }
}

fun markSpanOf(mark: Mark, style: EditorStyle): Any = when (mark) {
    Mark.Bold -> BoldMarkSpan()
    Mark.Italic -> ItalicMarkSpan()
    Mark.Underline -> UnderlineMarkSpan()
    Mark.Strike -> StrikeMarkSpan()
    Mark.Code -> CodeMarkSpan(style)
    is Mark.Link -> LinkMarkSpan(mark.url, style)
}
