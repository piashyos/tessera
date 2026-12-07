package app.tessera.ui.editor.screen

import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.WindowInsets
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performScrollTo
import app.tessera.R
import app.tessera.core.text.markdownblocks.CellAlign
import app.tessera.core.text.markdownblocks.TableGrid
import app.tessera.core.ui.UiTestTags
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.editor.engine.savePng
import app.tessera.ui.editor.engine.tableZones
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout

@HiltAndroidTest
class NativeTableFormatTest : NativeAppTest() {
    @get:Rule(order = 2)
    val timeout: Timeout = Timeout.builder().withTimeout(10L, TimeUnit.MINUTES).withLookingForStuckThread(true).build()

    private lateinit var t: Tables
    private val ctx get() = app.instrumentation.targetContext
    private fun s(id: Int) = ctx.getString(id)
    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
    private fun log(msg: String) = Log.i(TAG, msg)
    private fun flat(md: String) = md.replace("\n", "\\n")

    private val grid = TableGrid(
        listOf("Name", "Qty", "Note"),
        listOf(listOf("apple", "3", ""), listOf("**pear**", "**1**", "green"), listOf("plum", "7", "violet")),
    )

    private fun md0(g: TableGrid = grid) =
        note(*(1..8).map(::lorem).toTypedArray(), "Top line", g, "Bottom line", *(9..20).map(::lorem).toTypedArray())

    private fun open(id: String, md: String): TesseraEditText {
        app.launch()
        app.seed(id, md, System.currentTimeMillis())
        return reopen(id)
    }

    private fun reopen(id: String): TesseraEditText {
        val e = app.open(id)
        t = Tables(app)
        t.awaitOverlays(e, 1)
        t.awaitImeStill(e)
        t.scrollTableTo(e, dp(160))
        return e
    }

    private fun scrollY(e: TesseraEditText) = app.ui { e.scrollY }

    private fun focusCell(e: TesseraEditText, text: String) {
        t.scrollTableTo(e, dp(160))
        t.tapCell(text)
        t.awaitIme(e)
        compose.waitUntil(5_000) { compose.has(s(R.string.table_add_row)) }
    }

    private fun barNode(desc: String): SemanticsNodeInteraction {
        val row = s(R.string.table_add_row)
        compose.waitUntil(5_000) { compose.has(desc) && compose.has(row) }
        val rowY = compose.onAllNodesWithContentDescription(row).fetchSemanticsNodes().first().boundsInWindow.center.y
        val nodes = compose.onAllNodesWithContentDescription(desc)
        val i = nodes.fetchSemanticsNodes().withIndex().minBy { abs(it.value.boundsInWindow.center.y - rowY) }.index
        return nodes[i]
    }

    private fun barTap(desc: Int) {
        val n = barNode(s(desc))
        runCatching { n.performScrollTo() }
        compose.waitForIdle()
        val c = n.fetchSemanticsNode().boundsInWindow.center
        log("tap \"${s(desc)}\" at $c")
        t.tap(c.x.toInt(), c.y.toInt())
        app.settle(500)
    }

    private fun active(desc: Int): Boolean = barNode(s(desc)).fetchSemanticsNode().config.let {
        it.getOrNull(SemanticsProperties.Selected) == true || it.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.On
    }

    private fun selected() = t.selectedCells(compose, s(R.string.table_cell_selected))

    private fun modeOn() = compose.has(s(R.string.table_selection_close))

    private fun undo() {
        compose.press(s(R.string.toolbar_undo))
        app.settle(700)
    }

    private fun leaveToText(e: TesseraEditText) {
        t.tapText(e, "Bottom line")
        t.awaitIme(e)
    }

    private fun table(e: TesseraEditText) = tablesOf(app.md(e)).single()

    private fun diag(tag: String) {
        val close = compose.has(s(R.string.table_selection_close))
        val composeSelected = compose.onAllNodes(hasStateDescription(s(R.string.table_cell_selected)), useUnmergedTree = true).fetchSemanticsNodes().size
        log("diag $tag: close=$close composeSelected=$composeSelected a11yState=${t.stateNodes()}")
        app.instrumentation.uiAutomation.takeScreenshot()?.let { savePng(ctx, "tcf-diag-$tag", it) }
    }

