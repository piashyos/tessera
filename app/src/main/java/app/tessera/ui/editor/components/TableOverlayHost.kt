package app.tessera.ui.editor.components

import android.content.Context
import android.graphics.Rect
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import app.tessera.core.text.markdownblocks.CellAlign
import app.tessera.core.text.markdownblocks.TableGrid
import app.tessera.core.text.notedoc.FormatTarget
import app.tessera.core.text.notedoc.Inline
import app.tessera.core.text.notedoc.activeMarks
import app.tessera.core.text.notedoc.clearMarks
import app.tessera.core.text.notedoc.hasFormattableText
import app.tessera.core.text.notedoc.parseInline
import app.tessera.core.text.notedoc.serializeInline
import app.tessera.core.text.notedoc.toggleMark
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.ui.editor.engine.TableZone
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.editor.engine.tableZones
import kotlin.math.abs

/** What the screen's contextual table bar shows while a cell holds the focus (the native editor), and what its buttons do. */
class TableBarState(
    val canRemoveRow: Boolean,
    val canRemoveColumn: Boolean,
    val canMoveUp: Boolean,
    val canMoveDown: Boolean,
    val onAddRow: () -> Unit,
    val onRemoveRow: () -> Unit,
    val onAddColumn: () -> Unit,
    val onRemoveColumn: () -> Unit,
    val onMoveUp: () -> Unit,
    val onMoveDown: () -> Unit,
    val onDeleteTable: () -> Unit,
    val format: TableFormatBar? = null,
    val selecting: Boolean = false,
    val onExitSelection: () -> Unit = {},
)

/** The theme the overlays are drawn in: they are separate compositions and know nothing of the screen's. */
internal class OverlayTheme(val colors: ColorScheme, val typography: Typography, val shapes: Shapes, val classic: Boolean = false)

/**
 * The editor and, over each table of its text, an overlay with the table's cells ([TableBlockEditor], phase 2 spec §4 variant A, plan E1).
 *
 * - **Placement.** The span reserves the table's room, the overlay sits on it: before every draw of the editor (the same pass, so a scroll never
 *   shows the overlay a frame late) each overlay gets the rect of its table. The height goes the other way: an overlay's measured height is what
 *   the span reserves, in the same layout pass.
 * - **Touch.** A vertical drag that starts on an overlay scrolls the document (the overlay would keep the gesture): once it is clearly vertical
 *   the host takes it and hands it to the editor. A tap, and a sideways drag, stay with the cells.
 * - **Edits.** A cell edit is shown at once and committed as one step of the history when its cell loses the focus, after a pause of
 *   [COMMIT_PAUSE_MS], or before any command ([commitCells]).
 * - **Keyboard.** A cell that gets the focus at the bottom edge is lifted above the keyboard ([requestChildRectangleOnScreen]).
 */
internal class TableOverlayHost(context: Context, val editor: TesseraEditText) : FrameLayout(context) {
    var theme by mutableStateOf<OverlayTheme?>(null)

    /** The contextual bar of the screen: the state while a cell has the focus, `null` otherwise. */
    var onTableBar: ((TableBarState?) -> Unit)? = null

    private var overlays = ArrayList<Overlay>()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var overlayGesture = false
    private var dragging = false
    private var lastReveal: Pair<View, Rect>? = null

    private val placeAfterTextChange = Runnable { if (isAttachedToWindow) place() }

