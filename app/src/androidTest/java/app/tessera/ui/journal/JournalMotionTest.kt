package app.tessera.ui.journal

import app.tessera.core.preferences.JournalViewMode
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.ui.journal.components.JournalEntryCardTags
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@HiltAndroidTest
class JournalMotionTest : JournalAppHarness() {

    @Before
    fun scene() {
        theme(ThemeMode.LIGHT, ThemePalette.WARM, grain = true, gradient = true, motion = false)
        language("ru")
        clockAt()
        seedMock()
    }

    private fun pullHeader(fraction: Float, steps: Int = 40): Touch {
        val h = header()
        val t = Touch(d)
        val x = h.bounds.centerX() + d.dp(30f)
        t.down(0, x, headerGripY())
        t.slide(0, x, headerGripY() + (d.screenHeight() * fraction).toInt(), steps = steps, frameMs = 16)
        return t
    }

    private fun dragTo(t: Touch, plateText: String) {
        var (x, y) = t.position(0)
        repeat(300) {
            if (plate() == plateText) return
            y += d.dp(2f)
            t.move(0, x, y)
            Thread.sleep(30)
        }
        error("the plate never showed $plateText, it shows ${plate()}")
    }

    @Test
    fun j09OpenFromCard() {
        openJournal()
        record("m_j09_open_card")
        d.tap(feedCard(today)!!)
        d.awaitTrue("open", slow(10_000)) { dayFull() }
        stopRecording()
    }

    @Test
    fun j10CloseByPull() {
        openJournal()
        openDay(today)
        record("m_j10_close_pull")
        val back = pullHeader(0.10f)
        Thread.sleep(500)
        back.upAll()
        d.settle(slow(1_000))
        stopRecording()
        record("m_j10_close_pull_close")
        val close = pullHeader(0.30f, steps = 50)
        Thread.sleep(300)
        close.upAll()
        d.awaitTrue("closed", slow(6_000)) { dayClosed() }
        stopRecording()
    }

    @Test
    fun j11j12CellOpenAndClose() {
        runBlocking { prefs.setJournalViewMode(JournalViewMode.Calendar) }
        openJournal()
        record("m_j11_open_cell")
        d.tap(calendarCell(today.minusDays(1))!!)
        d.awaitTrue("open", slow(10_000)) { dayFull() }
        stopRecording()
        d.settle(slow(800))
        record("m_j12_close_cell")
        val close = pullHeader(0.30f, steps = 50)
        Thread.sleep(300)
        close.upAll()
        d.awaitTrue("closed", slow(6_000)) { dayClosed() }
        stopRecording()
    }

    @Test
    fun j13j14LiftMoveAndDropBesideANeighbour() {
        openJournal()
        openDay(today)
        record("m_j13_j14_move")
        val t = hold(cardText("t1")!!, 900)
        awaitLifted(ms = slow(4_000))
        dragTo(t, "13:45")
        Thread.sleep(500)
        t.upAll()
        awaitStack(slow(6_000))
        d.settle(slow(800))
        val again = hold(cardText("t1")!!, 900)
        awaitLifted(ms = slow(4_000))
        dragTo(again, "14:00")
        Thread.sleep(400)
        again.upAll()
        awaitStack(slow(6_000))
        d.settle(slow(800))
        stopRecording()
    }

    @Test
    fun r102StripInTheEdit() {
        softKeyboard()
        openJournal()
        openDay(today)
        record("m_r102_strip_edit")
        d.tap(cardText("t2")!!)
        d.awaitIme()
        d.settle(slow(800))
        d.tap(d.byTag(JournalEntryCardTags.Done).first())
        d.awaitTrue("the keyboard gone", slow(10_000)) { d.imeTop() == null }
        d.settle(slow(1_000))
        stopRecording()
    }

    @Test
    fun plusCreatesAnEntry() {
        softKeyboard()
        openJournal()
        openDay(today)
        record("m_plus")
        d.tap(plus()!!)
        d.awaitIme()
        d.type("qa")
        d.settle(slow(600))
        d.tap(d.byTag(JournalEntryCardTags.Done).first())
        d.awaitTrue("the keyboard gone", slow(10_000)) { d.imeTop() == null }
        d.settle(slow(1_200))
        stopRecording()
    }