    @Test
    fun formatAndAlignmentSurviveClosingAndReopeningTheNote() {
        val id = "qa-tcf-persist"
        val e = open(id, md0())
        focusCell(e, "apple")
        barTap(R.string.toolbar_bold)
        barTap(R.string.table_align_center)
        val afterBold = Triple(t.focused()?.first, t.focusedSelection(), t.imeShown(e))
        focusCell(e, "violet")
        t.selectInFocused(0, 3)
        val before = t.focusedSelection()
        barTap(R.string.toolbar_italic)
        val afterItalic = Triple(t.focused()?.first, t.focusedSelection(), t.imeShown(e))
        focusCell(e, "Qty")
        barTap(R.string.table_align_right)
        val shown = app.md(e)
        runCatching { app.back() }.onFailure {
            val tags = compose.onAllNodesWithTag(UiTestTags.EditorBack).fetchSemanticsNodes().size
            val cards = compose.onAllNodesWithTag(UiTestTags.noteCard(id)).fetchSemanticsNodes().size
            log("diag back: editor=${app.editorOrNull() != null} backTag=$tags card=$cards ime=${t.imeShown(e)}")
            app.instrumentation.uiAutomation.takeScreenshot()?.let { b -> savePng(ctx, "tcf-diag-back", b) }
            throw it
        }
        val saved = app.entity(id)?.content
        log("after Bold + center on apple: $afterBold; violet selection $before, after Italic: $afterItalic; saved ${saved?.let(::flat)}")
        assertEquals("the cell keeps the focus, the caret and the keyboard after Bold", Triple("apple", 5 to 5, true), afterBold)
        assertEquals("the selection was set", 0 to 3, before)
        assertEquals("the cell keeps the focus, the selection and the keyboard after Italic", Triple("violet", 0 to 3, true), afterItalic)
        assertEquals("what the editor showed is what is saved", shown, saved)
        assertTrue("bold apple in the saved table: ${flat(saved!!)}", "| **apple** |" in saved)
        assertTrue("italic part of violet in the saved table: ${flat(saved)}", "*vio*let" in saved)
        assertTrue("the alignment comment: ${flat(saved)}", "<!-- tessera:align=lrl,cll,lll,lll -->" in saved)

        val e2 = reopen(id)
        focusCell(e2, "apple")
        val apple = active(R.string.toolbar_bold) to active(R.string.table_align_center)
        focusCell(e2, "violet")
        t.selectInFocused(0, 3)
        val violet = active(R.string.toolbar_italic) to active(R.string.toolbar_bold)
        focusCell(e2, "Qty")
        val qty = active(R.string.table_align_right)
        t.ua.takeScreenshot()?.let { savePng(ctx, "tcf-persist-reopened", it) }
        app.back()
        val savedAgain = app.entity(id)?.content
        log("reopened: apple bold/center $apple, violet 0..3 italic/bold $violet, Qty right $qty")
        assertEquals("apple shows Bold and Align center as active after reopening", true to true, apple)
        assertEquals("violet 0..3 shows Italic (not Bold) after reopening", true to false, violet)
        assertTrue("Qty shows Align right after reopening", qty)
        assertEquals("opening and tapping cells changes nothing", saved, savedAgain)
    }