    init {
        addView(editor, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        editor.onEditInSelectionMode = { overlays.firstOrNull { it.selecting }?.exitSelection() }
        editor.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                removeCallbacks(placeAfterTextChange)
                postOnAnimation(placeAfterTextChange)
            }
        })
    }

    private val placeBeforeDraw = android.view.ViewTreeObserver.OnPreDrawListener { place(); true }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(placeBeforeDraw)
    }

    override fun onDetachedFromWindow() {
        cancelPress()
        selectGesture = false
        viewTreeObserver.removeOnPreDrawListener(placeBeforeDraw)
        super.onDetachedFromWindow()
    }

    /** Commits every cell edit that is waiting (leaving the screen, a command of the editor, the bar). */
    fun commitCells() {
        for (o in overlays) o.commit()
    }

    /**
     * An overlay belongs to a table, not to a place in the list: one that shows a grid keeps it when the text is rebuilt around it (a collaborator
     * inserted a table above), so the cell that has the focus stays in its own table. First by the grid (the nearest to where the overlay was), then
     * what is left by order; an overlay left without a table goes.
     */
    private fun place() {
        val zones = editor.tableZones()
        val claimed = arrayOfNulls<Overlay>(zones.size)
        val free = ArrayList(overlays)
        for (o in overlays) {
            val g = o.committed ?: continue
            val zi = zones.indices.filter { claimed[it] == null && zones[it].grid == g }.minByOrNull { abs(it - o.index) } ?: continue
            claimed[zi] = o
            free -= o
        }
        for (zi in zones.indices) if (claimed[zi] == null) {
            claimed[zi] = if (free.isNotEmpty()) free.removeAt(0) else Overlay(zones[zi].grid).also { addView(it, LayoutParams(zones[zi].rect.width().coerceAtLeast(1), ViewGroup.LayoutParams.WRAP_CONTENT)) }
        }
        for (o in free) { o.commit(); o.release(); removeView(o) }
        overlays = ArrayList(claimed.map { it!! })
        overlays.forEachIndexed { i, o -> o.index = i }
        // an overlay that was just added is measured now, so its height is the span's in this pass and not only after the next frame
        for (o in overlays) if (o.height == 0 && o.isAttachedToWindow) {
            val w = o.layoutParams.width.coerceAtLeast(1)
            o.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            if (o.measuredHeight > 0) o.layout(0, 0, w, o.measuredHeight)
        }
        zones.forEachIndexed { i, z -> overlays[i].place(i, z) }
        // the screen's bar follows the overlay that has the focus, whatever order the focus callbacks came in
        val active = overlays.firstOrNull { it.selecting } ?: overlays.firstOrNull { it.cellFocused }
        if (active !== focusedOverlay) { focusedOverlay = active; editor.handlesHidden = active != null; publish() }
    }

    /** An overlay is as high as its table: it is measured without a limit (the room of the host is not the table's), the note scrolls with it. */
    override fun measureChildWithMargins(child: View, parentWidthMeasureSpec: Int, widthUsed: Int, parentHeightMeasureSpec: Int, heightUsed: Int) {
        if (child !is Overlay) return super.measureChildWithMargins(child, parentWidthMeasureSpec, widthUsed, parentHeightMeasureSpec, heightUsed)
        val lp = child.layoutParams as MarginLayoutParams
        val w = getChildMeasureSpec(parentWidthMeasureSpec, paddingLeft + paddingRight + lp.leftMargin + lp.rightMargin + widthUsed, lp.width)
        child.measure(w, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
    }

    /** What a cell asks of the host while its table is on the screen (the screen's bar shows it): only the overlay that has the focus. */
    private var focusedOverlay: Overlay? = null

    private fun publish() = onTableBar?.invoke(focusedOverlay?.barState())

    /** The handles of the editor's own caret are not for a cell that has the focus. */
    private fun cellFocusChanged(o: Overlay, focused: Boolean) {
        if (focused) for (other in overlays) if (other !== o) other.exitSelection()
        if (focused) focusedOverlay = o else if (focusedOverlay === o && !o.selecting) focusedOverlay = null
        editor.handlesHidden = focusedOverlay != null
        publish()
    }

    // ------------------------------------------------------------------ touch

    private var pressOverlay: Overlay? = null
    private var pressCell: Pair<Int, Int>? = null
    private var pressDownTime = 0L
    private var lastX = 0f
    private var lastY = 0f
    private var selectGesture = false

    private var moved = false
    private var multiTouch = false

    private val longPress = Runnable {
        val o = pressOverlay ?: return@Runnable
        val cell = pressCell ?: return@Runnable
        if (!o.isAttachedToWindow || o !in overlays) { cancelPress(); return@Runnable }
        selectGesture = true
        val cancel = MotionEvent.obtain(pressDownTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, lastX - o.translationX, lastY - o.translationY, 0)
        o.dispatchTouchEvent(cancel)
        cancel.recycle()
        parent?.requestDisallowInterceptTouchEvent(true)
        enterSelection(o, cell)
    }

    private fun cancelPress() {
        removeCallbacks(longPress)
        pressOverlay = null
        pressCell = null
    }

    private fun enterSelection(o: Overlay, cell: Pair<Int, Int>) {
        for (other in overlays) if (other !== o) {
            other.exitSelection()
            if (other.cellFocused) other.dropCellFocus()
        }
        o.beginSelection(cell)
    }

    private fun armLongPress(ev: MotionEvent) {
        cancelPress()
        selectGesture = false
        val o = overlays.firstOrNull { it.contains(ev.x, ev.y) } ?: return
        val cell = o.selectableCellAt(ev.x - o.translationX, ev.y - o.translationY) ?: return
        pressOverlay = o
        pressCell = cell
        pressDownTime = ev.downTime
        postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
    }

    private fun trackSelection(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> pressOverlay?.let { it.extendSelection(ev.x - it.translationX, ev.y - it.translationY) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { selectGesture = false; pressOverlay = null }
        }
        return true
    }

    private fun tapInSelectionMode(ev: MotionEvent): Boolean {
        val sel = overlays.firstOrNull { it.selecting } ?: return false
        val cell = sel.cellAtHost(ev.x, ev.y)
        if (cell == null) {
            sel.exitSelection()
            return false
        }
        sel.toggleCell(cell)
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && actsOnText(event)) overlays.firstOrNull { it.selecting }?.exitSelection()
        return super.dispatchKeyEvent(event)
    }

    private fun actsOnText(event: KeyEvent): Boolean {
        val key = event.keyCode
        if (event.isCtrlPressed || event.isMetaPressed) return key in TEXT_SHORTCUT_KEYS
        return event.isPrintingKey || key in TEXT_KEYS
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        lastX = ev.x; lastY = ev.y
        if (selectGesture) return trackSelection(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; dragging = false; moved = false; multiTouch = false
                overlayGesture = overlays.any { it.contains(ev.x, ev.y) }
                armLongPress(ev)
            }
            MotionEvent.ACTION_POINTER_DOWN -> { multiTouch = true; cancelPress() }
            MotionEvent.ACTION_MOVE ->
                if (!moved && (abs(ev.y - downY) > slop || abs(ev.x - downX) > slop)) { moved = true; cancelPress() }
        }
        if (ev.actionMasked == MotionEvent.ACTION_UP) {
            cancelPress()
            if (!moved && !multiTouch && !dragging && tapInSelectionMode(ev)) { overlayGesture = false; return true }
        }
        if (ev.actionMasked == MotionEvent.ACTION_CANCEL) cancelPress()
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE ->
                if (overlayGesture && !dragging && abs(ev.y - downY) > slop && abs(ev.y - downY) > abs(ev.x - downX)) {
                    dragging = true
                    // the editor never saw the start of this gesture: it gets it now, from where the finger went down
                    val down = MotionEvent.obtain(ev.downTime, ev.downTime, MotionEvent.ACTION_DOWN, downX, downY, 0)
                    editor.dispatchTouchEvent(down)
                    down.recycle()
                    editor.dispatchTouchEvent(ev)
                }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> overlayGesture = false
        }
        return dragging
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (selectGesture) return trackSelection(ev)
        if (!dragging) return super.onTouchEvent(ev)
        editor.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) { dragging = false; overlayGesture = false }
        return true
    }

    // ------------------------------------------------------------------ keyboard

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // the keyboard took room: the cell that has the focus is lifted again
        if (h < oldh) lastReveal?.let { (child, r) -> if (overlays.any { it === child && it.cellFocused }) reveal(child, r) }
    }

    /** A cell asks to be shown (the compose root forwards it up the views): the editor scrolls so that the cell is above the bottom edge. */
    override fun requestChildRectangleOnScreen(child: View, rect: Rect, immediate: Boolean): Boolean {
        if (child !is Overlay) return super.requestChildRectangleOnScreen(child, rect, immediate)
        lastReveal = child to Rect(rect)
        return reveal(child, rect)
    }

    private fun reveal(child: View, rect: Rect): Boolean {
        val margin = (16 * resources.displayMetrics.density).toInt()
        val bottom = child.translationY + rect.bottom + margin
        val top = child.translationY + rect.top - margin
        val l = editor.layout
        val maxScroll = ((l?.height ?: 0) + editor.totalPaddingTop + editor.totalPaddingBottom - editor.height).coerceAtLeast(0)
        val delta = when {
            bottom > height - editor.bottomInset -> (bottom - (height - editor.bottomInset)).toInt() // above the panel, not just the edge
            top < 0 -> top.toInt()
            else -> 0
        }
        val target = (editor.scrollY + delta).coerceIn(0, maxScroll)
        if (target != editor.scrollY) editor.scrollTo(0, target)
        return true
    }

    // ------------------------------------------------------------------ the overlay of one table

    private inner class Overlay(first: TableGrid) : FrameLayout(context) {
        var index = 0
        private val compose = ComposeView(context)
        var ps = -1
        var committed: TableGrid? = first
        private var shown by mutableStateOf<TableGrid?>(first)
        var dirty = false
            private set
        private var anyCellFocused = false
        private var focusedCells = 0 // cells that have the focus (a move from a cell to the next one is a loss and a gain in either order)
        var cellFocused by mutableStateOf(false)
            private set
        private var readOnly by mutableStateOf(false)
        private val commitRunnable = Runnable { commit() }
        val geometry = TableCellGeometry()
        private var selection by mutableStateOf<Set<Pair<Int, Int>>>(emptySet())
        private var anchor: Pair<Int, Int>? = null
        var selecting by mutableStateOf(false)
            private set
        private var formatCell: TableCellState? = null
        private var formatRow = 0
        private var formatCol = 0

        private val cellRegistry: (Int, Int, TableCellState, Boolean) -> Unit = { row, col, state, focused ->
            if (focused) {
                formatCell?.onViewChange = null
                formatCell = state
                formatRow = row
                formatCol = col
                state.onViewChange = { if (focusedOverlay === this) publish() }
            } else if (formatCell === state) {
                state.onViewChange = null
                formatCell = null
                post { if (focusedOverlay === this) publish() }
            }
        }

        init {
            addView(compose, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            compose.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            compose.setContent {
                val th = theme
                val grid = shown
                if (th != null && grid != null) {
                    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                    val motion = if (th.classic) MotionScheme.standard() else MaterialTheme.motionScheme
                    CompositionLocalProvider(LocalClassicMaterial provides th.classic, LocalTableCellRegistry provides cellRegistry, LocalTableCellGeometry provides geometry, LocalTableSelection provides selection) {
                        MaterialTheme(colorScheme = th.colors, motionScheme = motion, typography = th.typography, shapes = th.shapes) {
                            TableBlockEditor(
                                grid = grid,
                                onGridChange = ::edit,
                                modifier = Modifier.fillMaxWidth(),
                                onCellFocusChanged = ::onCellFocus,
                                readOnly = readOnly,
                                enterMovesOn = true,
                                onEnterInLastCell = { commit(); editor.focusAfterTable(ps) },
                            )
                        }
                    }
                }
            }
            addOnLayoutChangeListener { _, _, t, _, b, _, _, _, _ -> editor.reportTableHeight(index, b - t) }
        }

        fun release() {
            if (pressOverlay === this) cancelPress()
            exitSelection()
            removeCallbacks(commitRunnable)
            if (focusedOverlay === this) cellFocusChanged(this, false)
            compose.disposeComposition()
        }

        fun selectableCellAt(x: Float, y: Float): Pair<Int, Int>? {
            if (readOnly) return null
            val cell = geometry.cellAt(x, y) ?: return null
            return if (formatCell != null && cell == formatRow to formatCol) null else cell
        }

        fun dropCellFocus() = compose.clearFocus()

        fun cellAtHost(x: Float, y: Float): Pair<Int, Int>? = geometry.cellAt(x - translationX, y - translationY)

        fun toggleCell(cell: Pair<Int, Int>) {
            val next = if (cell in selection) selection - cell else selection + cell
            if (next.isEmpty()) { exitSelection(); return }
            selection = next
            if (focusedOverlay === this) publish()
        }

        private fun clampSelection() {
            if (!selecting) return
            val g = shown ?: return
            val kept = selection.filterTo(HashSet()) { (r, c) -> r in 0..g.rowCount && c in 0 until g.columnCount }
            if (kept.isEmpty()) { exitSelection(); return }
            if (kept != selection) selection = kept
            anchor = anchor?.let { (r, c) -> minOf(r, g.rowCount) to minOf(c, g.columnCount - 1) }
            if (focusedOverlay === this) publish()
        }

        fun beginSelection(cell: Pair<Int, Int>) {
            selecting = true
            anchor = cell
            selection = setOf(cell)
            if (cellFocused) compose.clearFocus()
            editor.holdScrollInMode()
            context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
            cellFocusChanged(this, true)
        }

        fun extendSelection(x: Float, y: Float) {
            val from = anchor ?: return
            val to = geometry.cellAt(x, y) ?: return
            val next = rectangleOf(from, to)
            if (next != selection) {
                selection = next
                if (focusedOverlay === this) publish()
            }
        }

        fun exitSelection() {
            if (!selecting) return
            selecting = false
            editor.scrollModeEnded()
            anchor = null
            selection = emptySet()
            if (focusedOverlay === this && !cellFocused) focusedOverlay = null
            editor.handlesHidden = focusedOverlay != null
            publish()
        }

        fun contains(x: Float, y: Float): Boolean =
            visibility == VISIBLE && x >= translationX && x <= translationX + width && y >= translationY && y <= translationY + height

        /** Puts the overlay on the table's rect and brings what it shows up to the document (an undo, an update from outside). */
        fun place(i: Int, z: TableZone) {
            index = i
            val moved = ps != z.ps
            ps = z.ps
            readOnly = !editor.editable
            if (readOnly && selecting) exitSelection()
            var fromDocument = moved
            if (z.grid != committed) { // the document's table is not the one last seen
                if (dirty) commit() // an edit that waits is the user's and wins (spec §6.9); the host has committed it before any update from outside
                else {
                    committed = z.grid
                    shown = z.grid
                    clampSelection()
                    fromDocument = true
                    if (cellFocused) compose.clearFocus() // the table under the focus is another one now
                    announceContentChange() // the accessibility tree learns the new text of the cells (an undo or a redo of an edit)
                }
            }
            if (fromDocument && focusedOverlay === this) publish() // what the bar can do (move up, move down) depends on where the table is
            val w = z.rect.width().coerceAtLeast(1)
            if (layoutParams.width != w) layoutParams = layoutParams.also { it.width = w }
            translationX = z.rect.left.toFloat()
            translationY = z.rect.top.toFloat()
            // the note's area clips the table as it clips the text: what is above or below the host is not drawn (no table over the screen's header)
            val top = (-z.rect.top).coerceAtLeast(0)
            val bottom = (this@TableOverlayHost.height - z.rect.top).coerceAtMost(maxOf(height, 1))
            // the table moved under the finger's keyboard: Compose is told, or the handle of the cell stays where the cell was (it reads positions on layout)
            if (cellFocused && translationY != lastTy) compose.requestLayout()
            lastTy = translationY
            clipBounds = if (bottom > top) Rect(0, top, maxOf(w, width), bottom) else Rect(0, 0, 0, 0)
        }

        private var lastTy = 0f

        /**
         * The accessibility client keeps a cache of the nodes: a change of the whole subtree is announced (the cells' text after an undo, the caret
         * of a cell that has just been focused, which the framework reports late while the keyboard comes up).
         */
        fun announceContentChange() {
            val am = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java) ?: return
            if (!am.isEnabled) return
            compose.post {
                val ev = android.view.accessibility.AccessibilityEvent.obtain(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
                ev.contentChangeTypes = android.view.accessibility.AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
                ev.setSource(compose)
                compose.parent?.requestSendAccessibilityEvent(compose, ev)
            }
        }

        fun edit(g: TableGrid) {
            if (g == shown) return
            shown = g
            clampSelection()
            dirty = true
            removeCallbacks(commitRunnable)
            postDelayed(commitRunnable, COMMIT_PAUSE_MS)
            if (focusedOverlay === this) publish() // the bar's buttons depend on the grid
        }

        /** The edit that waits becomes a step of the history (and the Markdown goes out). */
        fun commit() {
            removeCallbacks(commitRunnable)
            if (!dirty) return
            dirty = false
            val g = shown ?: return
            committed = g
            editor.replaceTable(ps, g)
        }

        private fun onCellFocus(focused: Boolean) {
            focusedCells = (focusedCells + if (focused) 1 else -1).coerceAtLeast(0)
            anyCellFocused = focusedCells > 0
            if (!focused) commit() // the focus left a cell: its edit is done
            if (!focused && anyCellFocused) return // another cell of this table still has it
            if (focused) {
                cellFocused = true
                // TextView pulls its selection into view whenever the layout changes, focus or not: with the caret on the table's own paragraph that
                // keeps the table in view while the keyboard comes and a cell grows (without it the document jumps to the caret, wherever it was)
                editor.releaseScrollHold()
                if (editor.selectionStart != ps || editor.selectionEnd != ps) editor.setSelection(ps)
                cellFocusChanged(this, true)
                exitSelection()
                return
            }
            post { // the focus may only be on its way to the next cell
                if (!anyCellFocused) { cellFocused = false; cellFocusChanged(this, false) }
            }
        }

        private fun structure(f: (TableGrid) -> TableGrid) {
            val g = shown ?: return
            edit(f(g))
            commit()
        }

        private fun formatAction(act: (TableCellState) -> String?) {
            val cell = formatCell ?: return
            commit()
            val written = act(cell) ?: return
            val row = formatRow
            val col = formatCol
            structure { g -> if (row == 0) g.setHeader(col, written) else g.setCell(row - 1, col, written) }
        }

        private fun alignCell(align: CellAlign) {
            if (formatCell == null) return
            val row = formatRow
            val col = formatCol
            commit()
            structure { it.withAlign(listOf(row to col), align) }
        }

        private fun cellText(g: TableGrid, row: Int, col: Int): String = if (row == 0) g.headers[col] else g.rows[row - 1][col]

        private fun selectedCells(g: TableGrid): List<Pair<Int, Int>> =
            selection.filter { (r, c) -> r in 0..g.rowCount && c in 0 until g.columnCount }.sortedWith(compareBy({ it.first }, { it.second }))

        private fun targetsOf(g: TableGrid, cells: List<Pair<Int, Int>>): List<FormatTarget> =
            cells.map { (r, c) -> FormatTarget(parseInline(cellText(g, r, c))) }

        private fun selectionFormat(g: TableGrid): TableFormatBar {
            val cells = selectedCells(g)
            val targets = targetsOf(g, cells)
            return TableFormatBar(
                active = activeMarks(targets),
                canFormat = hasFormattableText(targets),
                align = cells.map { (r, c) -> g.alignOf(r, c) }.distinct().singleOrNull(),
                onToggleMark = { mark -> selectionAction { toggleMark(it, mark) } },
                onPlain = { selectionAction { clearMarks(it) } },
                onAlign = ::alignSelection,
            )
        }

        private fun selectionAction(f: (List<FormatTarget>) -> List<Inline>) {
            commit()
            val g = shown ?: return
            val cells = selectedCells(g)
            val targets = targetsOf(g, cells)
            val results = f(targets)
            structure { grid ->
                var out = grid
                cells.forEachIndexed { i, (r, c) ->
                    if (!targets[i].hasText || results[i] == targets[i].inline) return@forEachIndexed
                    val written = serializeInline(results[i])
                    out = if (r == 0) out.setHeader(c, written) else out.setCell(r - 1, c, written)
                }
                out
            }
        }

        private fun alignSelection(align: CellAlign) {
            commit()
            val g = shown ?: return
            val cells = selectedCells(g)
            structure { it.withAlign(cells, align) }
        }

        /** What the screen's table bar shows and does for this table. */
        fun barState(): TableBarState? {
            val g = shown ?: return null
            return TableBarState(
                canRemoveRow = g.rowCount > 0,
                canRemoveColumn = g.columnCount > 1,
                canMoveUp = editor.canMoveTable(ps, -1),
                canMoveDown = editor.canMoveTable(ps, +1),
                onAddRow = { structure { it.addRow() } },
                onRemoveRow = { structure { it.removeRow(it.rowCount - 1) } },
                onAddColumn = { structure { it.addColumn() } },
                onRemoveColumn = { structure { it.removeColumn(it.columnCount - 1) } },
                onMoveUp = { commit(); clearFocus(); editor.moveTable(ps, -1) },
                onMoveDown = { commit(); clearFocus(); editor.moveTable(ps, +1) },
                onDeleteTable = { dirty = false; removeCallbacks(commitRunnable); clearFocus(); editor.deleteObjectAt(ps) },
                selecting = selecting,
                onExitSelection = ::exitSelection,
                format = if (selecting) selectionFormat(g) else formatCell?.let { cell ->
                    TableFormatBar(
                        active = cell.active,
                        canFormat = cell.canFormat,
                        align = g.alignOf(formatRow, formatCol),
                        onToggleMark = { mark -> formatAction { it.toggle(mark) } },
                        onPlain = { formatAction { it.plain() } },
                        onAlign = ::alignCell,
                    )
                },
            )
        }
    }

    private companion object {
        const val COMMIT_PAUSE_MS = 500L
        val TEXT_SHORTCUT_KEYS = setOf(KeyEvent.KEYCODE_V, KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_B, KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_U)
        val TEXT_KEYS = setOf(
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_TAB,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN,
        )
    }
}
