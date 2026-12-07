package app.tessera.core.text.markdownblocks

enum class CellAlign { Left, Center, Right }

internal fun List<List<CellAlign>>?.canonical(): List<List<CellAlign>>? =
    this?.takeUnless { rows -> rows.all { row -> row.all { it == CellAlign.Left } } }

/**
 * Immutable representation of a GFM table.
 *
 * @param headers cell strings for the header row
 * @param rows ordered list of body rows; each row's size == headers.size
 * @param colWidths optional per-column width in dp. `null` = default/even width. When
 *        present, size == [columnCount]. Persisted out-of-band (see [serializeGfmTable]
 *        callers) because GFM has no column-width syntax.
 * @param rowHeights optional per-visual-row height in dp, where index 0 is the header
 *        row and indices 1..rowCount are the body rows. `null` = auto/default height.
 *        When present, size == rowCount + 1.
 */
data class TableGrid(
    val headers: List<String>,
    val rows: List<List<String>>,
    val colWidths: List<Float>? = null,
    val rowHeights: List<Float>? = null,
    val aligns: List<List<CellAlign>>? = null,
) {
    val columnCount: Int get() = headers.size
    val rowCount: Int get() = rows.size

    fun setCell(rowIndex: Int, colIndex: Int, value: String): TableGrid =
        copy(rows = rows.mapIndexed { r, row ->
            if (r == rowIndex) row.mapIndexed { c, v -> if (c == colIndex) value else v }
            else row
        })

    fun setHeader(colIndex: Int, value: String): TableGrid =
        copy(headers = headers.mapIndexed { c, h -> if (c == colIndex) value else h })

    fun addRow(at: Int = rowCount): TableGrid {
        val empty = List(columnCount) { "" }
        val newRows = rows.subList(0, at) + listOf(empty) + rows.subList(at, rowCount)
        // rowHeights is header-prefixed, so a body row at index `at` is visual index `at + 1`.
        val newHeights = rowHeights?.let { h ->
            val vi = at + 1
            h.subList(0, vi) + DEFAULT_ROW_HEIGHT + h.subList(vi, h.size)
        }
        val newAligns = aligns?.let { a ->
            val vi = at + 1
            a.subList(0, vi) + listOf(List(columnCount) { CellAlign.Left }) + a.subList(vi, a.size)
        }
        return copy(rows = newRows, rowHeights = newHeights, aligns = newAligns)
    }

    fun removeRow(at: Int): TableGrid {
        val newRows = rows.filterIndexed { i, _ -> i != at }
        val newHeights = rowHeights?.filterIndexed { i, _ -> i != at + 1 }
        val newAligns = aligns?.filterIndexed { i, _ -> i != at + 1 }.canonical()
        return copy(rows = newRows, rowHeights = newHeights, aligns = newAligns)
    }

    fun addColumn(at: Int = columnCount): TableGrid {
        val newHeaders = headers.subList(0, at) + "" + headers.subList(at, columnCount)
        val newRows = rows.map { row -> row.subList(0, at) + "" + row.subList(at, columnCount) }
        val newWidths = colWidths?.let { ws ->
            ws.subList(0, at) + DEFAULT_COL_WIDTH + ws.subList(at, columnCount)
        }
        val newAligns = aligns?.map { row -> row.subList(0, at) + CellAlign.Left + row.subList(at, columnCount) }
        return TableGrid(newHeaders, newRows, newWidths, rowHeights, newAligns)
    }

    fun removeColumn(at: Int): TableGrid {
        if (columnCount <= 1) return this
        val newHeaders = headers.filterIndexed { i, _ -> i != at }
        val newRows = rows.map { row -> row.filterIndexed { i, _ -> i != at } }
        val newWidths = colWidths?.filterIndexed { i, _ -> i != at }
        val newAligns = aligns?.map { row -> row.filterIndexed { i, _ -> i != at } }.canonical()
        return TableGrid(newHeaders, newRows, newWidths, rowHeights, newAligns)
    }

    /** Set the width (dp) of column [index], materializing defaults for the other columns. */
    fun withColWidth(index: Int, width: Float): TableGrid {
        val base = (colWidths ?: List(columnCount) { DEFAULT_COL_WIDTH }).toMutableList()
        if (index !in base.indices) return this
        base[index] = width.coerceAtLeast(MIN_COL_WIDTH)
        return copy(colWidths = base)
    }

    /**
     * Set the height (dp) of visual row [visualIndex] (0 == header, 1..rowCount == body
     * rows), materializing defaults for the other rows.
     */
    fun withRowHeight(visualIndex: Int, height: Float): TableGrid {
        val base = (rowHeights ?: List(rowCount + 1) { DEFAULT_ROW_HEIGHT }).toMutableList()
        if (visualIndex !in base.indices) return this
        base[visualIndex] = height.coerceAtLeast(MIN_ROW_HEIGHT)
        return copy(rowHeights = base)
    }

    fun alignOf(visualRow: Int, colIndex: Int): CellAlign =
        aligns?.getOrNull(visualRow)?.getOrNull(colIndex) ?: CellAlign.Left

    fun withAlign(cells: Collection<Pair<Int, Int>>, align: CellAlign): TableGrid {
        val base = (aligns ?: List(rowCount + 1) { List(columnCount) { CellAlign.Left } }).map { it.toMutableList() }
        cells.forEach { (r, c) -> if (r in base.indices && c in base[r].indices) base[r][c] = align }
        return copy(aligns = base.canonical())
    }

    companion object {
        const val DEFAULT_COL_WIDTH = 140f
        const val MIN_COL_WIDTH = 56f
        const val DEFAULT_ROW_HEIGHT = 44f
        const val MIN_ROW_HEIGHT = 36f

        fun empty(columns: Int = 2, rows: Int = 2): TableGrid =
            TableGrid(
                headers = List(columns) { "" },
                rows = List(rows) { List(columns) { "" } },
            )
    }
}