    @Test
    fun everyFormatButtonOfTheTableBarIsOneUndoStep() {
        val g0 = grid.withAlign(listOf(2 to 2), CellAlign.Center)
        val m0 = md0(g0)
        val e = open("qa-tcf-undo", m0)
        val base = app.md(e)
        if (base != m0) log("opening rewrote the note: ${flat(m0)} -> ${flat(base)}")
        class Case(val desc: Int, val cell: String, val shown: String, val want: (TableGrid, String) -> Boolean)
        val cases = listOf(
            Case(R.string.toolbar_bold, "apple", "apple") { g, md -> g.rows[0][0] == "**apple**" && "| **apple** |" in md },
            Case(R.string.toolbar_italic, "apple", "apple") { g, md -> g.rows[0][0] == "*apple*" && "| *apple* |" in md },
            Case(R.string.toolbar_underline, "apple", "apple") { g, md -> g.rows[0][0] == "<u>apple</u>" && "| <u>apple</u> |" in md },
            Case(R.string.toolbar_strikethrough, "apple", "apple") { g, md -> g.rows[0][0] == "~~apple~~" && "| ~~apple~~ |" in md },
            Case(R.string.table_plain, "pear", "pear") { g, md -> g.rows[1][0] == "pear" && "**pear**" !in md },
            Case(R.string.table_align_center, "apple", "apple") { g, md -> g.alignOf(1, 0) == CellAlign.Center && "align=lll,cll,llc,lll" in md },
            Case(R.string.table_align_right, "apple", "apple") { g, md -> g.alignOf(1, 0) == CellAlign.Right && "align=lll,rll,llc,lll" in md },
            Case(R.string.table_align_left, "green", "green") { g, md -> g.aligns == null && "align=" !in md },
        )
        val bad = ArrayList<String>()
        for (c in cases) {
            focusCell(e, c.cell)
            barTap(c.desc)
            val after = app.md(e)
            val kept = t.focused()?.first to t.imeShown(e)
            leaveToText(e)
            undo()
            val undone = app.md(e)
            t.awaitOverlays(e, 1)
            log("${s(c.desc)} on ${c.cell}: ${flat(after)} (focus, keyboard $kept) -> undo ${flat(undone)}")
            if (!c.want(tablesOf(after).single(), after)) bad += "${s(c.desc)}: not applied: ${flat(after)}"
            if (kept != (c.shown to true)) bad += "${s(c.desc)}: focus and keyboard after the press $kept"
            if (undone != base) bad += "${s(c.desc)}: one undo gave ${flat(undone)}"
        }
        assertEquals("format buttons", emptyList<String>(), bad)
    }

    @Test
    fun textTypedJustBeforeAButtonIsAStepOfItsOwn() {
        val e = open("qa-tcf-typed", md0())
        val base = app.md(e)
        focusCell(e, "plum")
        t.typeKeys("x")
        barTap(R.string.toolbar_bold)
        val after = table(e).rows[2][0]
        leaveToText(e)
        undo()
        val first = table(e).rows[2][0]
        undo()
        val second = app.md(e)
        log("typed x then Bold: $after; undo -> $first; undo -> ${flat(second)}")
        assertEquals("Bold covers the typed text", "**plumx**", after)
        assertEquals("the first undo takes the bold only", "plumx", first)
        assertEquals("the second undo takes the typing", base, second)
    }

    @Test
    fun boldOnSeveralSelectedCellsFormatsEveryNonEmptyCellInOneStep() {
        val e = open("qa-tcf-select-bold", md0())
        val base = app.md(e)
        focusCell(e, "apple")
        val s0 = scrollY(e)
        t.longPressDrag(compose, t.cell("3"), t.cell("violet"), started = ::modeOn)
        val s1 = scrollY(e)
        t.awaitIme(e, shown = false)
        val sel = selected()
        val focused = t.focused()
        log("long press on 3, drag to violet: selected $sel, focused $focused, scrollY $s0 -> $s1")
        assertEquals("the rectangle 3..violet is selected", listOf("3", "", "1", "green", "7", "violet"), sel)
        assertNull("no cell keeps the focus", focused)
        assertEquals("the drag does not scroll the note", s0, s1)
        assertTrue("the bar shows Done selecting", compose.has(s(R.string.table_selection_close)))

        barTap(R.string.toolbar_bold)
        val bold = app.md(e)
        val g = tablesOf(bold).single()
        val stillSelected = selected()
        val boldActive = active(R.string.toolbar_bold)
        barTap(R.string.table_align_center)
        val centered = app.md(e)
        barTap(R.string.table_selection_close)
        compose.waitUntil(5_000) { !compose.has(s(R.string.table_selection_close)) }
        val afterExit = app.md(e)
        val selAfterExit = selected()
        log("Bold: ${flat(bold)}; selected after $stillSelected, Bold active $boldActive; center: ${flat(centered)}; after exit selected $selAfterExit")
        assertEquals("every non-empty selected cell is bold, the empty one stays empty", listOf(listOf("apple", "**3**", ""), listOf("**pear**", "**1**", "**green**"), listOf("plum", "**7**", "**violet**")), g.rows)
        assertEquals("the header is not touched", grid.headers, g.headers)
        assertFalse("no doubled markers: ${flat(bold)}", "****" in bold)
        assertEquals("the selection stays after the press", sel, stillSelected)
        assertTrue("Bold is active on the selection", boldActive)
        assertTrue("the selected cells are centered: ${flat(centered)}", "align=lll,lcc,lcc,lcc" in centered)
        assertEquals("leaving the mode changes no text", centered, afterExit)
        assertEquals("nothing is selected after Done selecting", emptyList<String>(), selAfterExit)

        leaveToText(e)
        undo()
        val undoAlign = app.md(e)
        undo()
        val undoBold = app.md(e)
        assertEquals("one undo takes the alignment", bold, undoAlign)
        assertEquals("one more undo takes the bold of every cell", base, undoBold)
    }

