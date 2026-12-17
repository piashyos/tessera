package app.tessera.ui.journal

import app.tessera.R
import app.tessera.ui.journal.components.JournalEntryCardTags
import app.tessera.ui.classic.toDp
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class JournalEditAppTest : JournalAppHarness() {

    private fun openTodayWithKeyboard() {
        softKeyboard()
        seedMock()
        openJournal()
        openDay(today)
    }

    private fun startEdit(id: String) {
        d.tap(d.await("the card $id") { cardText(id) })
        d.await("the field of $id focused") { field()?.takeIf { it.focused } }
        d.awaitIme()
    }

    private fun freeTap() {
        val last = live().filter { it.epochDay == today.toEpochDay() }.maxBy { it.minuteOfDay }.id
        val c = card(last) ?: error("no card $last")
        val tl = timeline().bounds
        val y = (c.bounds.bottom + d.dp(40f)).coerceAtMost(tl.bottom - d.dp(120f))
        d.tap(tl.left + tl.width() * 2 / 5, y)
    }

    @Test
    fun aTapOnACardOpensTheFieldWithTheCaretAtTheEndTheKeyboardAndTheActions() {
        openTodayWithKeyboard()
        assertNotNull("the week strip before the edit", block())
        startEdit("t2")
        val f = field()!!
        assertEquals("R44: the field holds the text", "Пишу спеку журнала", f.text)
        assertEquals("R44: the caret at the end", f.text.length, f.selection.start)
        assertEquals("R44: the caret at the end", f.text.length, f.selection.end)
        assertNotNull("R44: Delete under the text", d.byTag(JournalEntryCardTags.Delete).firstOrNull())
        assertNotNull("R44: Done under the text", done())
        d.awaitTrue("R102: no strip in the edit") { block() == null }
        d.awaitTrue("R96: no + in the edit") { plus() == null }
        d.type("a")
        d.key("KEYCODE_ENTER")
        d.type("b")
        d.awaitTrue("R44: Enter makes a new line") { field()?.text == "Пишу спеку журналаa\nb" }
        d.tap(done()!!)
        d.awaitTrue("Done ends the edit") { !editing() }
        assertEquals("R45: the text saved", "Пишу спеку журналаa\nb", row("t2")!!.text)
        d.awaitTrue("R102: the strip is back after Done") { block() != null }
        d.awaitTrue("R96: + is back after Done") { plus() != null }
        d.awaitTrue("the keyboard goes with the edit") { d.imeTop() == null }
    }

    @Test
    fun aRotationKeepsTheEditTheTextAndTheCaretAndTheStripStaysHidden() {
        openTodayWithKeyboard()
        startEdit("t1")
        val f = field()!!
        d.tap(f.bounds.left + d.dp(2f), f.bounds.top + d.dp(10f))
        d.awaitTrue("the caret at the start") { (field()?.selection?.start ?: 99) <= 1 }
        d.type("Q")
        d.awaitTrue("typed") { field()?.text?.contains("Q") == true }
        val before = field()!!
        d.shell("settings put system accelerometer_rotation 0")
        onExit {
            d.shell("settings put system user_rotation 0")
            d.shell("settings put system accelerometer_rotation 1")
        }
        d.shell("settings put system user_rotation 1")
        d.awaitTrue("landscape", 8_000) { d.ui { d.ctx.resources.configuration.orientation } == android.content.res.Configuration.ORIENTATION_LANDSCAPE }
        d.settle(1_500)
        d.awaitTrue("R76: the field is focused again after the rotation", 8_000) { field()?.focused == true }
        val after = field()!!
        assertEquals("R76: the text is the same", before.text, after.text)
        assertEquals("R76: the caret is the same", before.selection, after.selection)
        d.awaitTrue("R76: the keyboard opens again", 8_000) { d.imeTop() != null }
        assertNull("R102: no strip in the landscape edit", block())
        assertTrue("R76: the rotation does not end the edit", editing() && done() != null)
        assertEquals("R45: the text typed before the rotation is saved", before.text, row("t1")!!.text)
        d.back()
        d.awaitTrue("Back with the keyboard up ends the edit in landscape") { !editing() }
        d.awaitTrue("R102: the strip is back in landscape") { block() != null }
        d.shell("settings put system user_rotation 0")
        d.awaitTrue("portrait", 8_000) { d.ui { d.ctx.resources.configuration.orientation } == android.content.res.Configuration.ORIENTATION_PORTRAIT }
        d.settle(1_000)
        assertTrue("the day stays open after turning back", container() != null && d.byTag(JournalTimelineTags.Root).isNotEmpty())
    }

    @Test
    fun aTapInsideTheFieldPutsTheCaretUnderTheFinger() {
        openTodayWithKeyboard()
        startEdit("t1")
        val f = field()!!
        val start = f.text.length
        assertEquals("R44: the caret at the end first", start, f.selection.start)
        d.tap(f.bounds.left + d.dp(2f), f.bounds.top + d.dp(10f))
        d.awaitTrue("the caret near the start of the first line, where the finger was") { (field()?.selection?.start ?: 99) <= 1 }
        assertTrue("the field stays focused", field()!!.focused)
        assertTrue("the keyboard stays", d.imeTop() != null)
        d.type("Z")
        d.awaitTrue("the letter goes where the caret is") { field()?.text?.startsWith("Z") == true || field()?.text?.getOrNull(1) == 'Z' }
    }

    @Test
    fun hidingTheKeyboardEndsTheEditAndKeepsTheText() {
        openTodayWithKeyboard()
        startEdit("t2")
        d.type("%sx")
        d.awaitTrue("typed") { field()?.text == "Пишу спеку журнала x" }
        d.back()
        d.awaitTrue("R104: the keyboard down") { d.imeTop() == null }
        d.awaitTrue("R104: hiding the keyboard ends the edit") { !editing() }
        assertTrue("R104: the day stays open", dayFull())
        assertEquals("R104: the text saved", "Пишу спеку журнала x", row("t2")!!.text)
        assertEquals("R104: no entry added", 15, live().size)
    }

    @Test
    fun theCreateButtonSitsAboveTheNavigationBarAndTheUndoSnackbarAboveTheButton() {
        openTodayWithKeyboard()
        val p = d.await("+") { plus() }
        val screen = d.screenHeight()
        val nav = navBar()
        val gap = screen - nav - p.bounds.bottom
        d.log("+ ${p.bounds}, screen $screen, nav bar $nav px (${d.toDp(nav)} dp), gap above the nav bar ${d.toDp(gap)} dp")
        shot("plus_above_nav")
        assertTrue("the + above the navigation bar, ${d.toDp(gap)} dp", gap >= d.dp(8f))
        startEdit("t3")
        d.tap(d.byTag(JournalEntryCardTags.Delete).first())
        val bar = d.await("the snackbar") { d.texts(s(R.string.journal_entry_deleted)).firstOrNull { d.onScreen(it) } }
        val plusBack = d.await("+ back after the delete") { plus() }
        val undo = d.await("Undo") { d.texts(s(R.string.action_undo)).firstOrNull { d.onScreen(it) } }
        d.log("snackbar text ${bar.bounds}, undo ${undo.bounds}, + ${plusBack.bounds}")
        shot("snackbar_above_plus")
        assertTrue("the snackbar above the + (undo ${undo.bounds}, + ${plusBack.bounds})", undo.bounds.bottom <= plusBack.bounds.top)
        assertNull("R48: the entry deleted", live().firstOrNull { it.id == "t3" })
        d.tap(undo)
        d.awaitTrue("R48: Undo brings the entry back") { live().any { it.id == "t3" && it.text == "Кофе" && it.minuteOfDay == 15 * 60 + 30 } }
    }

    @Test
    fun aFreeTapCreatesAnEntryNowWithTheKeyboardAndAFreeTapEndsIt() {
        openTodayWithKeyboard()
        val before = live().size
        val expected = nowMinute() / 5 * 5
        freeTap()
        d.await("R94: the new field focused") { field()?.takeIf { it.focused && it.text.isEmpty() } }
        d.awaitIme()
        val created = live().filter { it.id !in setOf("t1", "t2", "t3") && it.epochDay == today.toEpochDay() }
        assertEquals("R94: one new entry", 1, created.size)
        assertTrue("R95: the time is now, floored to 5 min (${created[0].minuteOfDay} vs $expected)", created[0].minuteOfDay in expected..expected + 5)
        assertTrue("R78: the new entry is new", created[0].isNew)
        assertEquals("R94: one more entry", before + 1, live().size)
        d.type("Run")
        d.awaitTrue("typed") { field()?.text == "Run" }
        Thread.sleep(600)
        freeTap()
        d.awaitTrue("R104: a free tap ends the edit") { !editing() }
        assertEquals("R104: the free tap made no entry", before + 1, live().size)
        val saved = row(created[0].id)!!
        assertEquals("Run", saved.text)
        assertFalse("R78: no longer new after the edit", saved.isNew)
    }

    @Test
    fun theTimeOfTheOwnEntryOpensTheDialogWithoutEndingTheEditAndTheDialPicksTheTime() {
        openTodayWithKeyboard()
        d.tap(d.await("+") { plus() })
        d.await("the new field") { field()?.takeIf { it.focused } }
        d.awaitIme()
        val id = live().single { it.isNew }.id
        d.tap(d.await("the time of the new entry") { timeOf(id) })
        d.awaitTrue("R56: the dialog") { dialogOpen() }
        d.awaitTrue("R104: the keyboard down under the dialog") { d.imeTop() == null }
        assertTrue("R104: the edit goes on under the dialog", editing())
        shot("time_dialog")
        d.tap(d.await("the hour 7 on the dial") { d.nodes().firstOrNull { (it.text == "7" || it.desc.startsWith("7 ")) && d.onScreen(it) } })
        d.settle(800)
        d.tap(d.await("the minute 30 on the dial") { d.nodes().firstOrNull { (it.text == "30" || it.desc.startsWith("30 ")) && d.onScreen(it) } })
        d.settle(500)
        shot("time_dialog_0730")
        d.tap(d.await("OK") { d.byTag(JournalTimeDialogTags.Confirm).firstOrNull() })
        d.awaitTrue("the dialog closed") { !dialogOpen() }
        d.awaitTrue("R104: the entry at 07:30") { row(id)?.minuteOfDay == 7 * 60 + 30 }
        d.await("R104: the field focused again") { field()?.takeIf { it.focused } }
        d.awaitIme()
        assertTrue("R78: still new", row(id)!!.isNew)
        d.tap(d.await("the time of the entry") { timeOf(id) })
        d.awaitTrue("the dialog again") { dialogOpen() }
        d.back()
        d.awaitTrue("R104: Back closes the dialog like Cancel") { !dialogOpen() }
        d.await("R104: the field focused after Back in the dialog") { field()?.takeIf { it.focused } }
        assertEquals("R104: the time unchanged", 7 * 60 + 30, row(id)!!.minuteOfDay)
        assertTrue("R104: the empty new entry is still there", live().any { it.id == id })
    }

    @Test
    fun theCaretStaysAboveTheKeyboardAfterTenNewLines() {
        openTodayWithKeyboard()
        startEdit("t3")
        repeat(10) { d.key("KEYCODE_ENTER") }
        d.type("z")
        d.settle(800)
        val ime = d.awaitIme()
        val f = field()!!
        val actions = done()!!
        d.log("R47: field ${f.bounds}, done ${actions.bounds}, ime top $ime")
        shot("ten_lines_portrait")
        assertTrue("R47: the caret line (the field's bottom) above the keyboard: ${f.bounds.bottom} vs $ime", f.bounds.bottom <= ime)
        assertTrue("R47: Delete/Done above the keyboard in portrait: ${actions.bounds.bottom} vs $ime", actions.bounds.bottom <= ime)
    }

    @Test
    fun theCaretStaysAboveTheKeyboardAfterTenNewLinesInLandscape() {
        openTodayWithKeyboard()
        d.shell("settings put system accelerometer_rotation 0")
        onExit {
            d.shell("settings put system user_rotation 0")
            d.shell("settings put system accelerometer_rotation 1")
        }
        d.shell("settings put system user_rotation 1")
        d.awaitTrue("landscape", 8_000) { d.ui { d.ctx.resources.configuration.orientation } == android.content.res.Configuration.ORIENTATION_LANDSCAPE }
        d.settle(1_500)
        startEdit("t3")
        repeat(10) { d.key("KEYCODE_ENTER") }
        d.type("z")
        d.settle(1_200)
        val ime = d.awaitIme()
        val f = field()!!
        d.log("R47 landscape: field ${f.bounds}, done ${done()?.bounds}, ime top $ime, lines ${f.text.lines().size}, selection ${f.selection}, screen ${d.screenWidth()}x${d.screenHeight()}")
        shot("ten_lines_landscape")
        assertTrue("R47: the caret line (the field's bottom) above the keyboard in landscape: ${f.bounds.bottom} vs $ime", f.bounds.bottom <= ime)
    }

    @Test
    fun theTodayButtonEndsTheEditOfAPastDay() {
        softKeyboard()
        seedMock()
        openJournal()
        openDay(today.minusDays(1))
        startEdit("y1")
        d.type("%sk")
        d.awaitTrue("typed") { field()?.text == "Зарядка и душ k" }
        d.tap(d.await("Today") { todayButton() })
        d.awaitTrue("R104: Today ends the edit") { !editing() }
        d.awaitTrue("the keyboard goes") { d.imeTop() == null }
        assertEquals("Зарядка и душ k", row("y1")!!.text)
        d.awaitTrue("today selected") { todayButton() == null }
    }

    @Test
    fun aTapOnAnotherCardMovesTheEditAndATapOnAnotherTimeOpensItsDialog() {
        openTodayWithKeyboard()
        startEdit("t2")
        d.type("%s1")
        d.tap(cardText("t3")!!)
        d.awaitTrue("R104: another card edited") { field()?.text == "Кофе" }
        assertEquals("R104: the first text saved", "Пишу спеку журнала 1", row("t2")!!.text)
        d.type("%s2")
        d.tap(timeOf("t1")!!)
        d.awaitTrue("R104: the dialog of the other entry") { dialogOpen() }
        assertFalse("R104: the edit ended", editing())
        assertEquals("Кофе 2", row("t3")!!.text)
        d.tap(d.byTag(JournalTimeDialogTags.Dismiss).first())
        d.awaitTrue("closed") { !dialogOpen() }
        assertEquals("Cancel changes nothing", 13 * 60 + 20, row("t1")!!.minuteOfDay)
    }

    @Test
    fun theArrowWithTheKeyboardUpSavesAndCloses() {
        openTodayWithKeyboard()
        startEdit("t2")
        d.type("%sa")
        d.tap(arrow())
        d.awaitTrue("R107: closed", 8_000) { dayClosed() }
        assertEquals("R107: saved", "Пишу спеку журнала a", row("t2")!!.text)
        d.awaitTrue("the keyboard down") { d.imeTop() == null }
    }

    @Test
    fun aHeaderPullWithTheKeyboardUpSavesAndCloses() {
        openTodayWithKeyboard()
        startEdit("t2")
        d.type("%sb")
        val h = header()
        val t = Touch(d)
        t.down(0, h.bounds.centerX() + d.dp(40f), headerGripY())
        t.slide(0, h.bounds.centerX() + d.dp(40f), headerGripY() + d.screenHeight() / 5, steps = 30)
        Thread.sleep(150)
        t.upAll()
        d.awaitTrue("R109: closed", 8_000) { dayClosed() }
        assertEquals("R109: saved", "Пишу спеку журнала b", row("t2")!!.text)
    }

    @Test
    fun aLongPressInTheFieldSelectsAndAnotherCardLiftsEndingTheEdit() {
        openTodayWithKeyboard()
        startEdit("t1")
        val f = field()!!
        val tt = Touch(d)
        tt.down(0, f.bounds.left + d.dp(40f), f.bounds.top + d.dp(10f))
        Thread.sleep(1_000)
        tt.upAll()
        d.settle(600)
        val sel = field()?.selection
        d.log("R103: selection after a long press in the field $sel")
        assertTrue("R103: a long press in the field selects text ($sel)", sel != null && sel.length > 0)
        assertEquals("R103: no ruler", 0, hourLabels())
        d.shell("input keyevent KEYCODE_ESCAPE")
        d.tap(f.bounds.right - d.dp(4f), f.bounds.bottom - d.dp(4f))
        d.type("%sabv")
        d.awaitTrue("typed") { field()?.text?.endsWith(" abv") == true }
        val other = cardText("t3")!!
        val top0 = card("t3")!!.bounds.top
        val t = hold(other, 900)
        try {
            awaitLifted("R103: the other card lifted")
            d.awaitTrue("R103: the keyboard goes") { d.imeTop() == null }
            assertFalse("R103: the edit ended", editing())
            val top1 = card("t3")!!.bounds.top
            d.log("R103: the lifted card top $top0 -> $top1 (scale 1.03 adds ~${d.toDp((card("t3")!!.bounds.height() * 0.015f).toInt())} dp)")
            assertTrue("R103: the lifted card stays under the finger: $top0 -> $top1", kotlin.math.abs(top1 - top0) <= d.dp(6f))
            assertNull("R102: no strip until the ruler folds", block())
        } finally {
            t.upAll()
        }
        assertTrue("R103: the first text saved", row("t1")!!.text.endsWith(" abv"))
        awaitStack()
        d.awaitTrue("R102: the strip back after the fold", 6_000) { block() != null }
    }

    @Test
    fun anEmptyNewEntryGoesWhenAnotherCardIsLifted() {
        openTodayWithKeyboard()
        d.tap(d.await("+") { plus() })
        d.await("the new field") { field()?.takeIf { it.focused } }
        d.awaitIme()
        val id = live().single { it.isNew }.id
        val t = hold(cardText("t1")!!, 900)
        try {
            awaitLifted()
            assertNull("R103: the empty new entry is gone from the ruler", card(id))
        } finally {
            t.upAll()
        }
        awaitStack()
        assertTrue("R49: the empty new entry is gone", live().none { it.id == id })
        assertEquals(15, live().size)
    }
}
