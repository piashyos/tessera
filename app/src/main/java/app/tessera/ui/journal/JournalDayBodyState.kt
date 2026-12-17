package app.tessera.ui.journal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraMotion

internal enum class JournalMonthAnchor { Collapsed, Expanded }

private const val SettleHalfway = 0.5f
private const val SettleVelocityDpPerSecond = 1000f

@Stable
internal class JournalDayBodyState(
    expanded: Boolean,
    density: Density,
) {
    val reveal = Animatable(1f)

    var moving by mutableStateOf(false)

    val anchored = AnchoredDraggableState(
        if (expanded) JournalMonthAnchor.Expanded else JournalMonthAnchor.Collapsed,
        { distance: Float -> distance * SettleHalfway },
        { with(density) { SettleVelocityDpPerSecond.dp.toPx() } },
        TesseraMotion.smoothSpring<Float>(),
        exponentialDecay<Float>(),
    )

    var distancePx by mutableFloatStateOf(0f)
        private set
    var collapsedHeightPx by mutableFloatStateOf(0f)
        private set

    val stripReveal: Float get() = reveal.value

    val monthTargetExpanded: Boolean get() = anchored.targetValue == JournalMonthAnchor.Expanded

    val monthFraction: Float get() = fractionFor(distancePx)

    val monthOpen: Boolean get() = monthTargetExpanded || monthFraction > 0f

    val monthHidesCreate: Boolean get() = monthTargetExpanded || (monthFraction > 0f && !anchored.isAnimationRunning)

    fun fractionFor(distance: Float): Float {
        val offset = anchored.offset
        return if (offset.isNaN() || distance <= 0f) {
            if (monthTargetExpanded) 1f else 0f
        } else {
            (offset / distance).coerceIn(0f, 1f)
        }
    }

    fun report(distance: Float, collapsedHeight: Float) {
        if (distancePx != distance) distancePx = distance
        if (collapsedHeightPx != collapsedHeight) collapsedHeightPx = collapsedHeight
    }

    suspend fun expandMonth() {
        if (distancePx > 0f) anchored.animateTo(JournalMonthAnchor.Expanded, TesseraMotion.smoothSpring<Float>())
    }

    suspend fun collapseMonth() {
        if (distancePx > 0f) anchored.animateTo(JournalMonthAnchor.Collapsed, TesseraMotion.smoothSpring<Float>())
    }

    suspend fun toggleMonth() {
        if (monthTargetExpanded) collapseMonth() else expandMonth()
    }

    suspend fun animateStripReveal(target: Float) {
        reveal.animateTo(target.coerceIn(0f, 1f), TesseraMotion.smoothSpring<Float>())
    }

    suspend fun snapStripReveal(target: Float) {
        reveal.snapTo(target.coerceIn(0f, 1f))
    }

    internal fun anchorsFor(distance: Float): DraggableAnchors<JournalMonthAnchor> = DraggableAnchors {
        JournalMonthAnchor.Collapsed at 0f
        JournalMonthAnchor.Expanded at distance
    }

    fun updateAnchors(distance: Float) {
        if (distance > 0f) anchored.updateAnchors(anchorsFor(distance), anchored.targetValue)
    }
}

@Composable
internal fun rememberJournalDayBodyState(
    initialExpanded: Boolean = false,
    onExpandedChange: (Boolean) -> Unit = {},
): JournalDayBodyState {
    val density = LocalDensity.current
    val currentOnExpandedChange by rememberUpdatedState(onExpandedChange)
    val state = remember { JournalDayBodyState(initialExpanded, density) }
    LaunchedEffect(state) {
        snapshotFlow { state.monthTargetExpanded }.collect { currentOnExpandedChange(it) }
    }
    return state
}
