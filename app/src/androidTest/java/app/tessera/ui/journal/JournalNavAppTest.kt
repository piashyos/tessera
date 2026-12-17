package app.tessera.ui.journal

import app.tessera.R
import app.tessera.ui.journal.components.JournalEntryCardTags
import app.tessera.core.preferences.JournalViewMode
import app.tessera.ui.classic.toDp
import dagger.hilt.android.testing.HiltAndroidTest
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class JournalNavAppTest : JournalAppHarness() {

    private fun pull(from: app.tessera.ui.notes.UiNode, fraction: Float, steps: Int = 30, frameMs: Long = 16, holdMs: Long = 150): Touch {
        val t = Touch(d)
        val x0 = from.bounds.centerX() + d.dp(30f)
        val y0 = if (JournalDayTags.Header in from.tags) headerGripY() else y(from)
        t.down(0, x0, y0)
        t.slide(0, x0, y0 + (d.screenHeight() * fraction).toInt(), steps = steps, frameMs = frameMs)
        Thread.sleep(holdMs)
        return t
    }

    private fun monthLabel(ym: YearMonth): String =
        ym.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()).replaceFirstChar { it.titlecase() } + " " + ym.year

    private fun monthHeaderShown(ym: YearMonth) = d.nodes().any { it.text.equals(monthLabel(ym), ignoreCase = true) && d.onScreen(it) }

    private fun edgeBack(toFraction: Float): Touch {
        val t = Touch(d)
        val y = d.screenHeight() / 2
        t.down(0, 2, y)
        t.slide(0, (d.screenWidth() * toFraction).toInt(), y, steps = 25)
        Thread.sleep(300)
        return t
    }

    @Test
    fun backFromTheJournalReturnsToTheSameFolder() {
        folder("f-work", "Work")
        note("n-work", "Work plan", folder = "f-work")
        note("n-plain", "Plain note")
        d.launch()
        d.tap(d.await("the drawer button") { d.descs(s(R.string.folders_open_drawer)).firstOrNull { d.onScreen(it) } })
        d.awaitTrue("the drawer open") { drawerOpen() }
        d.tap(d.await("Work in the drawer") { d.texts("Work").firstOrNull { d.onScreen(it) && !it.inCard } })
        d.awaitTrue("the folder Work", 8_000) { !drawerOpen() && d.card("n-work") != null && d.card("n-plain") == null }
        d.tap(d.descs(s(R.string.folders_open_drawer)).first { d.onScreen(it) })
        d.awaitTrue("the drawer open") { drawerOpen() }
        d.settle(400)
        d.tap(d.await("Journal") { d.byTag(app.tessera.core.ui.tessera.TesseraDrawerItemTags.row(s(R.string.journal_title))).firstOrNull { d.onScreen(it) } })
        d.await("the journal") { d.byTag(JournalScreenTags.Root).firstOrNull() }
        d.settle(600)
        d.back()
        d.awaitTrue("R2: back to the folder Work", 8_000) { d.byTag(JournalScreenTags.Root).isEmpty() && d.card("n-work") != null && d.card("n-plain") == null }
        d.tap(d.descs(s(R.string.folders_open_drawer)).first { d.onScreen(it) })
        d.awaitTrue("the drawer open") { drawerOpen() }
        d.settle(400)
        d.tap(d.byTag(app.tessera.core.ui.tessera.TesseraDrawerItemTags.row(s(R.string.journal_title))).first { d.onScreen(it) })
        d.await("the journal") { d.byTag(JournalScreenTags.Root).firstOrNull() }
        d.settle(600)
        d.tap(arrow())
        d.awaitTrue("R2: the arrow back to the folder Work", 8_000) { d.byTag(JournalScreenTags.Root).isEmpty() && d.card("n-work") != null && d.card("n-plain") == null }
    }

    @Test
    fun theCalendarDoesNotSwipeIntoTheFuture() {
        seedMock()
        runBlocking { prefs.setJournalViewMode(JournalViewMode.Calendar) }
        openJournal()
        val now = YearMonth.from(today)
        d.awaitTrue("the calendar on ${monthLabel(now)}") { monthHeaderShown(now) }
        val grid = d.byTag(JournalScreenTags.Calendar).first()
        d.swipeHorizontal(grid.bounds.right - d.dp(40f), grid.bounds.left + d.dp(40f), grid.bounds.centerY())
        d.settle(800)
        assertTrue("R14: a swipe into the future does not leave the current month", monthHeaderShown(now))
        d.swipeHorizontal(grid.bounds.left + d.dp(40f), grid.bounds.right - d.dp(40f), grid.bounds.centerY())
        d.awaitTrue("R14: a swipe to the right shows the previous month") { monthHeaderShown(now.minusMonths(1)) }
    }

    @Test
    fun theHeaderPullClosesPastTheThresholdAndSpringsBackBelowIt() {
        seedMock()
        openJournal()
        openDay(today)
        val t = pull(header(), 0.10f, steps = 40, holdMs = 300)
        val mid = container()!!.bounds
        d.log("R21: pulled 10%: container $mid")
        shot("pull_10")
        assertTrue("R21: the screen follows the finger and shrinks", mid.top > d.dp(20f) && mid.width() < d.screenWidth())
        t.upAll()
        d.awaitTrue("R21: 10% slowly springs back", 6_000) { dayFull() }
        val t2 = pull(header(), 0.20f, steps = 40, holdMs = 300)
        t2.upAll()
        d.awaitTrue("R21: 20% closes", 8_000) { dayClosed() }
        openDay(today)
        val f = Touch(d)
        val h = header()
        val gy = headerGripY()
        f.down(0, h.bounds.centerX() + d.dp(30f), gy)
        f.fling(0, h.bounds.centerX() + d.dp(30f), gy + (d.screenHeight() * 0.08f).toInt(), steps = 6, frameMs = 8)
        d.log("R21: 8% fling events ${f.sent.joinToString(" | ")}")
        d.awaitTrue("R21: a fling of 8% closes", 8_000) { dayClosed() }
        openDay(today)
        d.tap(handle())
        d.awaitTrue("the month open") { monthOpen() }
        val t3 = pull(header(), 0.20f, steps = 40, holdMs = 300)
        t3.upAll()
        d.awaitTrue("R21: 20% closes with the month open", 8_000) { dayClosed() }
        openDay(today)
        d.tap(handle())
        d.awaitTrue("the month open") { monthOpen() }
        val t4 = pull(header(), 0.08f, steps = 40, holdMs = 300)
        t4.upAll()
        d.awaitTrue("back", 6_000) { dayFull() }
        assertTrue("R21: the month stays open when the screen springs back", monthOpen())
    }

    @Test
    fun aPredictiveBackShrinksTheDayAndACancelRestoresIt() {
        seedMock()
        openJournal()
        openDay(today)
        val t = edgeBack(0.4f)
        val mid = container()!!.bounds
        d.log("R22: predictive back at 40% of the width: container $mid")
        shot("predictive_back_mid")
        assertTrue("R22: the container smaller than the screen during the gesture ($mid)", mid.width() < d.screenWidth() - d.dp(8f))
        val (x, y) = t.position(0)
        t.slide(0, 2, y, steps = 20)
        Thread.sleep(200)
        t.upAll()
        d.awaitTrue("R22: a cancelled gesture brings the full size back", 6_000) { dayFull() }
        val t2 = edgeBack(0.6f)
        t2.upAll()
        d.awaitTrue("R22: a finished gesture closes", 8_000) { dayClosed() }
        assertNotNull("still in the journal", d.byTag(JournalScreenTags.Root).firstOrNull())
    }

    @Test
    fun theStripSwipesByWeeksOnlyIntoThePast() {
        seedMock()
        openJournal()
        openDay(today)
        val s = strip()!!
        fun swipeRight() = d.swipeHorizontal(s.bounds.left + d.dp(40f), s.bounds.right - d.dp(40f), y(s))
        fun swipeLeft() = d.swipeHorizontal(s.bounds.right - d.dp(40f), s.bounds.left + d.dp(40f), y(s))
        val sel0 = selectedStripDay()!!.desc
        swipeLeft()
        d.settle(800)
        assertEquals("R25: no swipe into the future from the current week", sel0, selectedStripDay()!!.desc)
        swipeRight()
        val weekAgo = today.minusDays(7)
        d.awaitTrue("R25: a swipe right selects the same weekday a week earlier") { selectedStripDay()?.desc?.startsWith(formatJournalDate(weekAgo, today, Locale.getDefault())) == true }
        val wed = weekAgo.with(java.time.DayOfWeek.WEDNESDAY)
        d.tap(stripDay(wed)!!)
        d.awaitTrue("Wednesday selected") { selectedStripDay()?.desc?.startsWith(formatJournalDate(wed, today, Locale.getDefault())) == true }
        swipeRight()
        val wed2 = wed.minusDays(7)
        d.awaitTrue("R25: Wednesday a week earlier") { selectedStripDay()?.desc?.startsWith(formatJournalDate(wed2, today, Locale.getDefault())) == true }
        swipeLeft()
        d.awaitTrue("R25: a swipe left goes a week later") { selectedStripDay()?.desc?.startsWith(formatJournalDate(wed, today, Locale.getDefault())) == true }
        swipeLeft()
        val expected = if (wed.plusDays(7) > today) today else wed.plusDays(7)
        d.awaitTrue("R25: a future weekday selects today ($expected)") { selectedStripDay()?.desc?.startsWith(formatJournalDate(expected, today, Locale.getDefault())) == true }
    }

    @Test
    fun theStripGrowsIntoTheMonthUnderTheFingerAndSettlesByHalfway() {
        seedMock()
        openJournal()
        openDay(today)
        val b0 = block()!!.bounds.height()
        val s = strip()!!
        val t = Touch(d)
        t.down(0, x(s), y(s))
        t.slide(0, x(s), y(s) + d.dp(60f), steps = 20, frameMs = 24)
        Thread.sleep(300)
        val mid = block()!!.bounds.height()
        d.log("R29: block $b0 -> $mid under the finger")
        shot("strip_pull_mid")
        t.upAll()
        d.awaitTrue("R29: a short pull settles back to the week", 6_000) { !monthOpen() }
        assertTrue("R29: the block grew under the finger ($b0 -> $mid)", mid > b0 + d.dp(20f))
        val t2 = Touch(d)
        t2.down(0, x(s), y(s))
        t2.slide(0, x(s), y(s) + d.dp(260f), steps = 30, frameMs = 24)
        Thread.sleep(300)
        t2.upAll()
        d.awaitTrue("R29: a long pull opens the month", 6_000) { monthOpen() }
        val full = block()!!.bounds.height()
        assertTrue("R29: the intermediate height lies between the strip and the month ($b0 < $mid < $full)", mid in (b0 + 1) until full)
    }

    @Test
    fun aQuarterThrowOfTheStripOpensTheMonthAndAPausedOneFoldsBack() {
        seedMock()
        openJournal()
        openDay(today)
        val folded = y(handle())
        d.tap(handle())
        d.awaitTrue("the month open") { monthOpen() }
        d.settle(800)
        val opened = y(handle())
        d.tap(handle())
        d.awaitTrue("the month folded", 6_000) { !monthOpen() }
        d.settle(800)
        val quarter = (opened - folded) / 4
        val wrong = mutableListOf<String>()
        listOf(0L, 0L, 0L, 100L, 100L, 100L).forEachIndexed { i, hold ->
            val s = strip()!!
            val t = Touch(d)
            t.down(0, x(s), y(s), sync = false)
            t.fling(0, x(s), y(s) + quarter, steps = 4, frameMs = 10, holdMs = hold)
            d.settle(2_000)
            val open = monthOpen()
            val line = "throw $i by $quarter px of ${opened - folded} px in 40 ms, hold $hold ms: month open $open, block ${block()?.bounds}; ${t.sent.joinToString(" | ")}"
            d.log("R29: $line")
            if (open != (hold == 0L)) wrong += line
            if (open) {
                d.tap(handle())
                d.awaitTrue("the month folded", 6_000) { !monthOpen() }
                d.settle(800)
            }
        }
        assertTrue("R29: a quarter throw opens the month, a paused one folds back: ${wrong.joinToString("; ")}", wrong.isEmpty())
    }

    @Test
    fun theMonthPicksADayOfThePreviousMonthAndCollapsesInEveryWay() {
        seedMock()
        openJournal()
        openDay(today)
        d.tap(handle())
        d.awaitTrue("the month open") { monthOpen() }
        val prev = d.nodes().first { JournalDayTags.Month in it.tags && it.desc == s(R.string.journal_month_previous) && d.onScreen(it) }
        d.tap(prev)
        val lastMonth = YearMonth.from(today).minusMonths(1)
        d.awaitTrue("R30: the previous month") { monthHeaderShown(lastMonth) }
        val third = lastMonth.atDay(3)
        val cell = d.await("the 3rd") {
            d.nodes().firstOrNull { JournalDayTags.Month in it.tags && it.desc.startsWith(formatJournalDate(third, today, Locale.getDefault())) && d.onScreen(it) }
        }
        d.tap(cell)
        d.awaitTrue("R30: the month folds into the week of the 3rd") { !monthOpen() }
        d.awaitTrue("R30: the 3rd selected") { selectedStripDay()?.desc?.startsWith(formatJournalDate(third, today, Locale.getDefault())) == true }
        assertTrue("R30: the title is the 3rd (${title()})", title().contains(formatJournalDate(third, today, Locale.getDefault())))
        val count = live().size
        d.tap(handle())
        d.awaitTrue("open") { monthOpen() }
        val tl = timeline().bounds
        val visibleBottom = minOf(tl.bottom, d.screenHeight() - navBar())
        d.tap(tl.centerX(), visibleBottom - d.dp(100f))
        d.awaitTrue("R31: a touch on the timeline folds the month") { !monthOpen() }
        assertEquals("R31: and makes no entry", count, live().size)
        assertFalse("R31: and opens no edit", editing())
        d.tap(handle())
        d.awaitTrue("open") { monthOpen() }
        d.tap(handle())
        d.awaitTrue("R31: the handle folds it") { !monthOpen() }
        d.tap(handle())
        d.awaitTrue("open") { monthOpen() }
        d.back()
        d.awaitTrue("R31/R108: Back folds the month") { !monthOpen() }
        assertTrue("R108: the day stays open", dayFull())
        d.tap(handle())
        d.awaitTrue("open") { monthOpen() }
        val m = month()!!
        val t = Touch(d)
        t.down(0, x(m), m.bounds.bottom - d.dp(30f))
        t.slide(0, x(m), m.bounds.top, steps = 20)
        t.upAll()
        d.awaitTrue("R31: a swipe up folds it", 6_000) { !monthOpen() }
    }

    @Test
    fun verticalGesturesOnTheStripAndTheHeaderKeepToTheirZones() {
        seedMock()
        openJournal()
        openDay(today)
        val t = pull(strip()!!, 0.30f)
        t.upAll()
        d.awaitTrue("R57: a pull down the strip opens the month", 6_000) { monthOpen() }
        assertTrue("R57: and never closes the day", dayFull())
        d.tap(handle())
        d.awaitTrue("folded") { !monthOpen() }
        val b0 = block()!!.bounds.height()
        val t2 = pull(header(), 0.30f, holdMs = 300)
        val during = block()?.bounds?.height()
        t2.upAll()
        d.awaitTrue("R57: a pull down the header closes the day", 8_000) { dayClosed() }
        d.log("R57: block during the header pull $during (scaled with the screen), before $b0")
        assertTrue("R57: the header pull did not open the month", during == null || during <= b0)
    }

    @Test
    fun aHorizontalSwipeOnTheStripDoesNotScrollTheTimelineAndADiagonalPicksOneAxis() {
        val day = today.minusDays(1)
        longDay(day)
        openJournal()
        openDay(day)
        val tl = timeline().bounds
        d.drag(tl.centerX(), tl.bottom - d.dp(100f), tl.top + d.dp(200f))
        d.settle(800)
        val top0 = card("L10")?.bounds?.top
        val s = strip()!!
        val h = Touch(d)
        h.down(0, s.bounds.left + d.dp(40f), y(s))
        h.slide(0, s.bounds.left + d.dp(40f) + d.dp(90f), y(s) + d.dp(6f), steps = 15)
        Thread.sleep(150)
        val top1 = card("L10")?.bounds?.top
        h.upAll()
        d.settle(1_000)
        d.log("R58: L10 top $top0 -> $top1 with the finger on the strip, selected ${selectedStripDay()?.desc}")
        assertEquals("R58: a horizontal swipe on the strip does not scroll the timeline", top0, top1)
        val week0 = selectedStripDay()!!.desc
        val t = Touch(d)
        t.down(0, x(s), y(s))
        t.slide(0, x(s) + d.dp(60f), y(s) + d.dp(104f), steps = 20, frameMs = 24)
        t.slide(0, x(s) + d.dp(120f), y(s) + d.dp(210f), steps = 20, frameMs = 24)
        Thread.sleep(200)
        t.upAll()
        d.awaitTrue("R58: 60° down opens the month", 6_000) { monthOpen() }
        assertEquals("R58: the week unchanged", week0, selectedStripDay()?.desc ?: week0)
        d.tap(handle())
        d.awaitTrue("folded") { !monthOpen() }
        val s2 = strip()!!
        val t2 = Touch(d)
        t2.down(0, s2.bounds.left + d.dp(40f), y(s2))
        t2.fling(0, s2.bounds.left + d.dp(240f), y(s2) + d.dp(115f), steps = 15, frameMs = 16)
        d.log("R58: 30° events ${t2.sent.joinToString(" | ")}")
        d.awaitTrue("R58: the strip settled after 30°", 8_000) {
            val before = selectedStripDay()?.bounds
            Thread.sleep(400)
            before != null && before == selectedStripDay()?.bounds
        }
        d.settle(600)
        d.log("R58: after 30° and the strip settled: selected ${selectedStripDay()?.desc}, month ${monthOpen()}, title ${title()}")
        assertFalse("R58: 30° does not open the month", monthOpen())
        assertTrue("R58: 30° changes the week (${selectedStripDay()?.desc} vs $week0)", selectedStripDay()?.desc != week0)
    }

    @Test
    fun systemBackTakesTheLayersOffOneByOneWithAHardwareKeyboard() {
        seedMock()
        openJournal()
        openDay(today)
        d.tap(handle())
        d.awaitTrue("open") { monthOpen() }
        val t = edgeBack(0.4f)
        val mid = container()!!.bounds
        d.log("R108: predictive back with the month open: $mid")
        assertTrue("R108: a predictive back does not shrink the day with the month open ($mid)", dayFull())
        t.upAll()
        d.awaitTrue("R108: the gesture folds the month", 6_000) { !monthOpen() }
        assertTrue(dayFull())
        d.tap(cardText("t2")!!)
        d.awaitTrue("editing") { editing() }
        d.type("%sh")
        d.back()
        d.awaitTrue("R108: Back ends the edit") { !editing() }
        assertTrue("R108: the day open", dayFull())
        assertEquals("Пишу спеку журнала h", row("t2")!!.text)
        d.back()
        d.awaitTrue("R108: the next Back closes the day", 8_000) { dayClosed() }
        openDay(today)
        d.tap(handle())
        d.awaitTrue("open") { monthOpen() }
        d.tap(arrow())
        d.awaitTrue("R107: the arrow closes the day with the month open", 8_000) { dayClosed() }
    }

    @Test
    fun closingGoesIntoTheCardOfTheDayOpenNowWhichTheFeedBringsIntoView() {
        repeat(20) { i -> entry("d$i", today.minusDays(i.toLong()), 9 * 60 + i, "День $i") }
        openJournal()
        openDay(today)
        val s = strip()!!
        repeat(2) {
            d.swipeHorizontal(s.bounds.left + d.dp(40f), s.bounds.right - d.dp(40f), y(s))
            d.settle(700)
        }
        val monday = today.minusDays(14)
        d.awaitTrue("the strip settled on the week of $monday") {
            val before = stripDay(monday)?.bounds
            Thread.sleep(300)
            before != null && before == stripDay(monday)?.bounds
        }
        val picked = today.minusDays(13)
        d.tap(stripDay(picked)!!)
        d.awaitTrue("picked") { selectedStripDay()?.desc?.startsWith(formatJournalDate(picked, today, Locale.getDefault())) == true }
        d.settle(1_000)
        val behind = d.byTag(JournalScreenTags.card(picked)).firstOrNull()
        d.log("R20b: the card of $picked behind the day: ${behind?.bounds}")
        assertTrue("R20b: the feed brought the card of the picked day into view", behind != null && behind.bounds.top >= 0 && behind.bounds.bottom <= d.screenHeight())
        val t = pull(header(), 0.20f, holdMs = 200)
        t.upAll()
        d.awaitTrue("closed", 8_000) { dayClosed() }
        d.awaitTrue("R20b: its card visible after the close") { feedCard(picked) != null }
    }

    @Test
    fun anEmptyDayClosesByTheUsualTransition() {
        seedMock()
        openJournal()
        openDay(today.minusDays(1))
        val empty = today.minusDays(2)
        d.tap(stripDay(empty)!!)
        d.awaitTrue("the empty day") { selectedStripDay()?.desc?.startsWith(formatJournalDate(empty, today, Locale.getDefault())) == true }
        d.awaitTrue("R93: the hint of an empty day") { d.byTag(JournalTimelineTags.Hint).isNotEmpty() }
        d.tap(arrow())
        d.awaitTrue("R20c: closed", 8_000) { dayClosed() }
        assertTrue("R20c: no card for the empty day", d.byTag(JournalScreenTags.card(empty)).isEmpty())
        assertNotNull("R20c: the card of today is there", feedCard(today))
    }

    @Test
    fun aDayOfAnotherMonthClosesIntoItsCellAndTheCalendarFollows() {
        seedMock()
        runBlocking { prefs.setJournalViewMode(JournalViewMode.Calendar) }
        openJournal()
        openCell(today)
        d.tap(handle())
        d.awaitTrue("open") { monthOpen() }
        d.tap(d.nodes().first { JournalDayTags.Month in it.tags && it.desc == s(R.string.journal_month_previous) && d.onScreen(it) })
        val last = YearMonth.from(today).minusMonths(1)
        d.awaitTrue("previous month") { monthHeaderShown(last) }
        val day = last.atDay(10)
        d.tap(d.await("the 10th") { d.nodes().firstOrNull { JournalDayTags.Month in it.tags && it.desc.startsWith(formatJournalDate(day, today, Locale.getDefault())) && d.onScreen(it) } })
        d.awaitTrue("folded") { !monthOpen() }
        d.tap(arrow())
        d.awaitTrue("R20d: closed", 8_000) { dayClosed() }
        assertTrue("R20d: the calendar shows the month of the day (${monthLabel(last)})", monthHeaderShown(last))
        assertNotNull("R20d: the cell of the day is there", calendarCell(day))
    }

    @Test
    fun theWholeScenarioWorksInAirplaneMode() {
        d.shell("cmd connectivity airplane-mode enable")
        onExit { d.shell("cmd connectivity airplane-mode disable") }
        openJournal()
        openDay(today)
        d.tap(d.await("+") { plus() })
        d.awaitTrue("R62: a new entry offline") { editing() }
        d.awaitTrue("the new entry's field focused") { field()?.focused == true }
        d.type("Offline")
        d.tap(done()!!)
        d.awaitTrue("done") { !editing() }
        val id = live().single().id
        assertEquals("Offline", row(id)!!.text)
        d.tap(timeOf(id)!!)
        d.awaitTrue("dialog") { dialogOpen() }
        d.tap(d.byTag(JournalTimeDialogTags.Confirm).first())
        d.awaitTrue("closed") { !dialogOpen() }
        val t = hold(cardText(id)!!, 700)
        try {
            awaitLifted()
            Thread.sleep(500)
            val (x, y) = t.position(0)
            t.slide(0, x, y + d.dp(60f), steps = 15)
            Thread.sleep(300)
        } finally {
            t.upAll()
        }
        awaitStack()
        d.tap(cardText(id)!!)
        d.awaitTrue("editing") { editing() }
        d.tap(d.byTag(JournalEntryCardTags.Delete).first())
        d.awaitTrue("R62: deleted offline") { live().isEmpty() }
        val undo = d.await("Undo") { d.texts(s(R.string.action_undo)).firstOrNull { d.onScreen(it) } }
        d.tap(undo)
        d.awaitTrue("R62: undo offline") { live().size == 1 }
    }

    @Test
    fun theJournalArrowsTickLikeTheEditorArrow() {
        note("n-plain", "Plain note")
        d.launch()
        d.tap(d.await("the note") { d.card("n-plain") })
        val back = d.await("the editor's back arrow", 15_000) { d.descs(s(R.string.editor_back)).firstOrNull { d.onScreen(it) } }
        d.settle(800)
        val t0 = deviceNow()
        d.tap(back)
        d.settle(800)
        val editor = haptics(t0)
        d.log("R112: the editor's arrow: $editor")
        assertTrue("R112 control: the editor's arrow ticks: $editor", editor.any { it.constant == 3 })
        val editorEffect = editor.last { it.constant == 3 }.played
        for (classic in listOf(false, true)) {
            runBlocking { prefs.setClassicMaterial(classic) }
            d.settle(800)
            d.tap(d.await("the drawer button") { d.descs(s(R.string.folders_open_drawer)).firstOrNull { d.onScreen(it) } })
            d.awaitTrue("the drawer open") { drawerOpen() }
            d.settle(400)
            d.tap(d.byTag(app.tessera.core.ui.tessera.TesseraDrawerItemTags.row(s(R.string.journal_title))).first { d.onScreen(it) })
            d.await("the journal") { d.byTag(JournalScreenTags.Root).firstOrNull() }
            d.settle(800)
            openDay(today)
            val t1 = deviceNow()
            d.tap(arrow())
            d.awaitTrue("closed", 8_000) { dayClosed() }
            val day = haptics(t1)
            val t2 = deviceNow()
            d.tap(arrow())
            d.awaitTrue("the notes list") { d.byTag(JournalScreenTags.Root).isEmpty() }
            val list = haptics(t2)
            d.log("R112 classic=$classic: day arrow $day, journal arrow $list")
            assertEquals("R112 classic=$classic: one tick from the day's arrow: $day", 1, day.count { it.constant == 3 })
            assertEquals("R112 classic=$classic: one tick from the journal's arrow: $list", 1, list.count { it.constant == 3 })
            assertEquals("R112 classic=$classic: the same effect as the editor", editorEffect, day.last { it.constant == 3 }.played)
            assertEquals("R112 classic=$classic: the same effect as the editor", editorEffect, list.last { it.constant == 3 }.played)
        }
    }
}

internal fun app.tessera.ui.notes.AppearanceDevice.swipeHorizontal(x0: Int, x1: Int, y: Int, steps: Int = 12) {
    val t = Touch(this)
    t.down(0, x0, y)
    t.slide(0, x1, y, steps = steps)
    t.upAll()
    settle(600)
}
