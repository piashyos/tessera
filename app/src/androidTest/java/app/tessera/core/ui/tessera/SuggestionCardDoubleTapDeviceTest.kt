package app.tessera.core.ui.tessera

import android.graphics.Rect
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SuggestionCardDoubleTapDeviceTest : SuggestionCardDeviceTest() {
    @Test
    fun n3_shieldOfATapDuringTheEnterLiesOnTheFinalCard() {
        openSheet()
        focusField()
        d.typeKeys("b")
        val final = awaitCardStill("Н3: calibration «b»")
        val target = d.suggestionRows().maxByOrNull { it.second.bottom } ?: error("no rows on «b»")
        d.pressDelete()
        awaitCardGone("Н3: «b» erased")
        d.settle(600)
        val sampler = CardSampler(d).start()
        d.pressKey("\"b\"") { it.equals("b", ignoreCase = true) }
        val until = SystemClock.uptimeMillis() + 5_000
        var appeared: CardFrame? = null
        while (appeared == null && SystemClock.uptimeMillis() < until) {
            appeared = sampler.frames.firstOrNull { it.card != null }
            if (appeared == null) Thread.sleep(2)
        }
        val tapAt = SystemClock.uptimeMillis()
        d.tapAt(target.second.centerX(), target.second.centerY())
        Thread.sleep(1_500)
        val frames = sampler.stop()
        val atTap = frames.lastOrNull { it.at <= tapAt }
        val shield = frames.firstNotNullOfOrNull { it.shield }
        suggestFact(
            name,
            "Н3: final=$final target=$target appeared=$appeared tapAt=$tapAt (+${appeared?.let { tapAt - it.at }} ms) atTap=$atTap " +
                "shield=$shield shieldFrames=${frames.count { it.shield != null }} ${frames.gapsSummary()} ${state()}",
        )
        assertNotNull("Н3: the card did not appear after «b» | ${state()}", appeared)
        assertTrue(
            "Н3: precondition — the tap lands during the enter (scale < 1, ≤ 240 ms after the card appeared): atTap=$atTap, " +
                "+${tapAt - appeared!!.at} ms",
            atTap?.card != null && atTap.scaleY < 0.99f && tapAt - appeared.at <= 240,
        )
        assertNotNull("Н3: no shield after the tap on a row | ${state()}", shield)
        val tolerance = d.dp(2f)
        val off = listOf(shield!!.left - final.left, shield.top - final.top, shield.right - final.right, shield.bottom - final.bottom)
        assertTrue("Н3: the shield $shield is off the final card $final by $off px (tolerance $tolerance)", off.all { abs(it) <= tolerance })
        assertTrue("Н3: the tap picked a row: field='${d.fieldText()}'", d.fieldText() in f.onB.map { it.email })
    }

    @Test
    fun r23a_doubleTapOnARowOverCarolsBadge_100ms() = doubleTapOverCarol(100)

    @Test
    fun r23a_doubleTapOnARowOverCarolsBadge_280ms() = doubleTapOverCarol(280)

    @Test
    fun r23b_doubleTapOnARowAboveTheSheet_100ms() = doubleTapAboveTheSheet(100)

    @Test
    fun r23b_doubleTapOnARowAboveTheSheet_280ms() = doubleTapAboveTheSheet(280)

    @Test
    fun r23c_secondTapAfter400msOpensCarolsMenu() {
        val (uid, tap) = doubleTapOnCarolsBadgeRow(400)
        assertEquals("R23(c): the field holds the row's email | ${state()}", f.emailOf(uid), d.fieldText())
        assertEquals("R23(c): the second tap opens Carol's menu | ${state()}", "carol", awaitMenuOwner("R23(c)"))
        assertTrue("R23(c): the sheet stays open", sheetOpen())
        suggestFact(name, "R23(c): $tap ${state()}")
    }

    private fun doubleTapOverCarol(intervalMs: Long) {
        val (uid, tap) = doubleTapOnCarolsBadgeRow(intervalMs)
        assertEquals("R23(a): one email in the field | ${state()}", f.emailOf(uid), d.fieldText())
        assertNull("R23(a): no menu opens | ${state()}", openMenuOwner())
        assertTrue("R23(a): the sheet stays open | ${state()}", sheetOpen())
        assertCountersUntouched("R23(a)")
        suggestFact(name, "R23(a) $intervalMs: $tap ${state()}")
    }

    private fun doubleTapOnCarolsBadgeRow(intervalMs: Long): Pair<String, DoubleTap> {
        openSheet()
        focusField()
        d.typeKeys("b")
        val card = awaitCardStill("R23(a): «b»")
        val carol = badge(f.carol.uid.value)
        val rows = d.suggestionRows()
        val hit = rows.firstNotNullOfOrNull { (uid, r) -> Rect(r).takeIf { it.intersect(carol) }?.let { uid to it } }
        if (hit == null) {
            fail("R23(a): precondition — no point inside both a row and Carol's badge: card=$card badge=$carol rows=$rows")
            error("unreachable")
        }
        return hit.first to tapTwice(hit.second.centerX(), hit.second.centerY(), intervalMs)
    }

    private fun doubleTapAboveTheSheet(intervalMs: Long) {
        openSheet(oneMember = true)
        focusField()
        d.typeKeys("b")
        val card = awaitCardStill("R23(b): «b»")
        val sheet = sheetTop()
        val top = d.suggestionRows().minByOrNull { it.second.top } ?: error("no rows")
        if (top.second.top >= sheet - d.dp(8f)) {
            fail("R23(b): precondition — the top row ${top.second} is not above the sheet top $sheet (by pixels ${sheetTopByPixels()}); card $card")
        }
        val y = (top.second.top + min(top.second.bottom, sheet - d.dp(4f))) / 2
        val tap = tapTwice(top.second.centerX(), y, intervalMs)
        assertEquals("R23(b): one email in the field | ${state()}", f.emailOf(top.first), d.fieldText())
        assertTrue("R23(b): the sheet stays open | ${state()}", sheetOpen())
        assertCountersUntouched("R23(b)")
        suggestFact(name, "R23(b) $intervalMs: sheetTop=$sheet top row=$top $tap ${state()}")
    }

    private fun tapTwice(x: Int, y: Int, intervalMs: Long): DoubleTap {
        val sampler = CardSampler(d).start()
        val tap = d.doubleTap(x, y, intervalMs)
        d.settle(1_500)
        val frames = sampler.stop()
        val shieldFrames = frames.filter { it.shield != null }
        suggestFact(
            name,
            "double tap $tap; shield ${shieldFrames.firstOrNull()?.at?.minus(tap.firstDownAt)}..${shieldFrames.lastOrNull()?.at?.minus(tap.firstDownAt)} ms " +
                "after the first down; card last seen ${frames.lastOrNull { it.card != null }?.at?.minus(tap.firstDownAt)} ms; ${frames.gapsSummary()}",
        )
        requireInterval(tap)
        return tap
    }
}
