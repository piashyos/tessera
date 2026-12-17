package app.tessera.ui.journal

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.util.lerp
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.domain.model.JournalEntryId
import java.time.LocalDate
import kotlin.math.abs

private const val FoldMinExpansion = 0.05f

internal class TimelineAnchor(val id: JournalEntryId, val rootY: Float)

internal class OffsetPlan(
    val pFrom: Float,
    val oFrom: Float,
    val pTo: Float,
    val holdId: JournalEntryId?,
    val holdRootY: Float,
    val fixed: Float?,
) {
    fun target(geometry: TimelineGeometry, rootTop: Float): Float {
        val max = geometry.maxOffset(pTo)
        fixed?.let { return it.coerceIn(0f, max) }
        val index = holdId?.let { geometry.indexOf(it) } ?: -1
        if (index < 0) return oFrom.coerceIn(0f, max)
        return (geometry.yOf(index, pTo) - (holdRootY - rootTop)).coerceIn(0f, max)
    }

    fun at(geometry: TimelineGeometry, p: Float, rootTop: Float): Float {
        val span = pTo - pFrom
        val s = if (abs(span) < 1e-4f) 1f else ((p - pFrom) / span).coerceIn(0f, 1f)
        return lerp(oFrom, target(geometry, rootTop), s)
    }
}

internal class TimelineFrame(val offset: Float, val p: Float, val geometry: TimelineGeometry?)

@Stable
internal class JournalTimelineState(initialOffset: Float = 0f, restored: Boolean = false) {
    val expansion = Animatable(0f)
    var cardsLeaving by mutableStateOf(false)

    var scrollOffset by mutableFloatStateOf(initialOffset)
        internal set

    internal var anchor by mutableStateOf<TimelineAnchor?>(null)
    internal var plan by mutableStateOf<OffsetPlan?>(null)
    internal var frame by mutableStateOf(TimelineFrame(initialOffset, 0f, null))
    internal var dragDy by mutableFloatStateOf(0f)
    internal var fingerInCard: Float = 0f
    internal var freeze by mutableStateOf<RulerFreeze?>(null)
    internal var occupiedHours: Set<Int> = emptySet()
    internal var mover: JournalMoveController? = null

    internal var initialScrollDone: Boolean = restored
    internal var lastOffset: Float = initialOffset
    internal var lastMax: Float = 0f
    internal var lastGeometry: TimelineGeometry? = null
    internal var lastSlotTop: Float = 0f
    internal var bodyRootTop: Float = 0f
    internal val lastRootTop: Float get() = bodyRootTop + lastSlotTop
    internal var savedOffset: Float = initialOffset

    val scrollableState = ScrollableState { delta -> consumeScroll(delta) }

    var revealId by mutableStateOf<JournalEntryId?>(null)

    val expanded: Float get() = expansion.value

    val offsetPx: Float get() = lastOffset

    val maxOffsetPx: Float get() = lastMax

    val held: Boolean get() = anchor != null || plan != null

    internal fun resolveOffset(geometry: TimelineGeometry, p: Float, rootTop: Float): Float {
        anchor?.let { a ->
            val index = geometry.indexOf(a.id)
            if (index >= 0) return geometry.yOf(index, p) - (a.rootY - rootTop)
        }
        plan?.let { return it.at(geometry, p, rootTop) }
        return scrollOffset.coerceIn(0f, geometry.maxOffset(p))
    }

    fun anchorAt(id: JournalEntryId, rootY: Float? = null): Boolean {
        val geometry = lastGeometry ?: return false
        val index = geometry.indexOf(id)
        if (index < 0) return false
        savedOffset = if (held) savedOffset else lastOffset
        plan = null
        anchor = TimelineAnchor(id, rootY ?: (lastRootTop + geometry.yOf(index, expansion.value) - lastOffset))
        return true
    }

    fun rootYOf(id: JournalEntryId): Float? {
        val geometry = lastGeometry ?: return null
        val index = geometry.indexOf(id)
        if (index < 0) return null
        return lastRootTop + geometry.yOf(index, expansion.value) - lastOffset
    }

