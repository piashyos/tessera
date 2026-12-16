package app.tessera.ui.editor.components

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import app.tessera.core.text.markdownblocks.CellAlign
import app.tessera.core.text.notedoc.FormatTarget
import app.tessera.core.text.notedoc.Inline
import app.tessera.core.text.notedoc.Mark
import app.tessera.core.text.notedoc.activeMarks
import app.tessera.core.text.notedoc.clearMarks
import app.tessera.core.text.notedoc.editInline
import app.tessera.core.text.notedoc.parseInline
import app.tessera.core.text.notedoc.serializeInline
import app.tessera.core.text.notedoc.toggleMark
import app.tessera.core.text.notedoc.toggled

internal val LocalTableCellRegistry = compositionLocalOf<((Int, Int, TableCellState, Boolean) -> Unit)?> { null }

internal data class CellMarkColors(val link: Color, val codeBackground: Color, val highlights: List<Color>)

internal class TableCellState(initial: String) {
    var inline by mutableStateOf(parseInline(initial))
    var field by mutableStateOf(TextFieldValue(inline.text))
    private var pendingMarks by mutableStateOf<Set<Mark>>(emptySet())
    var emitted: String = initial
    var onViewChange: (() -> Unit)? = null

    var pending: Set<Mark>
        get() = pendingMarks
        set(value) {
            if (value == pendingMarks) return
            pendingMarks = value
            onViewChange?.invoke()
        }

    private fun target(): FormatTarget {
        val selection = field.selection
        return if (selection.collapsed) FormatTarget(inline) else FormatTarget(inline, selection.min, selection.max)
    }

    val takesPending: Boolean get() = !FormatTarget(inline).hasText

    val canFormat: Boolean get() = takesPending || target().hasText

    val active: Set<Mark> get() = if (takesPending) pendingMarks else activeMarks(listOf(target()))

    fun toggle(mark: Mark): String? {
        if (takesPending) {
            pending = toggled(pendingMarks, mark)
            return null
        }
        return applied(toggleMark(listOf(target()), mark).single())
    }

    fun plain(): String? {
        if (takesPending) {
            pending = emptySet()
            return null
        }
        return applied(clearMarks(listOf(target())).single())
    }

    private fun applied(next: Inline): String? {
        if (next == inline) return null
        val written = serializeInline(next)
        if (written == emitted) return null
        inline = next
        emitted = written
        return written
    }

    fun adopt(value: String) {
        val parsed = parseInline(value)
        inline = parsed
        field = TextFieldValue(parsed.text, TextRange(field.selection.end.coerceAtMost(parsed.text.length)))
        emitted = value
    }

    fun edit(value: TextFieldValue): String? {
        val viewChanged = value != field
        val textChanged = value.text != field.text
        if (textChanged) inline = editInline(inline, value.text, pendingMarks, caret = value.selection.end)
        if (pendingMarks.isNotEmpty() && FormatTarget(inline).hasText) pendingMarks = emptySet()
        field = value
        var written: String? = null
        if (textChanged) {
            val candidate = serializeInline(inline)
            if (candidate != emitted) {
                emitted = candidate
                written = candidate
            }
        }
        if (viewChanged) onViewChange?.invoke()
        return written
    }
}

internal fun CellAlign.toTextAlign(): TextAlign = when (this) {
    CellAlign.Left -> TextAlign.Left
    CellAlign.Center -> TextAlign.Center
    CellAlign.Right -> TextAlign.Right
}

internal fun styledCellText(inline: Inline, colors: CellMarkColors): AnnotatedString {
    val text = inline.text
    if (inline.marks.isEmpty()) return AnnotatedString(text)
    val bounds = sortedSetOf(0, text.length)
    for (m in inline.marks) {
        bounds += m.start.coerceIn(0, text.length)
        bounds += m.end.coerceIn(0, text.length)
    }
    val points = bounds.toList()
    return buildAnnotatedString {
        append(text)
        for (k in 0 until points.size - 1) {
            val from = points[k]
            val to = points[k + 1]
            val active = inline.marks.filter { it.start <= from && to <= it.end }.map { it.mark }
            if (active.isNotEmpty()) addStyle(markStyle(active, colors), from, to)
        }
    }
}

private fun markStyle(active: List<Mark>, colors: CellMarkColors): SpanStyle {
    val decorations = buildList {
        if (Mark.Underline in active) add(TextDecoration.Underline)
        if (Mark.Strike in active) add(TextDecoration.LineThrough)
        if (active.any { it is Mark.Link }) add(TextDecoration.Underline)
    }
    val highlight = active.filterIsInstance<Mark.Highlight>().firstOrNull()?.let { colors.highlights.getOrNull(it.color.ordinal) }
    return SpanStyle(
        fontWeight = if (Mark.Bold in active) FontWeight.Bold else null,
        fontStyle = if (Mark.Italic in active) FontStyle.Italic else null,
        textDecoration = if (decorations.isEmpty()) null else TextDecoration.combine(decorations),
        fontFamily = if (Mark.Code in active) FontFamily.Monospace else null,
        background = highlight ?: if (Mark.Code in active) colors.codeBackground else Color.Unspecified,
        color = if (highlight == null && active.any { it is Mark.Link }) colors.link else Color.Unspecified,
    )
}

internal fun cellTransformation(inline: Inline, colors: CellMarkColors): VisualTransformation =
    VisualTransformation { typed ->
        TransformedText(if (typed.text == inline.text) styledCellText(inline, colors) else typed, OffsetMapping.Identity)
    }
