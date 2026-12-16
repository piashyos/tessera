package app.tessera.ui.editor.engine.spans

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.text.Spanned
import android.text.TextPaint
import android.view.View
import android.text.style.CharacterStyle
import android.text.style.LineBackgroundSpan
import android.text.style.MetricAffectingSpan
import android.text.style.ClickableSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.text.notedoc.Mark
import app.tessera.ui.editor.engine.EditorStyle
import app.tessera.ui.editor.engine.EngineEditable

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
        if (!tp.underHighlight()) tp.bgColor = style.codeBackgroundColor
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
        if (!ds.underHighlight()) ds.color = style.linkColor
        ds.isUnderlineText = true
    }
}

internal const val UNDER_HIGHLIGHT = 0x48494C49

internal fun TextPaint.underHighlight() = linkColor == UNDER_HIGHLIGHT

class HighlightMarkSpan(val color: HighlightColor, val style: EditorStyle) : CharacterStyle(), LineBackgroundSpan, MarkSpan {
    override val mark: Mark get() = Mark.Highlight(color)

    override fun updateDrawState(tp: TextPaint) {
        tp.linkColor = UNDER_HIGHLIGHT
    }

    override fun drawBackground(
        c: Canvas, p: Paint, left: Int, right: Int, top: Int, baseline: Int, bottom: Int,
        text: CharSequence, start: Int, end: Int, lnum: Int,
    ) {
        val t = text as? Spanned ?: return
        if (t.getSpans(start, end, QuoteSpan::class.java).isNotEmpty()) return
        paintLine(c, p, baseline, t, start, end, lnum)
    }

    internal fun paintLine(c: Canvas, p: Paint, baseline: Int, text: Spanned, start: Int, end: Int, lnum: Int) {
        val from = maxOf(text.getSpanStart(this), start)
        var to = minOf(text.getSpanEnd(this), end)
        if (to > from && text[to - 1] == '\n') to--
        if (to <= from) return
        val layout = (text as? EngineEditable)?.layoutSource?.invoke() ?: return
        if (lnum >= layout.lineCount) return
        band.set(p)
        for (m in text.getSpans(from, minOf(from + 1, text.length), MetricAffectingSpan::class.java)) m.updateMeasureState(band)
        val fm = band.fontMetricsInt
        fill.color = style.highlightColors.getOrElse(color.ordinal) { 0 }
        path.rewind()
        layout.getSelectionPath(from, to, path)
        c.save()
        val wraps = lnum + 1 < layout.lineCount && to >= layout.getLineStart(lnum + 1)
        val clipLeft = if (wraps) layout.getLineLeft(lnum) else -CLIP_EXTENT
        val clipRight = if (wraps) layout.getLineRight(lnum) else CLIP_EXTENT
        c.clipRect(clipLeft, (baseline + fm.ascent).toFloat(), clipRight, (baseline + fm.descent).toFloat())
        c.drawPath(path, fill)
        c.restore()
    }

    companion object {
        private val fill = Paint().apply { style = Paint.Style.FILL }
        private val band = TextPaint()
        private val path = Path()
        private const val CLIP_EXTENT = 1_000_000f
        const val PRIORITY = 1 shl Spanned.SPAN_PRIORITY_SHIFT
        const val FLAGS = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE or PRIORITY
    }
}

fun markSpanOf(mark: Mark, style: EditorStyle): Any = when (mark) {
    Mark.Bold -> BoldMarkSpan()
    Mark.Italic -> ItalicMarkSpan()
    Mark.Underline -> UnderlineMarkSpan()
    Mark.Strike -> StrikeMarkSpan()
    Mark.Code -> CodeMarkSpan(style)
    is Mark.Link -> LinkMarkSpan(mark.url, style)
    is Mark.Highlight -> HighlightMarkSpan(mark.color, style)
}
