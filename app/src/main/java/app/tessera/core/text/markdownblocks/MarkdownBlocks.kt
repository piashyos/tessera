package app.tessera.core.text.markdownblocks

import kotlin.math.roundToInt

// GFM has no syntax for column widths / row heights, so we persist them out-of-band in an
// HTML comment immediately preceding the table. External markdown renderers (GitHub, etc.)
// treat the comment as invisible, so the table still renders everywhere — the sizing is
// simply a Tessera-only enhancement that round-trips through our own parser.
//
// Example:
//   <!-- tessera:cols=140,80;rows=44,30,30 -->
//   | A | B |
//   |---|---|
//   | 1 | 2 |
internal val TESSERA_META = Regex("""^\s*<!--\s*tessera:(.*?)\s*-->\s*$""")
internal val SEPARATOR = Regex("""^\s*\|?\s*:?-+:?""")

/** A size is a finite positive number of dp: NaN or infinity can't be rounded back to text, zero or less hides the cell. */
private fun isSize(v: Float) = v.isFinite() && v > 0f

/** Parse the `cols=...;rows=...` payload and attach it to [grid] if the sizes are valid. */
internal fun applyMeta(grid: TableGrid, payload: String): TableGrid {
    var cols: List<Float>? = null
    var heights: List<Float>? = null
    var aligns: List<List<CellAlign>>? = null
    payload.split(';').forEach { part ->
        val (key, value) = part.split('=', limit = 2).let {
            if (it.size == 2) it[0].trim() to it[1].trim() else return@forEach
        }
        val nums = value.split(',').mapNotNull { it.trim().toFloatOrNull()?.takeIf(::isSize) }
        when (key) {
            "cols" -> if (nums.size == grid.columnCount) cols = nums
            "rows" -> if (nums.size == grid.rowCount + 1) heights = nums
            "align" -> parseAligns(value, grid)?.let { aligns = it }
        }
    }
    return if (cols == null && heights == null && aligns == null) grid
    else grid.copy(colWidths = cols, rowHeights = heights, aligns = aligns)
}

private val ALIGN_LETTERS = mapOf('l' to CellAlign.Left, 'c' to CellAlign.Center, 'r' to CellAlign.Right)

private fun parseAligns(value: String, grid: TableGrid): List<List<CellAlign>>? {
    val groups = value.split(',').map { it.trim() }
    if (groups.size != grid.rowCount + 1) return null
    val rows = groups.map { group ->
        if (group.length != grid.columnCount) return null
        group.map { ALIGN_LETTERS[it] ?: return null }
    }
    return rows.canonical()
}

private fun alignKey(grid: TableGrid): String? {
    val aligns = grid.aligns ?: return null
    if (aligns.size != grid.rowCount + 1 || aligns.any { it.size != grid.columnCount }) return null
    if (aligns.canonical() == null) return null
    val letters = ALIGN_LETTERS.entries.associate { (letter, align) -> align to letter }
    return "align=" + aligns.joinToString(",") { row -> row.map { letters.getValue(it) }.joinToString("") }
}

/** Build the `<!-- tessera:... -->` comment for [grid], or null if it has no custom sizing. A list holding a non-size is left out. */
internal fun metaComment(grid: TableGrid): String? {
    val parts = mutableListOf<String>()
    grid.colWidths?.takeIf { it.all(::isSize) }?.let { parts.add("cols=" + it.joinToString(",") { w -> w.roundToInt().toString() }) }
    grid.rowHeights?.takeIf { it.all(::isSize) }?.let { parts.add("rows=" + it.joinToString(",") { h -> h.roundToInt().toString() }) }
    alignKey(grid)?.let(parts::add)
    if (parts.isEmpty()) return null
    return "<!-- tessera:" + parts.joinToString(";") + " -->"
}
