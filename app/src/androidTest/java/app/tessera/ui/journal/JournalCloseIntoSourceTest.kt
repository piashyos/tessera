package app.tessera.ui.journal

import android.graphics.Rect
import app.tessera.core.preferences.JournalViewMode
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

@HiltAndroidTest
class JournalCloseIntoSourceTest : JournalAppHarness() {

    private class Sample(val ms: Long, val container: Rect?, val copy: Rect?)

    private class Round(val name: String, val source: Rect, val held: Rect?, val heldContainer: Rect?, val samples: List<Sample>)

    @Before
    fun scene() {
        theme(ThemeMode.LIGHT, ThemePalette.WARM, grain = true, gradient = true, motion = false)
        language("ru")
        clockAt()
        seedMock()
    }

    private val rounds = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("rounds")?.toIntOrNull() ?: 3

    private fun copy(): Rect? = d.byTag(JournalTags.SourceCopy).firstOrNull()?.bounds

    private fun pullAndRelease(name: String, source: Rect, fraction: Float): Round {
        val h = header()
        val t = Touch(d)
        val x = h.bounds.centerX() + d.dp(30f)
        val y = headerGripY()
        t.down(0, x, y)
        t.slide(0, x, y + (d.screenHeight() * fraction).toInt(), steps = 40, frameMs = 16)
        Thread.sleep(300)
        val held = copy()
        val heldContainer = container()?.bounds
        val start = System.currentTimeMillis()
        t.upAll()
        val samples = mutableListOf<Sample>()
        while (System.currentTimeMillis() - start < slow(4_000)) {
            val c = container()?.bounds
            samples += Sample(System.currentTimeMillis() - start, c, copy())
            if (c == null) break
        }
        d.log("$name: source $source, held container $heldContainer, held copy $held")
        samples.forEach { d.log("$name: +${it.ms} ms container ${it.container} copy ${it.copy}") }
        d.awaitTrue("$name: closed", slow(8_000)) { dayClosed() }
        d.settle(600)
        return Round(name, source, held, heldContainer, samples)
    }

    private fun verdict(r: Round): List<String> {
        val tol = d.dp(2f)
        val problems = mutableListOf<String>()
        val held = r.held
        if (held == null || abs(held.width() - r.source.width()) > tol || abs(held.height() - r.source.height()) > tol) {
            problems += "${r.name}: while the finger holds, the copy of the source is ${held?.toShortString()}, the source is ${r.source.toShortString()}"
        }
        val heldTop = r.heldContainer?.top
        val lowest = r.samples.mapNotNull { it.container?.top }.maxOrNull()
        if (heldTop != null && lowest != null && r.source.top < heldTop && lowest > heldTop + d.dp(8f)) {
            problems += "${r.name}: after the release the day slides down from top $heldTop to $lowest instead of going up to the source at ${r.source.top}"
        }
        val shown = r.samples.mapNotNull { it.container }
        val nearest = shown.minOfOrNull { abs(it.top - r.source.top) + abs(it.height() - r.source.height()) }
        if (shown.size < DenseSamples) {
            d.log("${r.name}: ${shown.size} samples of the closing day, too few to judge where it lands")
        } else if (nearest == null || nearest > d.dp(48f)) {
            problems += "${r.name}: the day never comes near the source ${r.source.toShortString()}, nearest ${nearest ?: "none"} px of ${r.samples.size} samples"
        }
        return problems
    }

    @Test
    fun aPullClosesTheDayIntoTheCardOfTheFeed() {
        openJournal()
        val problems = mutableListOf<String>()
        repeat(rounds) { i ->
            val source = feedCard(today)!!.bounds
            record("probe_close_card_$i")
            openDay(today)
            val r = pullAndRelease("R20 card #$i", source, 0.30f)
            stopRecording()
            problems += verdict(r)
        }
        problems.forEach { d.log(it) }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun aPullClosesTheDayIntoItsCellOfTheCalendar() {
        runBlocking { prefs.setJournalViewMode(JournalViewMode.Calendar) }
        openJournal()
        val day = today.minusDays(1)
        val problems = mutableListOf<String>()
        repeat(rounds) { i ->
            val source = calendarCell(day)!!.bounds
            record("probe_close_cell_$i")
            openCell(day)
            val r = pullAndRelease("R20 cell #$i", source, 0.30f)
            stopRecording()
            problems += verdict(r)
        }
        problems.forEach { d.log(it) }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    private companion object {
        const val DenseSamples = 5
    }
}
