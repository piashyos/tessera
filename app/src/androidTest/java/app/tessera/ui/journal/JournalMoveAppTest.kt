package app.tessera.ui.journal

import android.graphics.Rect
import app.tessera.core.ui.theme.TesseraBrandLight
import app.tessera.ui.classic.toDp
import app.tessera.ui.notes.hex
import app.tessera.ui.notes.mode
import app.tessera.ui.notes.near
import dagger.hilt.android.testing.HiltAndroidTest
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class JournalMoveAppTest : JournalAppHarness() {

    private fun minuteOf(plate: String?): Int {
        val (h, m) = (plate ?: error("no plate")).split(":").map { it.toInt() }
        return h * 60 + m
    }

    private fun openToday() {
        seedMock()
        openJournal()
        openDay(today)
    }

    private fun stepDown(t: Touch, id: Int, changes: Int): Int {
        var seen = 0
        var last = plate()
        var (x, y) = t.position(id)
        var guard = 0
        while (seen < changes && guard++ < 250) {
            y += d.dp(2f)
            t.move(id, x, y)
            Thread.sleep(40)
            val now = plate()
            if (now != null && now != last) {
                seen++
                last = now
                Thread.sleep(200)
            }
        }
        return seen
    }

    @Test
    fun aLongPressLiftsWithAHapticTheCardFollowsTheFingerAndEachStepTicks() {
        openToday()
        val since = deviceNow()
        val c0 = card("t1")!!.bounds
        val t = hold(cardText("t1")!!, 700)
        try {
            awaitLifted()
            Thread.sleep(500)
            assertEquals("R97: the plate shows the old time while the ruler opens", "13:20", plate())
            val c1 = card("t1")!!.bounds
            d.log("R97: card t1 $c0 -> lifted $c1")
            assertTrue("R97: the lifted card stays under the finger ($c0 -> $c1)", abs(c1.centerY() - c0.centerY()) <= d.dp(3f))
            val lifted = haptics(since)
            d.log("haptics on the lift: $lifted")
            assertTrue("R51: a LongPress haptic on the lift: $lifted", lifted.any { it.constant == 0 })
            assertTrue("R97: no step ticks while the ruler opens: $lifted", lifted.none { it.constant == 9 })
            val beforeSteps = deviceNow()
            val changes = stepDown(t, 0, 3)
            Thread.sleep(300)
            val stepped = minuteOf(plate())
            val ticks = haptics(beforeSteps).filter { it.constant == 9 }
            d.log("R52: plate after $changes step changes ${plate()}, ticks $ticks")
            assertEquals("R52: the finger changed the step three times", 3, changes)
            assertTrue("R52: the target moved down ($stepped)", stepped > 13 * 60 + 20)
            assertEquals("R52: one tick per step change", changes, ticks.size)
            val (fx, fy) = t.position(0)
            val top0 = card("t1")!!.bounds.top
            t.slide(0, fx, fy + d.dp(100f), steps = 25)
            Thread.sleep(400)
            val top1 = card("t1")!!.bounds.top
            d.log("R79: finger +100dp: card top $top0 -> $top1 (${d.toDp(top1 - top0)} dp), plate ${plate()}")
            assertTrue("R79: the card follows the finger by 100dp (${d.toDp(top1 - top0)})", abs((top1 - top0) - d.dp(100f)) <= d.dp(3f))
            val arrowBefore = deviceNow()
            val a = arrow()
            t.down(1, x(a), y(a))
            Thread.sleep(80)
            t.up(1)
            d.settle(400)
            assertTrue("R107/R111: the arrow does nothing in the move", dayFull())
            assertTrue("R112: no tick from the arrow in the move", haptics(arrowBefore).none { it.constant == 3 })
            assertNotNull("the move goes on", plate())
        } finally {
            t.upAll()
        }
        val target = run { Thread.sleep(50); live().first { it.id == "t1" }.minuteOfDay }
        awaitStack()
        d.log("R100: written ${formatJournalTime(target)}")
        assertTrue("R100: a new time written", target > 13 * 60 + 20)
        assertFalse("R60: no edit after the release", editing())
        shot("move_after_release")
    }

    @Test
    fun aStillReleaseWritesNothingAndOpensNoEdit() {
        openToday()
        val before = row("t2")!!
        val t = hold(cardText("t2")!!, 700)
        try {
            awaitLifted()
            Thread.sleep(600)
        } finally {
            t.upAll()
        }
        awaitStack()
        d.settle(600)
        assertFalse("R60: no edit", editing())
        assertEquals("R60: the version unchanged", before.updatedAt, row("t2")!!.updatedAt)
        assertEquals(before.minuteOfDay, row("t2")!!.minuteOfDay)
    }

    @Test
    fun aQuickSwipeFromACardScrollsAndNeitherEditsNorLifts() {
        val day = today.minusDays(2)
        longDay(day)
        openJournal()
        openDay(day)
        val c = card("L4")!!
        val top0 = c.bounds.top
        val t = Touch(d)
        t.down(0, x(c), y(c))
        t.slide(0, x(c), y(c) - d.dp(300f), steps = 8, frameMs = 12)
        t.upAll()
        d.settle(1_200)
        val top1 = card("L4")?.bounds?.top
        d.log("R59: L4 top $top0 -> $top1")
        assertTrue("R59: the timeline scrolled", top1 == null || top1 < top0 - d.dp(100f))
        assertFalse("R59: no edit", editing())
        assertEquals("R59: no ruler", 0, hourLabels())
    }

    @Test
    fun holdingAtTheEdgesScrollsTheRulerAndStopsAtTheEndsOfTheDay() {
        val day = today.minusDays(2)
        longDay(day)
        openJournal()
        openDay(day)
        val c = cardText("L3")!!
        val origin = row("L3")!!.minuteOfDay
        val tl = timeline().bounds
        val t = hold(c, 700)
        try {
            awaitLifted()
            Thread.sleep(700)
            t.slide(0, x(c), tl.bottom - d.dp(16f), steps = 25)
            Thread.sleep(2_000)
            val after2s = minuteOf(plate())
            d.log("R53: 2 s at the bottom edge: ${formatJournalTime(origin)} -> ${formatJournalTime(after2s)}")
            assertTrue("R53: more than an hour in 2 s (${after2s - origin} min)", after2s - origin > 60)
            d.await("R53: stops at 23:55", 25_000) { plate()?.takeIf { it == "23:55" } }
            Thread.sleep(1_500)
            assertEquals("R53: stays at 23:55", "23:55", plate())
            shot("autoscroll_2355")
            t.slide(0, x(c), tl.top + d.dp(16f), steps = 30)
            d.await("R53: up to 00:00 at the top edge", 40_000) { plate()?.takeIf { it == "00:00" } }
            Thread.sleep(1_500)
            assertEquals("R53: stays at 00:00", "00:00", plate())
            shot("autoscroll_0000")
        } finally {
            t.upAll()
        }
        awaitStack(10_000)
        assertEquals("R100/R52: released at 00:00", 0, row("L3")!!.minuteOfDay)
    }

    @Test
    fun systemBackDuringTheMoveCancelsOnlyTheMove() {
        openToday()
        val c0 = card("t2")!!.bounds
        val t = hold(cardText("t2")!!, 700)
        try {
            awaitLifted()
            Thread.sleep(500)
            stepDown(t, 0, 3)
            d.key("KEYCODE_BACK")
            awaitStack()
            assertTrue("R101: the day stays open", dayFull())
            assertEquals("R101: the time unchanged", 14 * 60 + 5, row("t2")!!.minuteOfDay)
            Thread.sleep(400)
            val (x, y) = t.position(0)
            t.slide(0, x, y + d.dp(60f), steps = 10)
            Thread.sleep(300)
            assertEquals("R111: the finger from the window is dead after the cancel", 0, hourLabels())
        } finally {
            t.upAll()
        }
        d.settle(800)
        assertEquals("R101: still unchanged", 14 * 60 + 5, row("t2")!!.minuteOfDay)
        assertFalse("no edit", editing())
        val c1 = card("t2")!!.bounds
        assertTrue("R101: the stack back where it was ($c0 -> $c1)", abs(c1.top - c0.top) <= d.dp(1f) + 1)
    }

    @Test
    fun theNotificationShadeCancelsTheMove() {
        openToday()
        val t = hold(cardText("t2")!!, 700)
        try {
            awaitLifted()
            Thread.sleep(500)
            stepDown(t, 0, 3)
            d.shell("cmd statusbar expand-notifications")
            Thread.sleep(1_500)
            d.shell("cmd statusbar collapse")
            d.settle(1_000)
        } finally {
            t.upAll()
        }
        awaitStack()
        assertEquals("R101: the shade writes nothing", 14 * 60 + 5, row("t2")!!.minuteOfDay)
        assertTrue(dayFull())
    }

    @Test
    fun switchingAppsCancelsTheMove() {
        openToday()
        val t = hold(cardText("t2")!!, 700)
        try {
            awaitLifted()
            Thread.sleep(500)
            stepDown(t, 0, 3)
            d.shell("input keyevent KEYCODE_APP_SWITCH")
            Thread.sleep(1_500)
        } finally {
            runCatching { t.upAll() }
        }
        d.shell("am start -n app.tessera/.MainActivity")
        d.settle(1_500)
        d.await("back in the app") { d.byTag(JournalTimelineTags.Root).firstOrNull() }
        assertEquals("R101: switching apps writes nothing", 14 * 60 + 5, row("t2")!!.minuteOfDay)
        assertEquals("R101: the stack after the return", 0, hourLabels())
    }

    @Test
    fun aRotationDuringTheMoveCancelsIt() {
        openToday()
        d.shell("settings put system accelerometer_rotation 0")
        onExit {
            d.shell("settings put system user_rotation 0")
            d.shell("settings put system accelerometer_rotation 1")
        }
        val t = hold(cardText("t2")!!, 700)
        try {
            awaitLifted()
            Thread.sleep(500)
            stepDown(t, 0, 3)
            d.shell("settings put system user_rotation 1")
            Thread.sleep(2_500)
        } finally {
            runCatching { t.upAll() }
        }
        d.settle(1_500)
        d.await("the timeline after the rotation") { d.byTag(JournalTimelineTags.Root).firstOrNull() }
        assertEquals("R101: the rotation writes nothing", 14 * 60 + 5, row("t2")!!.minuteOfDay)
        assertEquals("R101: the stack after the rotation", 0, hourLabels())
        assertTrue("the day open after the rotation", container() != null)
        shot("rotation_after_move_land")
        d.shell("settings put system user_rotation 0")
        d.settle(1_500)
    }

    @Test
    fun theRippleIsGoneFromTheLiftedCard() {
        theme(app.tessera.core.preferences.ThemeMode.LIGHT)
        openToday()
        val t = hold(cardText("t3")!!, 700)
        try {
            awaitLifted()
            Thread.sleep(1_200)
            val b = card("t3")!!.bounds
            val r = Rect(b.right - d.dp(40f), b.top + d.dp(4f), b.right - d.dp(8f), b.bottom - d.dp(4f))
            val px = d.screenshot().mode(r)
            shot("lifted_still")
            d.log("lifted fill ${hex(px)}, expected surfaceContainerHigh ${hex(TesseraBrandLight.surfaceContainerHigh)}")
            assertTrue(
                "the still lifted card is surfaceContainerHigh, no pressed ripple: ${hex(px)}",
                near(px, TesseraBrandLight.surfaceContainerHigh, 4),
            )
        } finally {
            t.upAll()
        }
        awaitStack()
    }

    @Test
    fun aSecondFingerOnTheHeaderDoesNotMoveTheScreenAndTheMoveGoesOn() {
        openToday()
        val events = java.util.Collections.synchronizedList(mutableListOf<Pair<Long, String>>())
        val start = android.os.SystemClock.uptimeMillis()
        val lifecycle = androidx.test.runner.lifecycle.ActivityLifecycleCallback { _, stage ->
            events += (android.os.SystemClock.uptimeMillis() - start) to "$stage"
        }
        val focus = android.view.ViewTreeObserver.OnWindowFocusChangeListener { has ->
            events += (android.os.SystemClock.uptimeMillis() - start) to "window focus $has"
        }
        val decor = d.activity()!!.window.decorView
        androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(lifecycle)
        d.ui { decor.viewTreeObserver.addOnWindowFocusChangeListener(focus) }
        onExit {
            d.ui { decor.viewTreeObserver.removeOnWindowFocusChangeListener(focus) }
            androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(lifecycle)
        }
        var lastPlate: String? = null
        var upAt = 0L
        val t = hold(cardText("t1")!!, 700)
        try {
            awaitLifted()
            Thread.sleep(500)
            val h = header()
            t.down(1, h.bounds.centerX() + d.dp(30f), headerGripY())
            Thread.sleep(150)
            val afterDown = plate()
            var worst = 0
            repeat(30) { i ->
                val (x, y) = t.position(1)
                t.move(1, x, y + d.screenHeight() / 150)
                if (i % 3 == 0) container()?.let { worst = maxOf(worst, abs(it.bounds.top), abs(it.bounds.height() - d.screenHeight())) }
                Thread.sleep(16)
            }
            val afterPull = plate()
            t.up(1)
            Thread.sleep(150)
            val afterUp = plate()
            d.settle(400)
            d.log("R111 probe: plate after the second finger down $afterDown, after its pull $afterPull, after its up $afterUp, then ${plate()}, hour labels ${hourLabels()}, t1 ${row("t1")!!.minuteOfDay}")
            d.log("R111: the container drifted at most $worst px under the second finger")
            assertTrue("R111: the screen did not follow the second finger ($worst px)", worst <= 2)
            assertTrue("R111: the day open", dayFull())
            assertNotNull("R111: the move goes on", plate())
            val stepped = stepDown(t, 0, 2)
            Thread.sleep(300)
            lastPlate = plate()
            d.log("R111: the first finger after the second one changed the plate $stepped times, plate $lastPlate, finger 0 at ${t.position(0)}")
        } finally {
            upAt = android.os.SystemClock.uptimeMillis() - start
            t.upAll()
        }
        awaitStack()
        val savedBy = android.os.SystemClock.uptimeMillis() + 3_000
        while (formatJournalTime(row("t1")!!.minuteOfDay) != lastPlate && android.os.SystemClock.uptimeMillis() < savedBy) Thread.sleep(50)
        val written = row("t1")!!.minuteOfDay
        val during = synchronized(events) { events.filter { it.first <= upAt }.map { "${it.second} at ${it.first} ms" } }
        val later = synchronized(events) { events.filter { it.first > upAt }.map { "${it.second} at ${it.first} ms" } }
        val end = if (lastPlate != null && during.isEmpty()) "the release of the first finger" else "a cancel (plate before the release $lastPlate, lifecycle and focus $during)"
        d.log("R111 end: the move ended by $end; first finger up at $upAt ms, saved ${formatJournalTime(written)}, last plate $lastPlate, lifecycle and focus after the release $later")
        assertTrue("R111: the first finger still moved the entry (${formatJournalTime(written)})", written > 13 * 60 + 20)
        assertEquals("R111: the saved time is the last plate", lastPlate, formatJournalTime(written))
        val h = header()
        val c = Touch(d)
        c.down(0, h.bounds.centerX() + d.dp(30f), headerGripY())
        c.slide(0, h.bounds.centerX() + d.dp(30f), headerGripY() + d.screenHeight() / 5, steps = 30)
        Thread.sleep(100)
        c.upAll()
        d.awaitTrue("control: the same pull without a move closes the day", 8_000) { dayClosed() }
    }

    @Test
    fun aSecondFingerOnTodayTheStripTheHandleAndTheTimelineDoesNothing() {
        seedMock()
        openJournal()
        val y = today.minusDays(1)
        openDay(y)
        val title0 = title()
        val strip0 = selectedStripDay()!!.desc
        val count0 = live().size
        val t = hold(cardText("y3")!!, 700)
        try {
            awaitLifted()
            Thread.sleep(500)
            val tb = todayButton()!!
            t.down(1, x(tb), y(tb)); Thread.sleep(60); t.up(1); d.settle(300)
            val s = strip()!!
            t.down(1, s.bounds.left + d.dp(40f), y(s)); t.slide(1, s.bounds.right - d.dp(40f), y(s), steps = 10); t.up(1); d.settle(400)
            t.down(1, x(s), y(s)); t.slide(1, x(s), y(s) + d.screenHeight() / 2, steps = 25); t.up(1); d.settle(400)
            val hd = handle()
            t.down(1, x(hd), y(hd)); Thread.sleep(60); t.up(1); d.settle(300)
            val other = stripDay(today.minusDays(2))
            if (other != null) { t.down(1, x(other), y(other)); Thread.sleep(60); t.up(1); d.settle(300) }
            val free = cardText("y7") ?: cardText("y6")!!
            t.down(1, x(free), y(free)); Thread.sleep(60); t.up(1); d.settle(300)
            val tm = timeOf("y1")
            if (tm != null) { t.down(1, x(tm), y(tm)); Thread.sleep(60); t.up(1); d.settle(300) }
            val tl = timeline().bounds
            t.down(1, tl.centerX(), tl.bottom - d.dp(60f)); Thread.sleep(60); t.up(1); d.settle(300)
            assertEquals("R111: Today, the strip, the handle did nothing (title)", title0, title())
            assertEquals("R111: the selected day unchanged", strip0, selectedStripDay()?.desc)
            assertFalse("R111: the month not opened", monthOpen())
            assertFalse("R111: no edit from the second finger", editing())
            assertFalse("R111: no time dialog from the second finger", dialogOpen())
            assertEquals("R111: no entry from the second finger", count0, live().size)
            assertNotNull("R111: the move goes on", plate())
            stepDown(t, 0, 2)
            Thread.sleep(300)
        } finally {
            t.upAll()
        }
        awaitStack()
        assertTrue("R111: the first finger moved the entry", row("y3")!!.minuteOfDay > 12 * 60 + 30)
        d.tap(handle())
        d.awaitTrue("control: the handle opens the month without a move") { monthOpen() }
    }

    @Test
    fun aSecondFingerOnTheLiftedCardDoesNotTakeTheMoveOver() {
        openToday()
        val t = hold(cardText("t1")!!, 700)
        val written: Int
        try {
            awaitLifted()
            Thread.sleep(500)
            stepDown(t, 0, 2)
            Thread.sleep(300)
            val shown = minuteOf(plate())
            val c = card("t1")!!
            t.down(1, x(c) + d.dp(60f), y(c))
            Thread.sleep(200)
            t.up(0)
            d.settle(300)
            written = row("t1")!!.minuteOfDay
            assertEquals("R111: the release is the first finger's up", shown, written)
            val (x1, y1) = t.position(1)
            t.slide(1, x1, y1 + d.dp(120f), steps = 15)
            Thread.sleep(400)
        } finally {
            t.upAll()
        }
        awaitStack()
        assertEquals("R111: the second finger did not move the entry", written, row("t1")!!.minuteOfDay)
        assertFalse(editing())
    }

    @Test
    fun aFingerOnACardBeforeAHeaderPullNeitherLiftsNorEdits() {
        openToday()
        val count0 = live().size
        val c = cardText("t2")!!
        val h = header()
        val t = Touch(d)
        t.down(0, x(c), y(c))
        Thread.sleep(80)
        t.down(1, h.bounds.centerX() + d.dp(30f), headerGripY())
        t.slide(1, h.bounds.centerX() + d.dp(30f), headerGripY() + d.screenHeight() / 10, steps = 20)
        Thread.sleep(900)
        assertEquals("R111: the card under a finger placed before the pull is not lifted", 0, hourLabels())
        val (x1, y1) = t.position(1)
        t.slide(1, x1, y1 - d.screenHeight() / 10, steps = 20)
        t.up(1)
        d.awaitTrue("the screen back after the pull", 6_000) { dayFull() }
        Thread.sleep(700)
        assertEquals("R111: still not lifted after the screen came back", 0, hourLabels())
        t.up(0)
        d.settle(800)
        assertFalse("R111: the finger from the pull opens no edit", editing())
        assertEquals(count0, live().size)
        val p = Touch(d)
        p.down(0, h.bounds.centerX() + d.dp(30f), headerGripY())
        p.slide(0, h.bounds.centerX() + d.dp(30f), headerGripY() + d.screenHeight() / 10, steps = 20)
        Thread.sleep(200)
        val c2 = cardText("t3")!!
        p.down(1, x(c2), y(c2))
        Thread.sleep(800)
        assertEquals("R111: a long press during a held pull does not lift", 0, hourLabels())
        val (px, py) = p.position(0)
        p.slide(0, px, py - d.screenHeight() / 10, steps = 20)
        p.up(0)
        d.awaitTrue("the screen back", 6_000) { dayFull() }
        p.up(1)
        d.settle(800)
        assertFalse("R111: that finger opens no edit after the pull", editing())
    }

    @Test
    fun aDayChangeThenALongPressRightAwayLeavesTheScreenAlive() {
        softKeyboard()
        seedMock()
        openJournal()
        openDay(today.minusDays(1))
        val tb = todayButton()!!
        val c = cardText("y2")!!
        val t = Touch(d)
        t.down(0, x(tb), y(tb)); Thread.sleep(50); t.up(0)
        Thread.sleep(60)
        val g = Touch(d)
        g.down(0, x(c), y(c))
        Thread.sleep(800)
        g.upAll()
        d.settle(1_500)
        d.awaitTrue("today shown", 6_000) { todayButton() == null }
        d.awaitTrue("no ruler left", 6_000) { hourLabels() == 0 }
        assertTrue("no input blocker left after the day change", d.byTag(JournalDayTags.InputBlocker).isEmpty())
        d.tap(cardText("t2")!!)
        d.awaitTrue("the screen is alive: a tap edits", 6_000) { editing() }
        d.tap(done()!!)
        d.awaitTrue("done") { !editing() }
        val s = strip()!!
        val c2 = d.nodes().firstOrNull { it.tag?.startsWith("journal_timeline_card_") == true && d.onScreen(it) }
            ?: error("no card on screen before the week swipe")
        val w = Touch(d)
        w.down(0, s.bounds.left + d.dp(40f), y(s)); w.slide(0, s.bounds.right - d.dp(40f), y(s), steps = 8); w.up(0)
        d.awaitTrue("the week swipe shows the day a week back, it has no cards", 6_000) {
            d.nodes().none { it.tag?.startsWith("journal_timeline_card_") == true && d.onScreen(it) }
        }
        d.log("after the week swipe: the long press goes to the free space where ${c2.tag} was ${c2.bounds}, selected ${selectedStripDay()?.desc}")
        val g2 = Touch(d)
        g2.down(0, x(c2), y(c2)); Thread.sleep(800); g2.upAll()
        d.settle(1_500)
        d.awaitTrue("no ruler left after the week swipe", 6_000) { hourLabels() == 0 }
        assertTrue("no input blocker after the week swipe", d.byTag(JournalDayTags.InputBlocker).isEmpty())
        assertFalse("R94/П-54: a long press opens no edit, selected ${selectedStripDay()?.desc}", editing())
        val tl = timeline().bounds
        d.tap(tl.left + tl.width() * 2 / 5, tl.bottom - d.dp(120f))
        d.awaitTrue("alive after a week swipe and a long press: a free tap edits", 6_000) { editing() }
    }

    @Test
    fun accessibilityActionsOnTheDayControlsDoNothingDuringTheMove() {
        seedMock()
        openJournal()
        openDay(today.minusDays(1))
        val title0 = title()
        val t = hold(cardText("y3")!!, 700)
        try {
            awaitLifted()
            Thread.sleep(500)
            val today = a11yClick(s(app.tessera.R.string.note_date_today))
            val handle = a11yClick(s(app.tessera.R.string.journal_month_show))
            d.settle(600)
            d.log("a11y clicks performed: Today $today, handle $handle")
            assertEquals("R111: TalkBack Today does nothing", title0, title())
            assertFalse("R111: TalkBack handle does nothing", monthOpen())
            assertTrue(dayFull())
        } finally {
            t.upAll()
        }
        awaitStack()
    }
}