    private class R103Sample(val ms: Long, val labels: Int, val lifted: android.graphics.Rect?, val empty: android.graphics.Rect?) {
        override fun toString() = "$ms:labels $labels lifted ${lifted?.top}..${lifted?.bottom} empty ${empty?.top}"
    }

    private fun r103Probe(liftedId: String, emptyId: String): List<R103Sample> {
        val seen = mutableListOf<R103Sample>()
        val start = android.os.SystemClock.uptimeMillis()
        while (android.os.SystemClock.uptimeMillis() - start < 900 + slow(2_500)) {
            val ns = d.nodes()
            seen += R103Sample(
                ms = android.os.SystemClock.uptimeMillis() - start,
                labels = ns.count { it.tag?.startsWith("journal_timeline_hour_") == true },
                lifted = ns.firstOrNull { it.tag == "journal_timeline_card_$liftedId" }?.bounds,
                empty = ns.firstOrNull { it.tag == "journal_timeline_card_$emptyId" }?.bounds,
            )
        }
        return seen
    }

    private fun assertR103(name: String, fingerY: Int, seen: List<R103Sample>) {
        val lifted = seen.mapNotNull { it.lifted }
        val away = lifted.filter { fingerY !in it.top..it.bottom }
        val tops = lifted.map { it.top }
        val maxGap = seen.zipWithNext { x, y -> y.ms - x.ms }.maxOrNull()
        val changes = seen.filterIndexed { i, x ->
            i == 0 || x.labels != seen[i - 1].labels || x.empty?.top != seen[i - 1].empty?.top ||
                (i + 1 < seen.size && (seen[i + 1].labels != x.labels || seen[i + 1].empty?.top != x.empty?.top))
        }
        d.log(
            "R103 $name ×$slowScale: finger y $fingerY, ${seen.size} samples, without lifted ${seen.size - lifted.size}, " +
                "lifted top ${tops.minOrNull()}..${tops.maxOrNull()}, away ${away.size}, max gap ${maxGap}ms, changes ${changes.joinToString(" | ")}",
        )
        val ruler = seen.filter { it.labels > 0 }
        assertTrue("R103 $name ×$slowScale: the ruler opened within the window, ${seen.size} samples", ruler.isNotEmpty())
        assertTrue("R103 $name ×$slowScale: the lifted card is in every sample", lifted.size == seen.size)
        assertTrue("R103 $name ×$slowScale: the lifted card stays under the finger y $fingerY: $away", away.isEmpty())
        assertTrue("R103 $name ×$slowScale: the lifted card top drifts ${tops.min()}..${tops.max()}", tops.max() - tops.min() <= d.dp(6f))
        val both = ruler.filter { it.empty != null }
        assertTrue("R103 $name ×$slowScale: a frame with hour labels shows the empty card: $both", both.isEmpty())
    }

    @Test
    fun r103EmptyNewEntryWhenAnotherCardLifts() {
        softKeyboard()
        openJournal()
        openDay(today)
        d.tap(plus()!!)
        d.awaitIme()
        d.settle(slow(800))
        val id = live().single { it.isNew }.id
        val c1 = d.await("t1") { cardText("t1") }
        d.log("R103 below: the empty new card ${card(id)?.bounds}, t1 ${c1.bounds}")
        record("m_r103_empty_new_lift")
        val t = Touch(d)
        t.down(0, x(c1), y(c1))
        val (_, fingerY) = t.position(0)
        val seen = r103Probe("t1", id)
        t.upAll()
        awaitStack(slow(6_000))
        d.settle(slow(800))
        stopRecording()
        assertR103("below", fingerY, seen)
    }

    @Test
    fun r103EmptyNewEntryAboveTheLiftedCard() {
        softKeyboard()
        openJournal()
        openDay(today)
        d.tap(plus()!!)
        d.awaitIme()
        d.settle(slow(800))
        val id = live().single { it.isNew }.id
        val c3 = d.await("t3 above the keyboard") { cardText("t3")?.takeIf { it.bounds.bottom < (d.imeTop() ?: d.screenHeight()) } }
        d.log("R103 above: the empty new card ${card(id)?.bounds}, t3 ${c3.bounds}")
        record("m_r103_empty_new_above")
        val t = Touch(d)
        t.down(0, x(c3), y(c3))
        val (_, fingerY) = t.position(0)
        val seen = r103Probe("t3", id)
        t.upAll()
        awaitStack(slow(6_000))
        d.settle(slow(800))
        stopRecording()
        assertR103("above", fingerY, seen)
    }