    @Test
    fun aSelectedCellTellsTalkBackItIsSelected() {
        val e = open("qa-tcf-a11y", md0())
        t.longPressDrag(compose, t.cell("3"), started = ::modeOn)
        val inCompose = selected()
        val checks = t.checkStates()
        log("selected in the Compose semantics $inCompose; checkable/checked of the cell fields $checks")
        assertEquals("the long-pressed cell is selected", listOf("3"), inCompose)
        assertEquals("the field of the selected cell is checkable and checked (TalkBack: checked)", true to true, checks.getValue("3"))
        assertEquals("the fields of the other cells are neither checkable nor checked", emptyMap<String, Pair<Boolean, Boolean>>(), checks.filterKeys { it != "3" }.filterValues { it != (false to false) })
        assertNotNull(e)
    }

    @Test
    fun theSelectionModeTogglesCellsAndEndsByTapBesideOrOutsideBackAndClose() {
        val narrow = grid.copy(colWidths = listOf(80f, 60f, 80f))
        val e = open("qa-tcf-mode", md0(narrow))
        val base = app.md(e)
        val table = t.onScreen(e)
        val cellsRight = t.cell("Note").right
        log("table $table, the last column ends at $cellsRight")
        assertTrue("the table is wider than its cells (a strip to tap beside them)", table.right - cellsRight > dp(60))

        val scrollBefore = scrollY(e)
        t.longPressDrag(compose, t.cell("3"), t.cell("green"), started = ::modeOn)
        log("scrollY before the long press $scrollBefore, after the drag ${scrollY(e)}")
        diag("mode-2x2")
        assertEquals("a 2x2 rectangle", listOf("3", "", "1", "green"), selected())
        t.tap(t.cell("violet").centerX(), t.cell("violet").centerY())
        assertEquals("a tap adds a cell", listOf("3", "", "1", "green", "violet"), selected())
        t.tap(t.cell("violet").centerX(), t.cell("violet").centerY())
        assertEquals("a second tap takes it away", listOf("3", "", "1", "green"), selected())
        t.longPressDrag(compose, t.cell("plum"), started = ::modeOn)
        assertEquals("a new long press is a new selection", listOf("plum"), selected())
        t.tap(t.cell("plum").centerX(), t.cell("plum").centerY())
        assertEquals("the last cell taken away ends the mode", emptyList<String>(), selected())
        assertFalse("no Done selecting", compose.has(s(R.string.table_selection_close)))

        t.longPressDrag(compose, t.cell("3"), started = ::modeOn)
        assertEquals(listOf("3"), selected())
        t.tap(table.right - dp(20), t.cell("3").centerY())
        assertEquals("a tap beside the cells ends the mode", emptyList<String>(), selected())
        assertNull("and focuses no cell", t.focused())

        t.longPressDrag(compose, t.cell("3"), started = ::modeOn)
        assertEquals(listOf("3"), selected())
        t.tapText(e, "Top line")
        assertEquals("a tap outside the table ends the mode", emptyList<String>(), selected())

        t.scrollTableTo(e, dp(160))
        t.longPressDrag(compose, t.cell("3"), started = ::modeOn)
        assertEquals(listOf("3"), selected())
        t.awaitIme(e, shown = false)
        app.instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        app.settle(800)
        assertEquals("Back ends the mode", emptyList<String>(), selected())
        assertNotNull("Back does not close the note", app.editorOrNull())

        t.longPressDrag(compose, t.cell("3"), started = ::modeOn)
        assertEquals(listOf("3"), selected())
        barTap(R.string.table_selection_close)
        compose.waitUntil(5_000) { !compose.has(s(R.string.table_selection_close)) }
        assertEquals("Done selecting ends the mode", emptyList<String>(), selected())
        assertNotNull("the note is still open", app.editorOrNull())
        assertEquals("the mode changed no text", base, app.md(e))
    }

