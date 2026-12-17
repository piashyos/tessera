package app.tessera.ui.journal

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.Locale
import kotlin.math.exp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class JournalMoveWindowDeviceTest : JournalAppHarness() {

    private fun openToday() {
        seedMock()
        openJournal()
        openDay(today)
    }

    private fun smoothSpringAt(ms: Long): Float {
        val u = Math.sqrt(195.0) * ms / 1000.0
        return (1.0 - (1.0 + u) * exp(-u)).toFloat()
    }

    private fun releaseEarly(name: String, releaseAfterMs: Long) {
        openToday()
        val count0 = live().size
        val c = cardText("t2")!!
        record(name)
        val t = Touch(d)
        try {
            t.down(0, x(c), y(c))
            d.await("the expansion starts", 6_000) { if (hourLabels() > 0) Unit else null }
            val started = SystemClock.uptimeMillis()
            val releaseAt = started + slow(releaseAfterMs)
            while (SystemClock.uptimeMillis() < releaseAt) Thread.sleep(5)
            val upAt = SystemClock.uptimeMillis()
            t.up(0)
            val p = smoothSpringAt(((upAt - started) / slowScale).toLong())
            d.log("$name: released ${upAt - started} ms after the expansion started, p by the spring ${"%.2f".format(p)}")
            val samples = mutableListOf<String>()
            val until = SystemClock.uptimeMillis() + slow(1_500)
            while (SystemClock.uptimeMillis() < until) {
                val b = card("t2")?.bounds
                samples += "+${SystemClock.uptimeMillis() - upAt} top ${b?.top} h ${b?.height()} labels ${hourLabels()} plate ${plate()}"
                Thread.sleep(60)
            }
            d.log("$name samples: ${samples.joinToString(" | ")}")
        } finally {
            t.upAll()
        }
        awaitStack(slow(6_000) + 6_000)
        stopRecording()
        assertTrue("the day stays open", dayFull())
        assertFalse("R60: an early still release opens no edit", editing())
        assertEquals(count0, live().size)
        assertEquals("R60: an early still release writes nothing", 14 * 60 + 5, row("t2")!!.minuteOfDay)
    }

    @Test
    fun aReleaseAtAThirdOfTheExpansionLandsWithoutAJump() = releaseEarly("m_release_p03", 79)

    @Test
    fun aReleaseAtHalfTheExpansionLandsWithoutAJump() = releaseEarly("m_release_p05", 120)

    private fun liftAndRelease() {
        val t = hold(cardText("t2")!!, 700)
        try {
            awaitLifted(ms = slow(4_000) + 4_000)
            Thread.sleep(300)
        } finally {
            t.upAll()
        }
    }

    private fun inWindow() = hourLabels() > 0 || plate() != null

    private fun assertOnTheWeekOfToday(what: String) {
        awaitStack(slow(6_000) + 6_000)
        stopRecording()
        d.settle(1_000)
        val selected = selectedStripDay()
        val cell = stripDay(today)
        d.log("$what: selected ${selected?.desc}, today cell ${cell?.bounds}, strip ${strip()?.bounds}, title ${title()}")
        assertNotNull("$what: the cell of the selected day is on the strip", cell)
        assertTrue(
            "$what: the selected day is today",
            selected?.desc?.startsWith(formatJournalDate(today, today, Locale.getDefault())) == true,
        )
    }

    @Test
    fun aStripFlingInTheWindowEndsOnTheWeekOfTheSelectedDay() {
        openToday()
        record("m_strip_fling_window")
        liftAndRelease()
        val s = strip()!!
        val inWindow = inWindow()
        val f = Touch(d)
        try {
            f.down(0, s.bounds.left + d.dp(40f), y(s))
            f.slide(0, s.bounds.right - d.dp(40f), y(s), steps = 6, frameMs = 8)
            f.up(0)
        } finally {
            f.upAll()
        }
        d.log("strip fling: in the window before $inWindow and after ${inWindow()}, right after it the today cell ${stripDay(today)?.bounds}, selected ${selectedStripDay()?.desc}")
        assertOnTheWeekOfToday("strip fling in the window")
    }

    private fun a11yScrollStripBackward(): Boolean? {
        val root = d.ua.rootInActiveWindow ?: return null
        val s = strip()!!.bounds
        val queue = ArrayDeque(listOf(root))
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            val r = Rect().also { n.getBoundsInScreen(it) }
            if (n.isScrollable && r.top >= s.top - 4 && r.bottom <= s.bottom + 4) {
                return n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
        }
        return null
    }

    @Test
    fun aTalkBackScrollOfTheStripInTheWindowEndsOnTheWeekOfTheSelectedDay() {
        openToday()
        record("m_strip_talkback_window")
        liftAndRelease()
        val inWindow = inWindow()
        val scrolled = a11yScrollStripBackward()
        d.log("TalkBack strip scroll: in the window before $inWindow and after ${inWindow()}, performAction $scrolled, right after it the today cell ${stripDay(today)?.bounds}, selected ${selectedStripDay()?.desc}")
        assertOnTheWeekOfToday("TalkBack strip scroll in the window")
    }
}
