package app.tessera.ui.journal

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class JournalMoveBackGestureTest : JournalAppHarness() {

    private fun openToday() {
        seedMock()
        openJournal()
        openDay(today)
    }

    private fun stepDown(t: Touch, changes: Int) {
        var seen = 0
        var last = plate()
        var (x, y) = t.position(0)
        var guard = 0
        while (seen < changes && guard++ < 250) {
            y += d.dp(2f)
            t.move(0, x, y)
            Thread.sleep(40)
            val now = plate()
            if (now != null && now != last) {
                seen++
                last = now
                Thread.sleep(200)
            }
        }
    }

    private fun edgeSwipe(t: Touch, id: Int, toFraction: Float) {
        val y = d.screenHeight() / 2
        t.down(id, 2, y)
        t.slide(id, (d.screenWidth() * toFraction).toInt(), y, steps = 30, frameMs = 16)
    }

    @Test
    fun anEdgeBackBySecondFingerDuringTheMoveTakesOnlyTheMove() {
        openToday()
        val t = hold(cardText("t2")!!, 700)
        try {
            awaitLifted()
            Thread.sleep(500)
            stepDown(t, 3)
            val target = plate()
            edgeSwipe(t, 1, 0.33f)
            Thread.sleep(400)
            val shrunk = !dayFull()
            d.log("edge back during the move: day full ${!shrunk}, container ${container()?.bounds}, hour labels ${hourLabels()}, plate ${plate()}")
            t.up(1)
            Thread.sleep(1_200)
            d.log("after the edge finger lifts: day closed ${dayClosed()}, hour labels ${hourLabels()}, plate ${plate()}, target was $target")
            assertFalse("R101: the back gesture during the move does not close the day", dayClosed())
            if (hourLabels() == 0) {
                assertEquals("R101: a cancelled move writes nothing", 14 * 60 + 5, row("t2")!!.minuteOfDay)
            }
        } finally {
            t.upAll()
        }
        d.settle(1_000)
        d.log("t2 at ${row("t2")!!.minuteOfDay}, day full ${dayFull()}, editing ${editing()}")
        assertTrue("the day stays open", dayFull())
        assertFalse("no edit", editing())
    }

    private fun backKey() {
        val down = SystemClock.uptimeMillis()
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action ->
            val ev = KeyEvent(
                down, SystemClock.uptimeMillis(), action, KeyEvent.KEYCODE_BACK, 0, 0,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM or KeyEvent.FLAG_VIRTUAL_HARD_KEY,
                InputDevice.SOURCE_KEYBOARD,
            )
            d.ua.injectInputEvent(ev, true)
        }
    }

    @Test
    fun aFingerOnACardBeforeABackNeitherLiftsNorEdits() {
        openToday()
        val count0 = live().size
        val c = cardText("t2")!!
        val t = Touch(d)
        try {
            t.down(0, x(c), y(c))
            Thread.sleep(150)
            backKey()
            Thread.sleep(900)
            d.log("finger on t2, then back: day closed ${dayClosed()}, day full ${dayFull()}, hour labels ${hourLabels()}, editing ${editing()}")
            assertEquals("R111: the card under a finger placed before the back is not lifted", 0, hourLabels())
            t.up(0)
            d.settle(900)
            d.log("after the finger: day closed ${dayClosed()}, editing ${editing()}, t2 at ${row("t2")!!.minuteOfDay}")
            assertFalse("R111: the finger from before the back opens no edit", editing())
        } finally {
            t.upAll()
        }
        assertEquals(count0, live().size)
        assertEquals("the time unchanged", 14 * 60 + 5, row("t2")!!.minuteOfDay)
    }
}