    suspend fun collapseReleased(cancelled: Boolean = false, holdRootY: Float? = null) {
        val a = anchor
        val mine = OffsetPlan(
            pFrom = expansion.value,
            oFrom = lastOffset,
            pTo = 0f,
            holdId = if (cancelled && holdRootY == null) null else a?.id,
            holdRootY = holdRootY ?: a?.rootY ?: 0f,
            fixed = when {
                cancelled && holdRootY == null -> savedOffset
                a == null -> lastOffset
                else -> null
            },
        )
        plan = mine
        anchor = null
        expansion.animateTo(0f, TesseraMotion.smoothSpring())
        if (plan === mine) {
            lastGeometry?.let { scrollOffset = mine.target(it, lastRootTop) }
            plan = null
            freeze = null
        }
    }

    internal fun targetStep(): Int? {
        val held = anchor ?: return null
        val geometry = lastGeometry ?: return null
        val index = geometry.indexOf(held.id)
        if (index < 0) return null
        return geometry.stepAt(geometry.yOf(index, 1f) + dragDy)
    }

    internal fun fingerY(): Float? {
        val held = anchor ?: return null
        return held.rootY - lastRootTop + dragDy + fingerInCard
    }

    internal fun autoScroll(delta: Float): Float {
        val held = anchor ?: return 0f
        if (expansion.value < 1f) return 0f
        val applied = (lastOffset + delta).coerceIn(0f, lastMax) - lastOffset
        if (applied == 0f) return 0f
        anchor = TimelineAnchor(held.id, held.rootY - applied)
        dragDy += applied
        return applied
    }

    internal fun foldDrag() {
        val held = anchor ?: return
        val geometry = lastGeometry ?: return
        val p = expansion.value
        val usable = p > FoldMinExpansion
        freeze = geometry.captureRuler(occupiedHours, held.id, if (usable) dragDy / p else 0f)
        anchor = TimelineAnchor(held.id, held.rootY + if (usable) dragDy else 0f)
        dragDy = 0f
    }

    internal fun rearmSlotBank(hiddenHeight: Float) {
        slotBank = -hiddenHeight
    }

    suspend fun jumpTo(p: Float) {
        expansion.snapTo(p.coerceIn(0f, 1f))
    }

    private var slotBank = 0f

    internal fun compensateSlot(delta: Float, max: Float) {
        if (delta == 0f) return
        val change = if (delta < 0f) {
            maxOf(delta, -scrollOffset)
        } else {
            minOf(delta, -slotBank).coerceAtLeast(0f)
        }
        if (change == 0f) return
        slotBank += change
        scrollOffset = (scrollOffset + change).coerceIn(0f, max)
    }

    internal fun contentTopOf(id: JournalEntryId): Float? {
        val geometry = lastGeometry ?: return null
        val index = geometry.indexOf(id)
        if (index < 0) return null
        return geometry.yOf(index, expansion.value)
    }

    internal fun revealDelta(id: JournalEntryId, topInCard: Float, bottomInCard: Float, margin: Float): Float {
        val geometry = lastGeometry ?: return 0f
        val index = geometry.indexOf(id)
        if (index < 0) return 0f
        val cardTop = geometry.yOf(index, expansion.value) - lastOffset
        val top = cardTop + topInCard
        val bottom = cardTop + bottomInCard + margin
        return when {
            bottom > geometry.viewport -> (bottom - geometry.viewport).coerceAtMost(top)
            top < 0f -> top
            else -> 0f
        }
    }

    internal fun reveal(id: JournalEntryId, topInCard: Float, bottomInCard: Float, margin: Float) {
        val delta = revealDelta(id, topInCard, bottomInCard, margin)
        if (delta != 0f) consumeScroll(delta)
    }

    internal fun consumeScroll(delta: Float): Float {
        if (held) return 0f
        val before = lastOffset
        val next = (before + delta).coerceIn(0f, lastMax)
        scrollOffset = next
        return next - before
    }

    companion object {
        val Saver: Saver<JournalTimelineState, Float> = Saver(
            save = { state -> if (state.held) state.savedOffset else state.lastOffset },
            restore = { offset -> JournalTimelineState(offset, restored = true) },
        )
    }
}

@Composable
internal fun rememberJournalTimelineState(date: LocalDate): JournalTimelineState =
    rememberSaveable(date, saver = JournalTimelineState.Saver) {
        JournalTimelineState()
    }
