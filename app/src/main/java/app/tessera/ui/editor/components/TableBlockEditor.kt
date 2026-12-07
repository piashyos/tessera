package app.tessera.ui.editor.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import app.tessera.core.ui.theme.TesseraMotion
import androidx.compose.foundation.border
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tessera.R
import app.tessera.core.text.markdownblocks.CellAlign
import app.tessera.core.text.markdownblocks.TableGrid
import app.tessera.core.text.notedoc.Mark
import app.tessera.core.ui.theme.LocalClassicMaterial
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatClear
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatStrikethrough
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.Remove

/**
 * Inline table editor. The grid sits DIRECTLY on the editor canvas (no card container — a nested
 * block read as "an editor inside the editor"), every row shares the same background, and rows
 * grow with their content ([IntrinsicSize.Min]; the tallest cell wins). Structure operations are
 * NOT drawn on the table at all: focusing any cell surfaces [TableActionsBar] in the editor's
 * bottom toolbar — the Google Docs / OneNote mobile pattern (contextual table controls above the
 * keyboard) — via [onCellFocusChanged].
 */
@Composable
fun TableBlockEditor(
    grid: TableGrid,
    onGridChange: (TableGrid) -> Unit,
    modifier: Modifier = Modifier,
    onCellFocusChanged: (Boolean) -> Unit = {},
    /** The native editor's overlay (phase 2 §4): the cells are not editable and have no resize strip; the table still scrolls sideways. */
    readOnly: Boolean = false,
    /**
     * Enter in a cell. `false` (the Aztec path): the cell takes a line break. `true`: Enter goes to the next cell and never into the text (a
     * line break in a cell is lost in GFM); in the last cell it calls [onEnterInLastCell].
     */
    enterMovesOn: Boolean = false,
    onEnterInLastCell: () -> Unit = {},
) {
    val density = LocalDensity.current
    val focus = LocalFocusManager.current
    val widths = grid.colWidths ?: List(grid.columnCount) { TableGrid.DEFAULT_COL_WIDTH }
    // the cell after [row] / [col]: the focus moves in reading order; the last cell hands the caret on
    // after the edit that brought the break is over (a focus that moves inside the keyboard's own edit is lost): on the next frame
    val scope = rememberCoroutineScope()
    val currentGrid by rememberUpdatedState(grid)
    fun enter(row: Int, col: Int) {
        scope.launch {
            withFrameNanos { }
            val g = currentGrid
            if (row == g.rowCount && col == g.columnCount - 1) onEnterInLastCell() else focus.moveFocus(FocusDirection.Next)
        }
    }

    // The grid scrolls horizontally so adding columns grows the table sideways
    // (fixed/min column widths) instead of cramming columns into the screen width.
    Column(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
    ) {
        TableRow(
            cells = grid.headers,
            widths = widths,
            isHeader = true,
            visualRow = 0,
            aligns = grid.aligns?.getOrNull(0).orEmpty(),
            onCellChange = { c, v -> onGridChange(grid.setHeader(c, v)) },
            onColResize = { c, dxPx ->
                onGridChange(grid.withColWidth(c, widths[c] + with(density) { dxPx.toDp().value }))
            },
            onCellFocusChanged = onCellFocusChanged,
            readOnly = readOnly,
            onEnter = if (enterMovesOn) { c -> enter(0, c) } else null,
        )
        grid.rows.forEachIndexed { rowIdx, row ->
            TableRow(
                cells = row,
                widths = widths,
                isHeader = false,
                visualRow = rowIdx + 1,
                aligns = grid.aligns?.getOrNull(rowIdx + 1).orEmpty(),
                onCellChange = { c, v -> onGridChange(grid.setCell(rowIdx, c, v)) },
                onColResize = { c, dxPx ->
                    onGridChange(grid.withColWidth(c, widths[c] + with(density) { dxPx.toDp().value }))
                },
                onCellFocusChanged = onCellFocusChanged,
                readOnly = readOnly,
                onEnter = if (enterMovesOn) { c -> enter(rowIdx + 1, c) } else null,
            )
        }
    }
}

class TableFormatBar(
    val active: Set<Mark>,
    val canFormat: Boolean,
    val align: CellAlign?,
    val onToggleMark: (Mark) -> Unit,
    val onPlain: () -> Unit,
    val onAlign: (CellAlign) -> Unit,
)

/**
 * Contextual table toolbar rendered in the editor's bottom pill while a table cell is focused:
 * `Строка +/−  |  Столбец +/−  |  ↑ ↓`. Labels disambiguate the +/- pairs; move/remove are
 * disabled at the structure's boundaries.
 */
