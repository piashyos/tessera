package app.tessera.ui.journal

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import app.tessera.core.ui.theme.TesseraMotion
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val DismissDragFraction = 0.25f
private const val BackDragFraction = 0.35f
private const val DismissGoneAt = 0.98f
private const val SourceGraceFrames = 4
private const val MaxHeldTapMillis = 10_000L

@Stable
internal class JournalDayLayerState(
    initialDay: LocalDate?,
    private val scope: CoroutineScope,
) {
    var openDay by mutableStateOf(initialDay)
        private set
    var hasInnerLayers by mutableStateOf(false)
    var progress by mutableFloatStateOf(if (initialDay != null) 1f else 0f)
        private set
    var dragY by mutableFloatStateOf(0f)
        private set
    var dismiss by mutableFloatStateOf(0f)
        private set
    var screen by mutableStateOf(Size.Zero)
    var density by mutableFloatStateOf(1f)
    var closing by mutableStateOf(false)
        private set
    var dragging by mutableStateOf(false)
        private set
    var closeFrom by mutableFloatStateOf(1f)
        private set
    var root: LayoutCoordinates? = null
    var feedDates: Set<LocalDate>? = null
    var firstSourceDown: Long = Long.MIN_VALUE
        private set
    var firstSourceUp: Long = Long.MIN_VALUE
        private set

    val behind: Float
        get() = behindFraction(progress, dragY, screen.height) * (1f - dismiss)

    private val sourceCoordinates = mutableStateMapOf<LocalDate, LayoutCoordinates>()
    private val lastSourceRects = HashMap<LocalDate, Rect>()
    private var motionJob: Job? = null
    private var dragJob: Job? = null

    fun registerSource(date: LocalDate, coordinates: LayoutCoordinates) {
        sourceCoordinates[date] = coordinates
    }

    fun unregisterSource(date: LocalDate, coordinates: LayoutCoordinates?) {
        if (coordinates == null || sourceCoordinates[date] === coordinates) {
            sourceCoordinates.remove(date)
            if (!closing) lastSourceRects.remove(date)
        }
    }

    fun sourceRect(date: LocalDate): Rect? {
        if (feedDates?.contains(date) == false) return null
        val rootCoordinates = root?.takeIf { it.isAttached }
        val coordinates = sourceCoordinates[date]?.takeIf { it.isAttached }
        if (rootCoordinates == null || coordinates == null) return if (closing) lastSourceRects[date] else null
        return rootCoordinates.localBoundingBoxOf(coordinates, clipBounds = false).also { lastSourceRects[date] = it }
    }

    fun hasSource(date: LocalDate): Boolean = sourceRect(date) != null

    fun copyAlpha(): Float = sourceCopyAlpha(progress.coerceIn(0f, 1f), closing, closeFrom)

    fun recordSourceDown(uptimeMillis: Long) {
        firstSourceDown = uptimeMillis
        firstSourceUp = Long.MIN_VALUE
    }

    fun recordSourceUp(uptimeMillis: Long) {
        firstSourceUp = uptimeMillis
    }

    fun blocksDown(uptimeMillis: Long, windowMillis: Long): Boolean {
        if (firstSourceDown == Long.MIN_VALUE || uptimeMillis < firstSourceDown) return false
        if (firstSourceUp == Long.MIN_VALUE) return uptimeMillis < firstSourceDown + MaxHeldTapMillis
        return uptimeMillis < firstSourceUp + windowMillis
    }

    fun open(day: LocalDate) {
        if (openDay != null) return
        lastSourceRects.clear()
        dragY = 0f
        dismiss = 0f
        progress = 0f
        closing = false
        openDay = day
        motionJob = scope.launch { animateProgress(1f, openSpring = true) }
    }

    fun select(day: LocalDate) {
        if (openDay != null) openDay = day
    }

    fun close() {
        val day = openDay ?: return
        if (closing) return
        closeFrom = progress
        closing = true
        dragJob?.cancel()
        motionJob?.cancel()
        motionJob = scope.launch {
            if (hasSource(day) || awaitSource(day)) {
                animateProgress(0f, openSpring = false)
            } else {
                coroutineScope {
                    val fade = launch { animateDismiss() }
                    val drag = launch { animateDrag(maxOf(dragY, screen.height * DismissDragFraction), smooth = true) }
                    snapshotFlow { dismiss }.first { it >= DismissGoneAt }
                    fade.cancel()
                    drag.cancel()
                }
            }
            finishClose()
        }
    }

    private suspend fun awaitSource(day: LocalDate): Boolean {
        repeat(SourceGraceFrames) {
            if (hasSource(day)) return true
            withFrameNanos { }
        }
        return hasSource(day)
    }

    private fun finishClose() {
        lastSourceRects.clear()
        firstSourceDown = Long.MIN_VALUE
        firstSourceUp = Long.MIN_VALUE
        closeFrom = 1f
        openDay = null
        dragging = false
        hasInnerLayers = false
        progress = 0f
        dragY = 0f
        dismiss = 0f
        closing = false
    }

    fun onDragStart() {
        if (closing) return
        dragging = true
        dragJob?.cancel()
    }

    fun dragBy(delta: Float) {
        if (closing || openDay == null) return
        dragY = (dragY + delta).coerceAtLeast(0f)
    }

    fun onDragEnd(velocityY: Float) {
        dragging = false
        if (closing || openDay == null) return
        if (shouldCloseOnRelease(dragY, velocityY, screen.height, density)) close() else springBack()
    }

    fun onDragCancel() {
        dragging = false
        if (closing || openDay == null) return
        springBack()
    }

    fun onBackProgress(fraction: Float) {
        if (closing || openDay == null) return
        dragJob?.cancel()
        dragY = fraction.coerceIn(0f, 1f) * screen.height * BackDragFraction
    }

    fun onBackCancelled() = springBack()

    private fun springBack() {
        dragJob?.cancel()
        dragJob = scope.launch { animateDrag(0f, smooth = false) }
    }

    private suspend fun animateProgress(target: Float, openSpring: Boolean) {
        animate(
            initialValue = progress,
            targetValue = target,
            initialVelocity = 0f,
            animationSpec = if (openSpring) TesseraMotion.smoothSpring() else TesseraMotion.snappySpring(),
        ) { value, _ -> progress = value }
    }

    private suspend fun animateDrag(target: Float, smooth: Boolean) {
        animate(
            initialValue = dragY,
            targetValue = target,
            initialVelocity = 0f,
            animationSpec = if (smooth) TesseraMotion.smoothSpring() else TesseraMotion.snappySpring(),
        ) { value, _ -> dragY = value.coerceAtLeast(0f) }
    }

    private suspend fun animateDismiss() {
        animate(initialValue = dismiss, targetValue = 1f, animationSpec = TesseraMotion.smoothSpring()) { value, _ -> dismiss = value }
    }
}

@Composable
internal fun rememberJournalDayLayerState(): JournalDayLayerState {
    val scope = rememberCoroutineScope()
    var savedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val layer = remember { JournalDayLayerState(savedDay?.let(LocalDate::ofEpochDay), scope) }
    LaunchedEffect(layer) { snapshotFlow { layer.openDay }.collect { savedDay = it?.toEpochDay() } }
    return layer
}
