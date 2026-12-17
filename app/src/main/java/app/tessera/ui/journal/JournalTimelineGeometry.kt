package app.tessera.ui.journal

import androidx.compose.ui.util.lerp

internal const val JournalRulerSteps = 288
internal const val JournalStepMinutes = 5

private val NoPush = FloatArray(0)
private const val PushFullUntil = 0.5f
private const val PushMin = 0.5f

internal object JournalStartGap

internal class TimelineMetrics(
    val stackTop: Float,
    val itemGap: Float,
    val nowRowHeight: Float,
    val tailMin: Float,
    val stepHeight: Float,
    val stepPad: Float,
)

internal class TimelineItem(
    val key: Any,
    val minuteOfDay: Int,
    val height: Float,
    val presence: Float = 1f,
)

internal class TimelineGeometry(
    val keys: List<Any>,
    val stackY: FloatArray,
    val rulerY: FloatArray,
    val heights: FloatArray,
    val stackHeight: Float,
    val rulerHeight: Float,
    val stackNowY: Float,
    val rulerNowY: Float,
    val rideWeight: FloatArray,
    val rideOffset: FloatArray,
    val startWeight: Float,
    val startRide: Float,
    val weightSum: Float,
    val nowWeight: Float,
    val hintY: Float,
    val stepTops: FloatArray,
    val stackStepTops: FloatArray,
    val occupied: BooleanArray,
    val viewport: Float,
    val itemGap: Float = 0f,
    val pushY: FloatArray = NoPush,
    val pushV: FloatArray = NoPush,
    val pushCard: FloatArray = NoPush,
) {
    fun indexOf(key: Any): Int = keys.indexOf(key)

    fun shiftAt(y: Float): Float {
        val count = pushY.size
        if (count == 0 || y <= pushY[0]) return 0f
        for (k in 1 until count) {
            if (y <= pushY[k]) {
                val span = pushY[k] - pushY[k - 1]
                return if (span <= 0f) pushV[k] else lerp(pushV[k - 1], pushV[k], (y - pushY[k - 1]) / span)
            }
        }
        return pushV[count - 1]
    }

    fun separationAt(push: Float, p: Float): Float {
        if (push <= 0f) return 0f
        val rise = p * push
        if (p <= PushFullUntil) return rise
        val peak = PushFullUntil * push
        return lerp(peak, 0f, ramp(p, PushFullUntil, 1f))
    }

    fun yOf(index: Int, p: Float): Float {
        val push = if (pushCard.isEmpty()) 0f else pushCard[index]
        return lerp(stackY[index], rulerY[index], p) + separationAt(push, p)
    }

    fun stepTop(step: Int, p: Float): Float = lerp(stackStepTops[step], stepTops[step], p) + separationAt(shiftAt(stepTops[step]), p)

    fun nowY(p: Float): Float {
        val linear = lerp(stackNowY, rulerNowY, p) + separationAt(shiftAt(rulerNowY), p)
        if (weightSum <= 0f) return linear
        var ride = startWeight * startRide
        for (index in rideWeight.indices) {
            if (rideWeight[index] > 0f) ride += rideWeight[index] * (yOf(index, p) + heights[index] + rideOffset[index])
        }
        return maxOf(linear, ride / weightSum)
    }

    fun height(p: Float): Float = lerp(stackHeight, rulerHeight, p) + separationAt(shiftAt(rulerHeight), p)

    fun maxOffset(p: Float): Float = (height(p) - viewport).coerceAtLeast(0f)

    fun stepAt(y: Float): Int {
        var low = 0
        var high = JournalRulerSteps - 1
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (stepTops[middle] <= y) low = middle else high = middle - 1
        }
        return low
    }

    fun captureRuler(occupiedHours: Set<Int>, heldKey: Any, heldShift: Float): RulerFreeze {
        val ruler = HashMap<Any, Float>(keys.size * 2)
        keys.forEachIndexed { index, key -> ruler[key] = rulerY[index] + if (key == heldKey) heldShift else 0f }
        return RulerFreeze(ruler, stepTops, occupied, rulerHeight, rulerNowY, occupiedHours)
    }

    fun frozen(freeze: RulerFreeze): TimelineGeometry {
        val frozenY = FloatArray(keys.size) { freeze.rulerY[keys[it]] ?: stackY[it] }
        val pushes = separation(frozenY)
        return TimelineGeometry(
            keys = keys,
            stackY = stackY,
            rulerY = frozenY,
            heights = heights,
            stackHeight = stackHeight,
            rulerHeight = freeze.rulerHeight,
            stackNowY = stackNowY,
            rulerNowY = freeze.rulerNowY,
            rideWeight = rideWeight,
            rideOffset = rideOffset,
            startWeight = startWeight,
            startRide = startRide,
            weightSum = weightSum,
            nowWeight = nowWeight,
            hintY = hintY,
            stepTops = freeze.stepTops,
            stackStepTops = stackStepTops,
            occupied = freeze.occupied,
            viewport = viewport,
            itemGap = itemGap,
            pushY = pushes.ys,
            pushV = pushes.vs,
            pushCard = pushes.cards,
        )
    }

    private class Separation(val ys: FloatArray, val vs: FloatArray, val cards: FloatArray)

    private fun separation(ruler: FloatArray): Separation {
        val cards = FloatArray(ruler.size)
        val points = ArrayList<Pair<Float, Float>>()
        var bottom = Float.NEGATIVE_INFINITY
        var pushing = false
        ruler.indices.forEach { index ->
            val top = maxOf(ruler[index], bottom + itemGap)
            val push = top - ruler[index]
            cards[index] = push
            if (push > PushMin) {
                if (!pushing) points += (if (index > 0) ruler[index - 1] else ruler[index]) to 0f
                points += ruler[index] to push
                pushing = true
            } else if (pushing) {
                points += ruler[index] to 0f
                pushing = false
            }
            bottom = top + heights[index]
        }
        if (points.isEmpty()) return Separation(NoPush, NoPush, cards)
        val sorted = points.sortedBy { it.first }
        val ys = ArrayList<Float>()
        val vs = ArrayList<Float>()
        sorted.forEach { (y, v) ->
            if (ys.isNotEmpty() && ys.last() == y) vs[vs.size - 1] = maxOf(vs.last(), v) else {
                ys += y
                vs += v
            }
        }
        return Separation(ys.toFloatArray(), vs.toFloatArray(), cards)
    }
}

