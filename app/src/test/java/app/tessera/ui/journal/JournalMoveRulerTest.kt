package app.tessera.ui.journal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.tessera.domain.model.JournalEntryId
import java.time.LocalDate
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val RulerLines = listOf(
    jline(0, minutes(13, 20), "Созвон с командой: план на неделю и разбор задач"),
    jline(1, minutes(14, 5), "Пишу спеку журнала"),
    jline(2, minutes(15, 30), "Кофе"),
)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h812dp-port-xxhdpi")
class JournalMoveRulerTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { MoveHost(rule) }
    private val ids = listOf("e0", "e1", "e2").map(::JournalEntryId)

    private fun lift() {
        host.show(RulerLines)
        host.press(ids[0])
        host.framesUntil(100) { host.mover.active }
    }

    private fun labelInk(): Int {
        val view = rule.activity.window.decorView
        var bitmap: Bitmap? = null
        rule.runOnUiThread {
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap!!))
        }
        val image = bitmap!!
        val occupied = ids.flatMap { listOfNotNull(host.tag(JournalTimelineTags.card(it)), host.tag(JournalTimelineTags.time(it))) } +
            listOfNotNull(host.tag(JournalTimelineTags.NowRow), host.tag(JournalTimelineTags.NowPlate), host.tag(JournalTimelineTags.MovePlate), host.tag(JournalTimelineTags.MoveMark))
        var best = 0
        for (hour in 0 until 24) {
            val area = host.tag(JournalTimelineTags.hour(hour)) ?: continue
            if (area.top < 0f || area.bottom > image.height - 2 || area.left < 0f || area.right > image.width - 2 || area.height < 4f) continue
            val clear = occupied.none { it.top < area.bottom && it.bottom > area.top }
            if (!clear) continue
            val background = image.getPixel(area.left.toInt() + 1, area.top.toInt() + 1)
            for (y in area.top.toInt() until area.bottom.toInt()) for (x in area.left.toInt() until area.right.toInt()) {
                val c = image.getPixel(x, y)
                val d = maxOf(abs(Color.red(c) - Color.red(background)), abs(Color.green(c) - Color.green(background)), abs(Color.blue(c) - Color.blue(background)))
                if (d > best) best = d
            }
        }
        return best
    }

    @Test
    fun theHourLabelsFadeInStrictlyBetweenNothingAndFullWhileTheRulerOpens() {
        lift()
        val samples = mutableListOf<Pair<Float, Int>>()
        host.framesUntil { host.timeline.expanded >= 1f || (host.timeline.expanded > 0.05f && samples.size < 40 && run { samples += host.timeline.expanded to labelInk(); false }) }
        host.frame(40)
        val full = labelInk()
        assertTrue("full ink $full", full > 60)
        val middle = samples.filter { it.first in 0.3f..0.7f }
        assertTrue("samples $samples", middle.isNotEmpty())
        middle.forEach { (p, ink) -> assertTrue("p=$p ink=$ink full=$full", ink > 0 && ink < full) }
        val inked = samples.filter { it.second > 0 }
        assertTrue("samples $samples", inked.zipWithNext().all { (a, b) -> b.second >= a.second })
    }

    @Test
    fun theHourLabelsFadeOutStrictlyBetweenFullAndNothingWhileTheRulerCloses() {
        lift()
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        val full = labelInk()
        assertTrue("full ink $full", full > 60)
        host.release()
        val samples = mutableListOf<Pair<Float, Int>>()
        var count = 0
        while (host.mover.active && count++ < 400) {
            host.frame()
            val p = host.timeline.expanded
            if (p in 0.05f..0.95f && samples.size < 60) samples += p to labelInk()
        }
        val middle = samples.filter { it.first in 0.3f..0.7f }
        assertTrue("samples $samples", middle.isNotEmpty())
        middle.forEach { (p, ink) -> assertTrue("p=$p ink=$ink full=$full", ink > 0 && ink < full) }
    }

    @Test
    fun aFingerAtTheTopEdgeDoesNotScrollTheTimelineUntilTheRulerIsOpen() {
        lift()
        host.framesUntil { host.timeline.expanded >= 0.3f }
        host.moveFinger(-(host.timeline.fingerY()!! - 10f * host.density))
        val dragDy = host.timeline.dragDy
        var count = 0
        while (host.timeline.expanded < 1f && count++ < 300) {
            assertEquals("p=${host.timeline.expanded}", dragDy, host.timeline.dragDy, 0.01f)
            host.frame()
        }
        assertEquals(1f, host.timeline.expanded, 0f)
        host.frame(20)
        assertTrue("dragDy ${host.timeline.dragDy} from $dragDy", abs(host.timeline.dragDy - dragDy) > 20f)
    }

    @Test
    fun aCardAtTheEndOfAShortPastDayStaysAtItsHeightWhenTheRulerOpens() {
        host.date = LocalDate.of(2026, 12, 10)
        host.now = null
        val late = jline(7, minutes(23, 55), "Поздняя запись")
        host.show(listOf(late))
        val id = late.id
        val before = host.top(id)
        host.press(id)
        host.framesUntil(100) { host.mover.active }
        assertTrue(host.mover.active)
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        assertEquals(1f, host.timeline.expanded, 0f)
        assertEquals(before, host.top(id), host.density)
    }

    @Test
    fun theOtherCardsKeepTheirBoundsWhileTheFingerTravelsAfterTheExpansion() {
        lift()
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        val before = ids.drop(1).associateWith { host.tag(JournalTimelineTags.card(it)) }
        before.values.forEach { assertNotNull(it) }
        host.moveFinger(200f * host.density)
        host.frame(10)
        ids.drop(1).forEach { id -> assertEquals(id.value, before.getValue(id), host.tag(JournalTimelineTags.card(id))) }
    }

    @Test
    fun anEntryDeliveredDuringTheMoveAppearsOnlyAfterTheCollapse() {
        lift()
        host.framesUntil { host.timeline.expanded >= 1f }
        host.frame(40)
        val fresh = jline(9, minutes(18, 0), "Пришла из облака")
        host.lines = host.lines + fresh
        host.frame(30)
        assertNull(host.topOrNull(fresh.id))
        host.release()
        host.framesUntil(400) { !host.mover.active }
        host.settle()
        assertNotNull(host.topOrNull(fresh.id))
    }
}
