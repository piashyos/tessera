package app.tessera.ui.journal

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import app.tessera.core.preferences.JournalViewMode
import app.tessera.ui.journal.components.JournalEntryCardTags
import app.tessera.ui.notes.UiNode
import app.tessera.ui.sleepUntil
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class JournalRound2DeviceTest : JournalAppHarness() {

    private data class Spot(val name: String, val x: Int, val y: Int)

    private fun awaitDayOpen() =
        d.awaitTrue("the day open", 8_000) { dayFull() && d.byTag(JournalTimelineTags.Root).isNotEmpty() }

    private fun closeDay() {
        d.tap(arrow())
        d.awaitTrue("the day closed", 8_000) { dayClosed() }
        d.settle(1_000)
    }

    private fun spotsInTheDay(source: () -> UiNode?): List<Spot> {
        d.tap(d.await("the source") { source() })
        awaitDayOpen()
        d.settle(1_000)
        val t2 = cardText("t2") ?: error("no t2")
        val (fx, fy) = freeSpotBelow("t3")
        val spots = listOf(Spot("t2", x(t2), y(t2)), Spot("free", fx, fy))
        d.log("R50 spots in the open day: $spots")
        closeDay()
        return spots
    }

    private fun doubleTap(x1: Int, y1: Int, gap: Long, x2: Int, y2: Int): Long {
        val t0 = SystemClock.uptimeMillis() + 20
        val a = Touch(d)
        sleepUntil(t0)
        a.down(0, x1, y1, t0, sync = false)
        sleepUntil(t0 + 50)
        a.up(0, t0 + 50, sync = false)
        val b = Touch(d)
        sleepUntil(t0 + 50 + gap)
        b.down(0, x2, y2, t0 + 50 + gap, sync = false)
        sleepUntil(t0 + 100 + gap)
        b.up(0, t0 + 100 + gap, sync = false)
        return t0 + 50 + gap
    }

    private fun aSecondTapMidOpeningReachesNothing(
        kind: String,
        gaps: List<Long> = listOf(100L, 150L, 250L),
        cycles: Int? = null,
        source: () -> UiNode?,
    ) {
        seedMock()
        openJournal()
        val spots = spotsInTheDay(source)
        val rows = live().map { it.id to it.minuteOfDay }.toSet()
        val failures = mutableListOf<String>()
        val plan = gaps.flatMap { g -> (listOf<Spot?>(null) + spots).map { g to it } }
        val runs = if (cycles == null) plan else generateSequence { plan }.flatten().take(cycles).toList()
        runs.forEachIndexed { index, (gap, spot) ->
            run {
                val src = d.await("the source") { source() }
                val before = src.bounds
                val at = spot ?: Spot("same", x(src), y(src))
                record("r50_${kind.replace(' ', '_')}_${at.name}_${gap}_$index")
                doubleTap(x(src), y(src), gap, at.x, at.y)
                awaitDayOpen()
                d.settle(1_500)
                stopRecording()
                val now = live().map { it.id to it.minuteOfDay }.toSet()
                val strip = selectedStripDay()?.desc.orEmpty()
                val line = "$kind second tap ${at.name} ${gap} ms after the first: editing ${editing()}, " +
                    "ime ${d.imeTop()}, dialog ${dialogOpen()}, containers ${d.byTag(JournalTags.Container).size}, " +
                    "entries ${now.size}/${rows.size}, new ${now - rows}, strip $strip"
                d.log("R50: $line")
                if (editing() || now != rows || dialogOpen() || d.byTag(JournalTags.Container).size != 1 ||
                    !strip.startsWith(formatJournalDate(today, today, locale))
                ) failures += line
                if (editing()) {
                    d.back()
                    d.settle(800)
                }
                closeDay()
                val after = d.await("the source after the close") { source() }.bounds
                d.log("R50: $kind the source before $before after $after")
                if (after != before) failures += "$kind second tap ${at.name}: the source moved from $before to $after"
                runBlocking { live().map { it.id }.filter { id -> rows.none { it.first == id } }.forEach { journal.hardDelete(it) } }
            }
        }
        assertTrue("R50: ${failures.joinToString("; ")}", failures.isEmpty())
    }

    @Test
    fun aSecondTapOnTheFeedMidOpeningReachesNothing() {
        aSecondTapMidOpeningReachesNothing("feed") { feedCard(today) }
    }

    @Test
    fun aSecondTapOnTheCalendarMidOpeningReachesNothing() {
        runBlocking { prefs.setJournalViewMode(JournalViewMode.Calendar) }
        aSecondTapMidOpeningReachesNothing("calendar") { calendarCell(today) }
    }

    @Test
    fun aSecondTapOnTheFeedAtTheWindowEdgeReachesNothing() {
        aSecondTapMidOpeningReachesNothing("feed edge", gaps = listOf(250L), cycles = 10) { feedCard(today) }
    }

    @Test
    fun aSecondTapOnTheCalendarAtTheWindowEdgeReachesNothing() {
        runBlocking { prefs.setJournalViewMode(JournalViewMode.Calendar) }
        aSecondTapMidOpeningReachesNothing("calendar edge", gaps = listOf(250L), cycles = 10) { calendarCell(today) }
    }

    @Test
    fun aTapAfterTheInputBlockerLeftAndTheDoubleTapTimeoutPassedIsHandledAsUsual() {
        seedMock()
        openJournal()
        d.tap(d.await("the source") { feedCard(today) })
        awaitDayOpen()
        d.settle(1_000)
        val p = plus() ?: error("no plus in the open day")
        val (fx, fy) = freeSpotBelow("t3")
        val spots = listOf(Spot("plus", x(p), y(p)), Spot("free", fx, fy))
        d.log("R50 control spots in the open day: $spots")
        closeDay()
        val rows = live().map { it.id }.toSet()
        val timeout = android.view.ViewConfiguration.getDoubleTapTimeout().toLong()
        val failures = mutableListOf<String>()
        for (spot in spots) {
            repeat(5) { i ->
                val src = d.await("the source") { feedCard(today) }
                record("r50_control_after_blocker_${spot.name}_$i")
                val t0 = SystemClock.uptimeMillis() + 20
                val a = Touch(d)
                sleepUntil(t0)
                a.down(0, x(src), y(src), t0, sync = false)
                sleepUntil(t0 + 50)
                a.up(0, t0 + 50, sync = false)
                var blockerSeen = -1L
                var blockerGone = -1L
                var ready = false
                val deadline = t0 + 10_000
                while (SystemClock.uptimeMillis() < deadline) {
                    val blocked = d.byTag(JournalDayTags.InputBlocker).isNotEmpty()
                    val now = SystemClock.uptimeMillis()
                    if (blocked) {
                        if (blockerSeen < 0) blockerSeen = now - t0
                        blockerGone = -1L
                    } else if (blockerGone < 0) {
                        blockerGone = now - t0
                    }
                    if (!blocked && now >= t0 + 50 + timeout && dayFull()) {
                        ready = true
                        break
                    }
                    SystemClock.sleep(20)
                }
                val b = Touch(d)
                val t1 = SystemClock.uptimeMillis() + 5
                val second = t1 - t0
                sleepUntil(t1)
                b.down(0, spot.x, spot.y, t1, sync = false)
                sleepUntil(t1 + 50)
                b.up(0, t1 + 50, sync = false)
                d.settle(1_500)
                stopRecording()
                val added = live().map { it.id }.toSet() - rows
                val line = "control ${spot.name} #$i: blocker first seen at $blockerSeen ms, gone at $blockerGone ms, " +
                    "the second DOWN at $second ms after the first DOWN (UP + double-tap timeout ${50 + timeout} ms): editing ${editing()}, " +
                    "focused ${field()?.focused}, new $added, ime ${d.imeTop()}"
                d.log("R50: $line")
                if (!ready || !editing() || added.size != 1) failures += "$line, waited for the blocker $ready"
                repeat(2) {
                    if (editing()) {
                        d.back()
                        d.settle(800)
                    }
                }
                closeDay()
                runBlocking { live().map { it.id }.filter { it !in rows }.forEach { journal.hardDelete(it) } }
            }
        }
        assertTrue("R50 control after the input blocker: ${failures.joinToString("; ")}", failures.isEmpty())
    }

    private fun logCardNodes(what: String, id: String) {
        val c = Rect(card(id)?.bounds ?: return).apply { inset(-2, -2) }
        d.nodes().filter { "journal_timeline_card_$id" in it.tags }.forEach {
            d.log("$what semantics: tag ${it.tag} text '${it.text.replace("\n", "⏎")}' desc '${it.desc}' clickable ${it.clickable} focused ${it.focused} editable ${it.editable} bounds ${it.bounds}")
        }
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            val r = Rect().also(n::getBoundsInScreen)
            if (c.contains(r)) {
                d.log("$what a11y: depth $depth ${n.className} text '${n.text?.toString()?.replace("\n", "⏎")}' desc '${n.contentDescription}' clickable ${n.isClickable} focusable ${n.isFocusable} editable ${n.isEditable} actions ${n.actionList.map { it.id }} bounds $r")
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1) }
        }
        d.ua.rootInActiveWindow?.let { walk(it, 0) }
    }

    private fun ownCardSpots(id: String): List<Spot> {
        val c = card(id)?.bounds ?: error("no card $id")
        val f = field()?.bounds ?: error("no field")
        val del = d.byTag(JournalEntryCardTags.Delete).first().bounds
        val spots = mutableListOf<Spot>()
        if (f.top - c.top >= d.dp(4f)) spots += Spot("top padding", f.centerX(), (c.top + f.top) / 2)
        spots += Spot("action row middle", (c.left + del.left) / 2, del.centerY())
        if (del.top - f.bottom >= d.dp(4f)) spots += Spot("between the field and the actions", f.centerX(), (f.bottom + del.top) / 2)
        if (c.bottom - del.bottom >= d.dp(4f)) spots += Spot("bottom padding", (c.left + del.left) / 2, (del.bottom + c.bottom) / 2)
        d.log("R94: card $id $c, field $f, delete $del, spots $spots")
        return spots
    }

    private fun tapsOnTheOwnCardKeepTheEdit(id: String, failures: MutableList<String>) {
        val rows = live().map { it.id }.toSet()
        for (spot in ownCardSpots(id)) {
            d.tap(spot.x, spot.y, 900)
            val still = editing() && field()?.focused == true
            val line = "card $id tap ${spot.name} (${spot.x},${spot.y}): editing ${editing()}, focused ${field()?.focused}, entries ${live().size}/${rows.size}, ime ${d.imeTop()}"
            d.log("R94: $line")
            if (!still || live().map { it.id }.toSet() != rows) failures += line
            if (!editing()) break
        }
    }

    @Test
    fun aTapOnTheOwnCardOffTheFieldAndTheIconsKeepsTheEdit() {
        softKeyboard()
        seedMock()
        openJournal()
        openDay(today)
        d.tap(cardText("t2")!!)
        d.await("the field of t2 focused") { field()?.takeIf { it.focused } }
        d.awaitIme()
        d.settle(1_000)
        logCardNodes("R94 edit t2", "t2")
        shot("r2_edit_t2")
        val failures = mutableListOf<String>()
        tapsOnTheOwnCardKeepTheEdit("t2", failures)
        if (editing()) {
            d.tap(done()!!)
            d.awaitTrue("Done ends the edit") { !editing() }
        }
        d.settle(1_000)
        d.tap(plus()!!)
        d.awaitIme()
        d.await("the new field focused") { field()?.takeIf { it.focused } }
        d.settle(1_000)
        val id = live().single { it.isNew }.id
        logCardNodes("R94 edit new", id)
        tapsOnTheOwnCardKeepTheEdit(id, failures)
        assertTrue("R94: ${failures.joinToString("; ")}", failures.isEmpty())
    }

    @Test
    fun anotherActivityOnTopDuringTheMoveCancelsIt() {
        seedMock()
        openJournal()
        openDay(today)
        val t = hold(cardText("t2")!!, 700)
        try {
            awaitLifted()
            Thread.sleep(500)
            var (x, y) = t.position(0)
            repeat(8) {
                y += d.dp(8f)
                t.move(0, x, y)
                Thread.sleep(60)
            }
            d.log("R101: the plate before another activity ${plate()}")
            d.shell("am start -W -a android.settings.SETTINGS")
            Thread.sleep(1_500)
        } finally {
            runCatching { t.upAll() }
        }
        d.log("R101: the release ${t.sent.takeLast(2)}")
        d.shell("input keyevent KEYCODE_BACK")
        d.settle(1_500)
        d.await("back in the app") { d.byTag(JournalTimelineTags.Root).firstOrNull() }
        d.settle(1_000)
        assertEquals("R101: another activity on top writes nothing", 14 * 60 + 5, row("t2")!!.minuteOfDay)
        assertEquals("R101: the stack after the return", 0, hourLabels())
        assertEquals("R101: no plate after the return", null, plate())
    }
}
