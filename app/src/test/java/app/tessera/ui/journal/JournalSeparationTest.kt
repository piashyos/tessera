package app.tessera.ui.journal

import androidx.compose.ui.util.lerp
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val Px = 3f
private const val Tolerance = 2f * Px
private const val Grid = 0.02f

private val Metrics = TimelineMetrics(
    stackTop = 24f * Px,
    itemGap = 12f * Px,
    nowRowHeight = 24f * Px,
    tailMin = 120f * Px,
    stepHeight = 12f * Px,
    stepPad = 6f * Px,
)

private fun items(first: Int, second: Int = minutes(14, 5)): List<TimelineItem> {
    val a = TimelineItem("a", first, 69f * Px)
    val b = TimelineItem("b", second, 46f * Px)
    val c = TimelineItem("c", minutes(15, 30), 46f * Px)
    return if (first > second) listOf(b, a, c) else listOf(a, b, c)
}

private fun landing(step: Int): TimelineGeometry {
    val origin = computeTimelineGeometry(items(minutes(13, 20)), mapOf("b" to 1f), 0f, minutes(14, 7), 700f * Px, Metrics)
    val shift = origin.stepTops[step] + Metrics.stepPad - origin.rulerY[0]
    val freeze = origin.captureRuler(emptySet(), "a", shift)
    val nowKey = if (step * JournalStepMinutes > minutes(14, 5)) "a" else "b"
    val moved = computeTimelineGeometry(items(step * JournalStepMinutes), mapOf(nowKey to 1f), 0f, minutes(14, 7), 700f * Px, Metrics)
    return moved.frozen(freeze)
}

class JournalSeparationTest {
    private val drops = listOf(161, 165, 169)

    private fun forEachDrop(check: (Int, TimelineGeometry) -> Unit) = drops.forEach { check(it, landing(it)) }

    @Test
    fun theReleaseFramePutsEveryCardWhereTheFrozenRulerHasIt() = forEachDrop { step, geometry ->
        geometry.keys.indices.forEach { index ->
            assertEquals("step $step card $index", geometry.rulerY[index], geometry.yOf(index, 1f), 0.001f)
        }
    }

    @Test
    fun theStackIsUntouchedAtZero() = forEachDrop { step, geometry ->
        geometry.keys.indices.forEach { index ->
            assertEquals("step $step card $index", geometry.stackY[index], geometry.yOf(index, 0f), 0.001f)
        }
        assertEquals(geometry.stackNowY, geometry.nowY(0f), 0.001f)
    }

    @Test
    fun noCardsTouchAndTheNowRowCrossesNoCardUpToTheMiddle() = forEachDrop { step, geometry ->
        var p = 0f
        while (p <= 0.5f + 1e-4f) {
            geometry.keys.indices.zipWithNext().forEach { (upper, lower) ->
                val bottom = geometry.yOf(upper, p) + geometry.heights[upper]
                assertTrue("step $step p=$p: $bottom > ${geometry.yOf(lower, p)}", bottom <= geometry.yOf(lower, p) + 0.01f)
            }
            val row = geometry.nowY(p)
            geometry.keys.indices.forEach { index ->
                val top = geometry.yOf(index, p)
                val bottom = top + geometry.heights[index]
                val crosses = row < bottom - 0.01f && row + Metrics.nowRowHeight > top + 0.01f
                assertTrue("step $step p=$p: row $row crosses card $index $top..$bottom", !crosses)
            }
            p += Grid
        }
    }

    @Test
    fun theCardsAndTheNowRowMoveNoMoreThanWithoutTheSeparationPlusTheTolerance() = forEachDrop { step, geometry ->
        var p = 0f
        while (p < 1f - 1e-4f) {
            val next = minOf(1f, p + Grid)
            var cardsMax = 0f
            geometry.keys.indices.forEach { index ->
                val plain = abs(lerp(geometry.stackY[index], geometry.rulerY[index], next) - lerp(geometry.stackY[index], geometry.rulerY[index], p))
                val real = abs(geometry.yOf(index, next) - geometry.yOf(index, p))
                cardsMax = maxOf(cardsMax, real)
                assertTrue("step $step card $index p=$p: moved $real, plain $plain", real <= plain + Tolerance)
            }
            val rowPlain = abs(lerp(geometry.stackNowY, geometry.rulerNowY, next) - lerp(geometry.stackNowY, geometry.rulerNowY, p))
            val rowReal = abs(geometry.nowY(next) - geometry.nowY(p))
            assertTrue("step $step now row p=$p: moved $rowReal, plain $rowPlain, cards $cardsMax", rowReal <= maxOf(rowPlain, cardsMax) + Tolerance)
            p = next
        }
    }

    @Test
    fun theGapBetweenNeighboursStaysAtTheItemGapUpToTheMiddle() = forEachDrop { step, geometry ->
        var p = 0f
        while (p <= 0.5f + 1e-4f) {
            geometry.keys.indices.zipWithNext().forEach { (upper, lower) ->
                val gap = geometry.yOf(lower, p) - (geometry.yOf(upper, p) + geometry.heights[upper])
                assertTrue("step $step p=$p: gap $gap", gap >= Metrics.itemGap - 0.5f * Px)
            }
            p += Grid
        }
    }
}