internal class RulerFreeze(
    val rulerY: Map<Any, Float>,
    val stepTops: FloatArray,
    val occupied: BooleanArray,
    val rulerHeight: Float,
    val rulerNowY: Float,
    val occupiedHours: Set<Int>,
)

internal fun computeTimelineGeometry(
    items: List<TimelineItem>,
    gapWeights: Map<Any, Float>,
    hintHeight: Float,
    nowMinute: Int?,
    viewport: Float,
    metrics: TimelineMetrics,
): TimelineGeometry {
    val count = items.size
    val stackY = FloatArray(count)
    val keys = items.map { it.key }

    fun weight(key: Any): Float = (gapWeights[key] ?: 0f).coerceIn(0f, 1f)

    val rideWeight = FloatArray(count)
    val rideOffset = FloatArray(count)
    var weightSum = 0f
    var weightedCentre = 0f
    var y = metrics.stackTop
    val startWeight = weight(JournalStartGap)
    val startRide = metrics.stackTop
    if (startWeight > 0f) {
        weightSum += startWeight
        weightedCentre += startWeight * (y + metrics.nowRowHeight / 2f)
        y += startWeight * (metrics.nowRowHeight + metrics.itemGap)
    }
    val hintY = y
    if (hintHeight > 0f) y += hintHeight
    var lastBottom = y - metrics.itemGap
    items.forEachIndexed { index, item ->
        stackY[index] = y
        val bottom = y + item.height
        val w = weight(item.key)
        val gapHeight = w * metrics.nowRowHeight
        val itemGap = metrics.itemGap * item.presence.coerceIn(0f, 1f)
        if (w > 0f) {
            weightSum += w
            weightedCentre += w * (bottom + (itemGap + gapHeight) / 2f)
            rideWeight[index] = w
            rideOffset[index] = (itemGap + gapHeight) / 2f - metrics.nowRowHeight / 2f
        }
        lastBottom = bottom + gapHeight
        y = bottom + gapHeight + itemGap
    }
    val stackEnd = if (count == 0 && hintHeight <= 0f && startWeight <= 0f) metrics.stackTop else lastBottom
    val stackHeight = maxOf(viewport, stackEnd + metrics.tailMin)
    val stackNowY = if (weightSum > 0f) weightedCentre / weightSum - metrics.nowRowHeight / 2f else 0f

    val stackStepTops = FloatArray(JournalRulerSteps + 1)
    var passed = 0
    var passedBottom = Float.NaN
    for (step in 0..JournalRulerSteps) {
        while (passed < count && items[passed].minuteOfDay / JournalStepMinutes < step) {
            passedBottom = stackY[passed] + items[passed].height
            passed++
        }
        stackStepTops[step] = if (passedBottom.isNaN()) {
            (if (count > 0) stackY[0] else metrics.stackTop) - metrics.stepPad
        } else {
            passedBottom + metrics.stepPad
        }
    }

    val stepTops = FloatArray(JournalRulerSteps + 1)
    val occupied = BooleanArray(JournalRulerSteps)
    val rulerY = FloatArray(count)
    var cursor = 0
    stepTops[0] = viewport
    for (step in 0 until JournalRulerSteps) {
        var within = 0f
        var lastGap = 0f
        var any = false
        while (cursor < count && items[cursor].minuteOfDay / JournalStepMinutes == step) {
            rulerY[cursor] = stepTops[step] + metrics.stepPad + within
            lastGap = metrics.itemGap * items[cursor].presence.coerceIn(0f, 1f)
            within += items[cursor].height + lastGap
            any = true
            cursor++
        }
        occupied[step] = any
        val stepHeight = if (any) {
            metrics.stepPad * 2 + within - lastGap
        } else {
            metrics.stepHeight
        }
        stepTops[step + 1] = stepTops[step] + stepHeight
    }
    while (cursor < count) {
        rulerY[cursor] = stepTops[JournalRulerSteps]
        cursor++
    }
    val rulerHeight = stepTops[JournalRulerSteps] + viewport
    val rulerNowY = if (nowMinute == null) {
        0f
    } else {
        val step = (nowMinute / JournalStepMinutes).coerceIn(0, JournalRulerSteps - 1)
        val fraction = (nowMinute % JournalStepMinutes) / JournalStepMinutes.toFloat()
        stepTops[step] + fraction * (stepTops[step + 1] - stepTops[step]) - metrics.nowRowHeight / 2f
    }

    return TimelineGeometry(
        keys = keys,
        stackY = stackY,
        rulerY = rulerY,
        heights = FloatArray(count) { items[it].height },
        stackHeight = stackHeight,
        rulerHeight = rulerHeight,
        stackNowY = stackNowY,
        rulerNowY = rulerNowY,
        rideWeight = rideWeight,
        rideOffset = rideOffset,
        startWeight = startWeight,
        startRide = startRide,
        weightSum = weightSum,
        nowWeight = weightSum.coerceIn(0f, 1f),
        hintY = hintY,
        stepTops = stepTops,
        stackStepTops = stackStepTops,
        occupied = occupied,
        viewport = viewport,
        itemGap = metrics.itemGap,
    )
}

internal fun nowGapKey(entries: List<JournalLine>, nowMinute: Int?): Any? {
    if (nowMinute == null) return null
    val passed = entries.lastOrNull { it.minuteOfDay <= nowMinute }
    return passed?.id ?: JournalStartGap
}
