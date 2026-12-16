package app.tessera.core.text.markdownblocks

/**
 * Parse a list of consecutive markdown lines as a GFM table. Returns null if the input
 * is not a well-formed table (header row + separator row + ≥0 body rows).
 *
 * Separator row pattern: `|---|---|`, a cell is one dash or more as GFM allows (the mac client writes
 * `|-|:-:|`; cells may have leading/trailing `:` for alignment; alignment is ignored — preserved on
 * round-trip via column-width pcts only.)
 *
 * A body row wider than the header widens the table with empty cells: GFM drops such cells, we keep them.
 *
 * Handles `\|` as escaped pipe within a cell.
 */
fun parseGfmTable(lines: List<String>): TableGrid? {
    // Filter blank lines for robustness against trailing newlines in heredocs / serializer output.
    val nonBlank = lines.filter { it.isNotBlank() }
    if (nonBlank.size < 2) return null
    val header = parseCells(nonBlank[0]) ?: return null
    val sep = nonBlank[1].trim()
    // The cell group is `*`, not `+`, so a single-column separator (`|---|`) parses too;
    // pipe-less lines like `---` are still rejected by parseCells below.
    if (!Regex("""^\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)*\|?$""").matches(sep)) return null
    val sepCells = parseCells(nonBlank[1]) ?: return null
    if (sepCells.size != header.size) return null

    val rows = nonBlank.drop(2).map { parseCells(it) ?: return null }
    val width = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0)
    fun pad(cells: List<String>) = cells + List(width - cells.size) { "" }
    return TableGrid(pad(header), rows.map(::pad))
}

internal fun parseCells(line: String): List<String>? {
    val trimmed = line.trim()
    if (!trimmed.startsWith("|")) return null
    val cells = mutableListOf<String>()
    val buf = StringBuilder()
    var i = 1 // skip leading |
    while (i < trimmed.length) {
        val c = trimmed[i]
        when {
            c == '\\' && i + 1 < trimmed.length && trimmed[i + 1] == '|' -> {
                buf.append('|'); i += 2
            }
            c == '|' -> { cells.add(buf.toString().trim()); buf.clear(); i++ }
            else -> { buf.append(c); i++ }
        }
    }
    if (buf.isNotEmpty()) cells.add(buf.toString().trim())
    return cells
}

fun serializeGfmTable(grid: TableGrid): String {
    val sb = StringBuilder()
    sb.append("| ").append(grid.headers.joinToString(" | ") { it.replace("|", "\\|") }).append(" |\n")
    sb.append("|").append(grid.headers.joinToString("|") { "---" }).append("|\n")
    grid.rows.forEach { row ->
        sb.append("| ").append(row.joinToString(" | ") { it.replace("|", "\\|") }).append(" |\n")
    }
    return sb.toString().trimEnd()
}