    @Test
    fun monthOpensAndFolds() {
        openJournal()
        openDay(today)
        record("m_month")
        d.tap(handle())
        d.awaitTrue("open", slow(10_000)) { monthOpen() }
        d.settle(slow(700))
        d.log("Н12 the handle fold tap at ${android.os.SystemClock.uptimeMillis()}")
        d.tap(handle())
        d.awaitTrue("folded", slow(10_000)) { !monthOpen() }
        d.settle(slow(700))
        val s = strip()!!
        val t = Touch(d)
        t.down(0, s.bounds.centerX(), s.bounds.centerY())
        t.slide(0, s.bounds.centerX(), s.bounds.centerY() + d.dp(260f), steps = 40)
        t.upAll()
        d.awaitTrue("open by the strip", slow(10_000)) { monthOpen() }
        d.settle(slow(700))
        val m = month()!!
        val up = Touch(d)
        up.down(0, x(m), m.bounds.bottom - d.dp(30f))
        up.slide(0, x(m), m.bounds.top, steps = 25)
        up.upAll()
        val upAt = android.os.SystemClock.uptimeMillis()
        d.log("Н12 the swipe-up finger is up at $upAt")
        var plusAt = -1L
        val heights = mutableListOf<String>()
        while (plusAt < 0 && android.os.SystemClock.uptimeMillis() - upAt < slow(3_000)) {
            val ms = android.os.SystemClock.uptimeMillis() - upAt
            if (plus() != null) plusAt = ms
            heights += "$ms:${block()?.bounds?.height()}"
        }
        d.log("Н12 after the swipe-up UP: plus in the tree at $plusAt ms, block heights ${heights.joinToString(" ")}")
        d.awaitTrue("folded by a swipe up", slow(10_000)) { !monthOpen() }
        d.settle(slow(700))
        stopRecording()
    }

    @Test
    fun r20APastDayEmptiedByADeleteClosesInItsPlace() {
        entry("p2", today.minusDays(2), 11 * 60, "Купил лампу")
        openJournal()
        listOf(Triple(today.minusDays(3), "f1", "back"), Triple(today.minusDays(2), "p2", "pull")).forEach { (day, id, how) ->
            val source = d.await("the card of $day") { feedCard(day) }
            d.tap(source)
            d.awaitTrue("open", slow(10_000)) { dayFull() }
            d.settle(slow(700))
            d.tap(d.await("the entry $id") { cardText(id) })
            d.awaitTrue("editing") { editing() }
            d.tap(d.byTag(JournalEntryCardTags.Delete).first())
            d.awaitTrue("R20: the only entry deleted") { liveOn(day).isEmpty() }
            d.settle(slow(1_000))
            record("m_r20_emptied_$how")
            val start = android.os.SystemClock.uptimeMillis()
            if (how == "back") d.back() else pullHeader(0.30f, steps = 50).also { Thread.sleep(300) }.upAll()
            val samples = mutableListOf<String>()
            while (!dayClosed() && android.os.SystemClock.uptimeMillis() - start < slow(8_000)) {
                samples += "+${android.os.SystemClock.uptimeMillis() - start} container ${container()?.bounds?.toShortString()} copy ${d.byTag(JournalTags.SourceCopy).firstOrNull()?.bounds?.toShortString()}"
            }
            d.settle(slow(1_000))
            stopRecording()
            d.log("R20 emptied $day by $how: source ${source.bounds.toShortString()}, after the close the card ${feedCard(day)?.bounds?.toShortString()}, the card of ${today.minusDays(6)} ${feedCard(today.minusDays(6))?.bounds?.toShortString()}")
            samples.forEach { d.log("R20 emptied $day by $how: $it") }
            assertTrue("R20: the emptied day $day closes by $how", dayClosed())
        }
    }

    @Test
    fun predictiveBackShrinksAndCloses() {
        openJournal()
        openDay(today)
        record("m_predictive_back")
        val t = Touch(d)
        val yMid = d.screenHeight() / 2
        t.down(0, 2, yMid)
        t.slide(0, d.screenWidth() / 3, yMid, steps = 30)
        Thread.sleep(400)
        t.upAll()
        d.awaitTrue("closed", slow(6_000)) { dayClosed() }
        stopRecording()
    }
}