    @Volatile private var phase = "setup"
    private var writes = 0

    private fun watchScroll(e: TesseraEditText) = app.ui {
        e.setOnScrollChangeListener { _, _, y, _, oldY ->
            val n = ++writes
            val ime = e.rootWindowInsets?.getInsets(WindowInsets.Type.ime())?.bottom ?: -1
            val frames = Throwable().stackTrace.drop(1)
            val last = frames.indexOfFirst { it.className == "android.view.ViewRootImpl" }.let { if (it < 0) frames.size - 1 else it }.coerceAtMost(90)
            val l = e.layout
            val line = l?.getLineForOffset(e.selectionEnd.coerceAtLeast(0))
            val caretLine = if (l == null || line == null) "no layout" else "line $line ${l.getLineTop(line)}..${l.getLineBottom(line)}"
            Log.i(TAG, "scroll write #$n [$phase] scrollY $oldY -> $y, ime bottom $ime, caret ${e.selectionStart}..${e.selectionEnd} $caretLine, height ${e.height}, padding ${e.extendedPaddingTop}/${e.extendedPaddingBottom}, bottomInset ${e.bottomInset}, frames ${last + 1} of ${frames.size}")
            frames.take(last + 1).forEachIndexed { i, f -> Log.i(TAG, "scroll write #$n   $i at $f") }
        }
    }

    private data class Frame(val at: Long, val scrollY: Int, val tableTop: Int, val overlayTop: Int?, val ime: Int, val caret: Int, val height: Int)

    private fun frameOf(e: TesseraEditText): Frame {
        val loc = IntArray(2).also { e.getLocationOnScreen(it) }
        val overlay = t.host()?.takeIf { it.childCount > 1 }?.getChildAt(1)?.let { o -> IntArray(2).also { o.getLocationOnScreen(it) }[1] }
        return Frame(SystemClock.uptimeMillis(), e.scrollY, e.tableZones().firstOrNull()?.let { loc[1] + it.rect.top } ?: -1, overlay, e.rootWindowInsets?.getInsets(WindowInsets.Type.ime())?.bottom ?: -1, e.selectionStart, e.height)
    }

