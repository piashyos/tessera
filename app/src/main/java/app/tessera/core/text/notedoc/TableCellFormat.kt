package app.tessera.core.text.notedoc

internal val FORMAT_MARKS: List<Mark> = listOf(Mark.Bold, Mark.Italic, Mark.Underline, Mark.Strike)

internal class FormatTarget(val inline: Inline, start: Int = 0, end: Int = inline.text.length) {
    private val low = minOf(start, end).coerceIn(0, inline.text.length)
    private val high = maxOf(start, end).coerceIn(0, inline.text.length)
    val start = inline.marks.firstOrNull { it.mark is Mark.Code && it.start < low && low < it.end }?.start ?: low
    val end = inline.marks.firstOrNull { it.mark is Mark.Code && it.start < high && high < it.end }?.end ?: high

    val hasText: Boolean get() = (start until end).any { !isWs(inline.text[it]) }
}

internal fun toggled(pending: Set<Mark>, mark: Mark): Set<Mark> = if (mark in pending) pending - mark else pending + mark

internal fun editInline(old: Inline, newText: String, pending: Set<Mark> = emptySet(), caret: Int? = null): Inline {
    val oldText = old.text
    if (oldText == newText) return old
    val limit = minOf(oldText.length, newText.length)
    fun commonPrefix(max: Int): Int {
        var n = 0
        while (n < max && oldText[n] == newText[n]) n++
        return if (n > 0 && oldText[n - 1].isHighSurrogate()) n - 1 else n
    }
    fun commonSuffix(max: Int): Int {
        var n = 0
        while (n < max && oldText[oldText.length - 1 - n] == newText[newText.length - 1 - n]) n++
        return if (n > 0 && oldText[oldText.length - n].isLowSurrogate()) n - 1 else n
    }
    val prefix: Int
    val suffix: Int
    if (caret == null) {
        prefix = commonPrefix(limit)
        suffix = commonSuffix(limit - prefix)
    } else {
        suffix = commonSuffix(minOf(limit, newText.length - caret.coerceIn(0, newText.length)))
        prefix = commonPrefix(limit - suffix)
    }
    val oldEnd = oldText.length - suffix
    val inserted = newText.length - suffix - prefix
    val delta = newText.length - oldText.length
    val shifted = old.marks.mapNotNull { editedMark(it, prefix, oldEnd, inserted, delta) }
    if (pending.isNotEmpty() && newText.isNotEmpty() && !FormatTarget(old).hasText) {
        return Inline(newText, shifted + pending.map { MarkRange(0, newText.length, it) })
    }
    return Inline(newText, shifted)
}

private fun editedMark(m: MarkRange, a: Int, oldEnd: Int, inserted: Int, delta: Int): MarkRange? {
    val growsAtEnd = m.mark !is Mark.Code && m.mark !is Mark.Link
    val inherits = if (oldEnd > a) m.start <= a && a < m.end else m.start < a && (if (growsAtEnd) a <= m.end else a < m.end)
    val start = when {
        inherits || m.start < a -> m.start
        m.start >= oldEnd -> m.start + delta
        else -> a + inserted
    }
    val end = when {
        m.end <= a && !inherits -> m.end
        m.end >= oldEnd -> m.end + delta
        else -> a + inserted
    }
    return if (start < end) MarkRange(start, end, m.mark) else null
}

private fun coverage(target: FormatTarget, mark: Mark): BooleanArray {
    val covered = BooleanArray(target.inline.text.length)
    for (m in target.inline.marks) if (m.mark == mark) for (i in m.start.coerceAtLeast(0) until m.end.coerceAtMost(covered.size)) covered[i] = true
    return covered
}

private fun covers(target: FormatTarget, mark: Mark): Boolean {
    val covered = coverage(target, mark)
    return (target.start until target.end).all { isWs(target.inline.text[it]) || covered[it] }
}

internal fun hasFormattableText(targets: List<FormatTarget>): Boolean = targets.any { it.hasText }

internal fun activeMarks(targets: List<FormatTarget>): Set<Mark> {
    val filled = targets.filter { it.hasText }
    if (filled.isEmpty()) return emptySet()
    return FORMAT_MARKS.filter { mark -> filled.all { covers(it, mark) } }.toSet()
}

internal fun toggleMark(targets: List<FormatTarget>, mark: Mark): List<Inline> {
    val remove = mark in activeMarks(targets)
    return targets.map { t ->
        if (!t.hasText) t.inline
        else if (remove) withoutMark(t.inline, t.start, t.end, mark)
        else withMark(t.inline, t.start, t.end, mark)
    }
}

internal fun clearMarks(targets: List<FormatTarget>): List<Inline> =
    targets.map { t -> if (!t.hasText) t.inline else FORMAT_MARKS.fold(t.inline) { acc, mark -> withoutMark(acc, t.start, t.end, mark) } }

private fun withoutMark(inline: Inline, start: Int, end: Int, mark: Mark): Inline =
    Inline(inline.text, inline.marks.flatMap { m ->
        if (m.mark != mark || m.end <= start || m.start >= end) listOf(m)
        else listOfNotNull(
            if (m.start < start) MarkRange(m.start, start, mark) else null,
            if (m.end > end) MarkRange(end, m.end, mark) else null,
        )
    })

private fun withMark(inline: Inline, start: Int, end: Int, mark: Mark): Inline =
    Inline(inline.text, inline.marks + MarkRange(start, end, mark))