@Composable
fun TableActionsBar(
    canRemoveRow: Boolean,
    canRemoveColumn: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onAddRow: () -> Unit,
    onRemoveRow: () -> Unit,
    onAddColumn: () -> Unit,
    onRemoveColumn: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDeleteTable: () -> Unit,
    modifier: Modifier = Modifier,
    format: TableFormatBar? = null,
    selecting: Boolean = false,
    onExitSelection: () -> Unit = {},
) {
    val classic = LocalClassicMaterial.current
    Row(
        modifier = modifier
            .then(if (classic) Modifier else Modifier.height(48.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        AnimatedVisibility(
            visible = selecting,
            enter = fadeIn(TesseraMotion.smoothSpring()) + expandHorizontally(TesseraMotion.smoothSpring(), expandFrom = Alignment.Start),
            exit = fadeOut(TesseraMotion.smoothSpring()) + shrinkHorizontally(TesseraMotion.smoothSpring(), shrinkTowards = Alignment.Start),
        ) {
            TableActionButton(Icons.Rounded.Close, R.string.table_selection_close, onClick = onExitSelection)
        }
        if (format != null) {
            FormatToggle(Icons.Rounded.FormatBold, R.string.toolbar_bold, active = Mark.Bold in format.active, enabled = format.canFormat) { format.onToggleMark(Mark.Bold) }
            FormatToggle(Icons.Rounded.FormatItalic, R.string.toolbar_italic, active = Mark.Italic in format.active, enabled = format.canFormat) { format.onToggleMark(Mark.Italic) }
            FormatToggle(Icons.Rounded.FormatUnderlined, R.string.toolbar_underline, active = Mark.Underline in format.active, enabled = format.canFormat) { format.onToggleMark(Mark.Underline) }
            FormatToggle(Icons.Rounded.FormatStrikethrough, R.string.toolbar_strikethrough, active = Mark.Strike in format.active, enabled = format.canFormat) { format.onToggleMark(Mark.Strike) }
            TableActionButton(Icons.Rounded.FormatClear, R.string.table_plain, enabled = format.canFormat, onClick = format.onPlain)
            TableGroupSeparator()
            FormatToggle(Icons.Rounded.FormatAlignLeft, R.string.table_align_left, active = format.align == CellAlign.Left) { format.onAlign(CellAlign.Left) }
            FormatToggle(Icons.Rounded.FormatAlignCenter, R.string.table_align_center, active = format.align == CellAlign.Center) { format.onAlign(CellAlign.Center) }
            FormatToggle(Icons.Rounded.FormatAlignRight, R.string.table_align_right, active = format.align == CellAlign.Right) { format.onAlign(CellAlign.Right) }
            TableGroupSeparator()
        }
        Text(
            text = stringResource(R.string.table_row),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TableActionButton(Icons.Rounded.Add, R.string.table_add_row, onClick = onAddRow)
        TableActionButton(Icons.Rounded.Remove, R.string.table_remove_row, enabled = canRemoveRow, onClick = onRemoveRow)

        TableGroupSeparator()
        Text(
            text = stringResource(R.string.table_column),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TableActionButton(Icons.Rounded.Add, R.string.table_add_column, onClick = onAddColumn)
        TableActionButton(Icons.Rounded.Remove, R.string.table_remove_column, enabled = canRemoveColumn, onClick = onRemoveColumn)

        TableGroupSeparator()
        TableActionButton(Icons.Rounded.ArrowUpward, R.string.table_move_up, enabled = canMoveUp, onClick = onMoveUp)
        TableActionButton(Icons.Rounded.ArrowDownward, R.string.table_move_down, enabled = canMoveDown, onClick = onMoveDown)

        TableGroupSeparator()
        TableActionButton(
            icon = Icons.Rounded.Delete,
            contentDescriptionRes = R.string.table_delete,
            tint = if (classic) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            onClick = onDeleteTable,
        )
    }
}

@Composable
private fun TableGroupSeparator() {
    if (LocalClassicMaterial.current) {
        VerticalDivider(modifier = Modifier.padding(horizontal = 6.dp).height(24.dp))
        return
    }
    Box(
        Modifier
            .padding(horizontal = 6.dp)
            .width(1.dp)
            .height(24.dp),
    ) {
        Surface(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.fillMaxHeight().width(1.dp)) {}
    }
}

@Composable
private fun TableActionButton(
    icon: ImageVector,
    contentDescriptionRes: Int,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit,
) {
    if (LocalClassicMaterial.current) {
        IconButton(onClick = onClick, enabled = enabled) {
            Icon(imageVector = icon, contentDescription = stringResource(contentDescriptionRes))
        }
        return
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        color = Color.Transparent,
        contentColor = if (enabled) tint else tint.copy(alpha = 0.38f),
        modifier = Modifier.size(36.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = stringResource(contentDescriptionRes),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun TableRow(
    cells: List<String>,
    widths: List<Float>,
    isHeader: Boolean,
    visualRow: Int,
    aligns: List<CellAlign>,
    onCellChange: (Int, String) -> Unit,
    onColResize: (Int, Float) -> Unit,
    onCellFocusChanged: (Boolean) -> Unit,
    readOnly: Boolean,
    onEnter: ((Int) -> Unit)?,
) {
    val outline = MaterialTheme.colorScheme.outlineVariant
    // IntrinsicSize.Min lets the tallest cell set the row height — every cell then fills
    // that height, so borders stay continuous while text wraps freely.
    Row(
        modifier = Modifier
            .height(IntrinsicSize.Min)
            .heightIn(min = 32.dp),
    ) {
        cells.forEachIndexed { idx, value ->
            val geometry = LocalTableCellGeometry.current
            val coordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }
            val cellKey by rememberUpdatedState(visualRow to idx)
            DisposableEffect(Unit) {
                onDispose { if (geometry?.cells?.get(cellKey) === coordsHolder[0]) geometry?.cells?.remove(cellKey) }
            }
            val selected = (visualRow to idx) in LocalTableSelection.current
            val selectedColor by selectedCellColor(selected)
            val selectedLabel = stringResource(R.string.table_cell_selected)
            Box(
                modifier = Modifier
                    .width(widths.getOrElse(idx) { TableGrid.DEFAULT_COL_WIDTH }.dp)
                    .fillMaxHeight()
                    .heightIn(min = 32.dp)
                    .onGloballyPositioned { coordsHolder[0] = it; geometry?.cells?.put(cellKey, it) }
                    .background(selectedColor)
                    .border(0.5.dp, outline),
            ) {
                // The field keeps its own selection and composition (a `TextFieldValue`), the text is the grid's. A keyboard commits its composing word and the
                // line break of Enter in one edit, so Enter is read from where the caret stands, not from the text being the old one plus a break.
                val cell = remember { TableCellState(value) }
                if (value != cell.emitted) cell.adopt(value)
                val registry by rememberUpdatedState(LocalTableCellRegistry.current)
                val position by rememberUpdatedState(visualRow to idx)
                var registered by remember { mutableStateOf(false) }
                DisposableEffect(cell) {
                    onDispose { if (registered) registry?.invoke(position.first, position.second, cell, false) }
                }
                var hadFocus by remember { mutableStateOf(false) }
                val markColors = CellMarkColors(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.surfaceContainerHigh)
                val transformation = remember(cell.inline, markColors) { cellTransformation(cell.inline, markColors) }
                BasicTextField(
                    value = cell.field,
                    visualTransformation = transformation,
                    onValueChange = { v ->
                        if (onEnter == null || '\n' !in v.text) {
                            cell.edit(v)?.let { onCellChange(idx, it) }
                        } else {
                            val caret = v.selection.start
                            val atBreak = v.selection.collapsed && caret > 0 && v.text[caret - 1] == '\n'
                            // the break typed at the caret is Enter, any other line break is a paste: flattened (a cell is one line of GFM)
                            val kept = if (atBreak) v.text.removeRange(caret - 1, caret) else v.text
                            val flat = kept.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
                            cell.edit(TextFieldValue(flat, TextRange((if (atBreak) caret - 1 else v.selection.end).coerceIn(0, flat.length))))?.let { onCellChange(idx, it) }
                            if (atBreak) onEnter(idx)
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = if (onEnter != null) ImeAction.Next else ImeAction.Default),
                    keyboardActions = KeyboardActions(onNext = { onEnter?.invoke(idx) }),
                    readOnly = readOnly,
                    enabled = !readOnly,
                    textStyle = LocalTextStyle.current.merge(
                        MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
                            textAlign = aligns.getOrElse(idx) { CellAlign.Left }.toTextAlign(),
                        ),
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .semantics { if (selected) { stateDescription = selectedLabel; semanticsSelected = true } }
                        .onPreviewKeyEvent { e -> // a hardware Enter never reaches the text
                            if (onEnter != null && e.key == Key.Enter && e.type == KeyEventType.KeyDown) { onEnter(idx); true } else false
                        }
                        .onFocusChanged {
                            // a cell taken by a tap that the field did not place the caret for starts with it at the end of the text (never at 0)
                            if (it.isFocused && cell.field.selection == TextRange.Zero && cell.field.text.isNotEmpty()) cell.field = cell.field.copy(selection = TextRange(cell.field.text.length))
                            if (it.isFocused != registered) {
                                registered = it.isFocused
                                registry?.invoke(position.first, position.second, cell, it.isFocused)
                            }
                            if (!it.isFocused) cell.pending = emptySet()
                            // a field reports its state when it is first composed: a "lost" from a cell that never had the focus is nothing (a new
                            // row or column would take the table bar from the cell that does have it). Only a change of this cell's own focus counts.
                            if (it.isFocused != hadFocus) { hadFocus = it.isFocused; onCellFocusChanged(it.isFocused) }
                        },
                )
                // Right-edge handle: drag horizontally to resize this column.
                if (!readOnly) ResizeHandle(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(14.dp)
                        .fillMaxHeight(),
                    onDelta = { onColResize(idx, it) },
                )
            }
        }
    }
}

/**
 * A thin, invisible drag strip reporting the x-delta (column resize). Keyed by [Unit] so an
 * in-flight gesture survives the recompositions triggered by committing each delta through
 * the grid.
 */
@Composable
private fun ResizeHandle(
    modifier: Modifier,
    onDelta: (Float) -> Unit,
) {
    val current by rememberUpdatedState(onDelta)
    Box(
        modifier = modifier.pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
                change.consume()
                current(dragAmount.x)
            }
        },
    )
}