    private fun underFinger(e: TesseraEditText, top: String, bring: () -> Unit): List<String> {
        val bad = ArrayList<String>()
        watchScroll(e)
        phase = "caret at the top, table to $top"
        t.tapText(e, "Paragraph 1", atEnd = false)
        t.awaitIme(e)
        bring()
        t.awaitImeStill(e)
        val before = app.ui { frameOf(e) }
        val three = t.cell("3")
        val green = t.cell("green")
        val frames = t.Frames { frameOf(e) }
        var held: Frame? = null
        var heldAt = 0L
        phase = "long press, table at $top"
        frames.start()
        t.longPressDrag(compose, three, green, started = ::modeOn, whileHeld = {
            heldAt = SystemClock.uptimeMillis()
            phase = "keyboard leaving, table at $top"
            val until = heldAt + 3_000
            while (t.imeTop() != null && SystemClock.uptimeMillis() < until) { compose.mainClock.advanceTimeBy(50); Thread.sleep(50) }
            repeat(3) { compose.mainClock.advanceTimeBy(100); Thread.sleep(100) }
            held = app.ui { frameOf(e) }
            phase = "drag to green, table at $top"
        })
        frames.stop()
        val after = app.ui { frameOf(e) }
        val sel = selected()
        val list = frames.list.toList()
        val parked = list.indexOfFirst { it.caret != before.caret }
        val moved = list.firstOrNull { it.scrollY != before.scrollY || it.tableTop != before.tableTop }
        val upFrames = list.drop(parked.coerceAtLeast(0)).takeWhile { it.height == before.height }
        log("table at $top: before $before; ${list.size} frames, caret moved at frame $parked; first moved frame $moved; the keyboard-up layout (height ${before.height}) seen in ${upFrames.size} frames after it, last ${upFrames.lastOrNull()}; held (keyboard gone) $held; after $after; selected $sel")
        list.forEachIndexed { i, f -> log("table at $top frame $i: ${f.at - before.at} ms scrollY ${f.scrollY} table ${f.tableTop} overlay ${f.overlayTop} ime ${f.ime} height ${f.height} caret ${f.caret}") }
        val whileUp = upFrames.filter { it.scrollY != before.scrollY || it.tableTop != before.tableTop }
        if (parked < 0 || upFrames.isEmpty()) log("table at $top: the caret did not move ($parked) or no frame with the keyboard-up layout after it")
        if (whileUp.isNotEmpty()) bad += "table at $top: with the keyboard still up (height ${before.height}) scrollY ${before.scrollY} -> ${whileUp.first().scrollY}, table ${before.tableTop} -> ${whileUp.first().tableTop}"
        held.let { h -> if (h == null || h.scrollY != before.scrollY || h.tableTop != before.tableTop) bad += "table at $top: the keyboard gone, scrollY ${before.scrollY} -> ${h?.scrollY}, table ${before.tableTop} -> ${h?.tableTop}" }
        if (after.scrollY != before.scrollY || after.tableTop != before.tableTop) bad += "table at $top: after the drag scrollY ${before.scrollY} -> ${after.scrollY}, table ${before.tableTop} -> ${after.tableTop}"
        if (sel != listOf("3", "", "1", "green")) bad += "table at $top: the drag from 3 to green selected $sel"
        phase = "leave"
        if (modeOn()) {
            app.instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            app.settle(600)
        } else bad += "table at $top: the long press did not start the mode"
        app.ui { e.setOnScrollChangeListener(null) }
        return bad
    }

    private fun fingerScroll() {
        val (w, h) = app.ui { app.activity().window.decorView.let { it.width to it.height } }
        t.shell("input swipe ${w / 2} ${h * 525 / 1000} ${w / 2} ${h * 315 / 1000} 900")
        app.settle(500)
    }

    @Test
    fun aLongPressWithTheKeyboardUpKeepsTheTableUnderTheFingerWhereverItStands() {
        val id = "qa-tcf-under-finger"
        var e = open(id, md0())
        val bad = ArrayList<String>()
        for ((k, top) in listOf(600, 1150, 1350).withIndex()) {
            if (k > 0) {
                app.back()
                e = reopen(id)
            }
            bad += underFinger(e, "$top") {
                val editorTop = app.ui { IntArray(2).also { e.getLocationOnScreen(it) }[1] }
                t.scrollTableTo(e, top - editorTop)
            }
        }
        assertEquals("the table stays under the finger and the drag selects the cells under it", emptyList<String>(), bad)
    }

    @Test
    fun aLongPressAfterAFingerScrollWithTheKeyboardUpKeepsTheTableUnderTheFinger() {
        val id = "qa-tcf-finger-scroll"
        var e = open(id, md0())
        val bad = ArrayList<String>()
        for (k in 1..5) {
            if (k > 1) {
                app.back()
                e = reopen(id)
            }
            bad += underFinger(e, "finger $k") { fingerScroll() }
        }
        assertEquals("the table stays under the finger and the drag selects the cells under it", emptyList<String>(), bad)
    }

    private companion object {
        const val TAG = "NativeTableFormat"
    }
}
