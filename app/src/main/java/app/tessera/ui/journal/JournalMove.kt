package app.tessera.ui.journal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.util.fastForEach
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.domain.model.JournalEntryId
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal enum class JournalMovePhase { Idle, Held, Releasing }

internal class PendingMove(val id: JournalEntryId, val minuteOfDay: Int, val originMinute: Int)

internal class JournalMoveHooks(
    val onStart: (JournalLine) -> Unit = {},
    val onStep: () -> Unit = {},
    val onMove: (JournalEntryId, Int) -> Unit = { _, _ -> },
    val onEnd: () -> Unit = {},
)

private const val EmptyFadeFrames = 2
private val AutoScrollEdge = 48.dp
private val AutoScrollMaxSpeed = 720.dp
private const val LastStep = JournalRulerSteps - 1
private const val LiftFullAt = 0.1f
private const val PlateGoneAt = 0.6f
private const val MinReleaseP = 0.001f

@Stable
internal class JournalMoveController(
    private val timeline: JournalTimelineState,
    private val scope: CoroutineScope,
) {
    val lift = Animatable(0f)

    var phase by mutableStateOf(JournalMovePhase.Idle)
        private set
    var heldId by mutableStateOf<JournalEntryId?>(null)
        private set
    var pending by mutableStateOf<PendingMove?>(null)
        private set
    var originMinute by mutableIntStateOf(0)
        private set
    var targetMinute by mutableIntStateOf(0)
        private set

    var hooks = JournalMoveHooks()

    private var liftFinger = 0f
    private var liftRootY = 0f
    private var originStep = 0
    private var lastStep = 0
    private var expandJob: Job? = null
    private var releaseP = 1f
    private var releaseLift = 1f

    var expandDelayMillis = 0L

    var windowEpoch = 0
        private set

    val active: Boolean get() = phase != JournalMovePhase.Idle

    fun liftOf(id: JournalEntryId): Float {
        if (heldId != id) return 0f
        val p = timeline.expansion.value
        return if (phase == JournalMovePhase.Releasing) {
            val q = (p / releaseP).coerceIn(0f, 1f)
            minOf(releaseLift, q * q * (3f - 2f * q))
        } else {
            maxOf(lift.value, ramp(p, 0f, LiftFullAt))
        }
    }

    fun plateAlphaOf(id: JournalEntryId): Float {
        if (heldId != id) return 0f
        val p = timeline.expansion.value
        return if (phase == JournalMovePhase.Releasing) {
            minOf(releaseLift, ramp((p / releaseP).coerceIn(0f, 1f), PlateGoneAt, 1f))
        } else {
            maxOf(lift.value, ramp(p, 0f, LiftFullAt))
        }
    }

    fun begin(line: JournalLine, fingerInCard: Float, epochAtDown: Int): Boolean {
        if (phase != JournalMovePhase.Idle || epochAtDown != windowEpoch) return false
        val rootY = timeline.rootYOf(line.id) ?: return false
        windowEpoch++
        heldId = line.id
        originMinute = line.minuteOfDay
        targetMinute = line.minuteOfDay
        originStep = line.minuteOfDay / JournalStepMinutes
        lastStep = originStep
        phase = JournalMovePhase.Held
        timeline.dragDy = 0f
        timeline.fingerInCard = fingerInCard
        liftFinger = rootY - timeline.lastRootTop + fingerInCard
        liftRootY = rootY
        timeline.anchorAt(line.id, rootY)
        hooks.onStart(line)
        scope.launch { lift.animateTo(1f, TesseraMotion.snappySpring()) }
        val delayBeforeExpand = expandDelayMillis
        expandDelayMillis = 0L
        expandJob = scope.launch {
            if (delayBeforeExpand > 0L) {
                repeat(EmptyFadeFrames) { withFrameNanos { } }
                snapshotFlow { timeline.cardsLeaving }.first { !it }
            }
            timeline.expansion.animateTo(1f, TesseraMotion.smoothSpring())
        }
        return true
    }

    fun drag(dy: Float) {
        if (phase == JournalMovePhase.Held) timeline.dragDy += dy
    }

    fun end() {
        if (phase != JournalMovePhase.Held) return
        val id = heldId ?: return
        val expanded = timeline.expansion.value >= 1f
        val minute = if (expanded) (timeline.targetStep() ?: originStep) * JournalStepMinutes else originMinute
        phase = JournalMovePhase.Releasing
        releaseP = timeline.expansion.value.coerceAtLeast(MinReleaseP)
        releaseLift = maxOf(lift.value, ramp(timeline.expansion.value, 0f, LiftFullAt))
        targetMinute = minute
        expandJob?.cancel()
        timeline.foldDrag()
        if (minute != originMinute) {
            pending = PendingMove(id, minute, originMinute)
            hooks.onMove(id, minute)
        }
        scope.launch {
            timeline.collapseReleased(false)
            finish()
        }
    }

    fun cancel() {
        if (phase != JournalMovePhase.Held) return
        phase = JournalMovePhase.Releasing
        releaseP = timeline.expansion.value.coerceAtLeast(MinReleaseP)
        releaseLift = maxOf(lift.value, ramp(timeline.expansion.value, 0f, LiftFullAt))
        targetMinute = originMinute
        expandJob?.cancel()
        scope.launch {
            coroutineScope {
                launch {
                    animate(timeline.dragDy, 0f, animationSpec = TesseraMotion.snappySpring()) { value, _ -> timeline.dragDy = value }
                }
                timeline.collapseReleased(true, liftRootY)
            }
            finish()
        }
    }

    fun settlePending(lines: List<JournalLine>?) {
        val move = pending ?: return
        if (phase != JournalMovePhase.Idle || lines == null) return
        val line = lines.firstOrNull { it.id == move.id }
        if (line == null || line.minuteOfDay != move.originMinute) pending = null
    }

    private suspend fun finish() {
        lift.snapTo(0f)
        timeline.dragDy = 0f
        heldId = null
        phase = JournalMovePhase.Idle
        hooks.onEnd()
    }

    internal fun onStep(step: Int) {
        val clamped = step.coerceIn(0, LastStep)
        targetMinute = clamped * JournalStepMinutes
        if (clamped != lastStep) {
            lastStep = clamped
            hooks.onStep()
        }
    }

    suspend fun track(edgePx: Float, maxSpeedPx: Float, slopPx: Float) {
        coroutineScope {
            launch {
                snapshotFlow { if (timeline.expansion.value >= 1f) timeline.targetStep() else null }
                    .filterNotNull()
                    .collect { onStep(it) }
            }
            launch {
                snapshotFlow { edgeDepth(edgePx, slopPx) }.collectLatest { depth ->
                    if (depth == 0f) return@collectLatest
                    var last = withFrameNanos { it }
                    while (phase == JournalMovePhase.Held) {
                        val now = withFrameNanos { it }
                        val seconds = (now - last) / 1_000_000_000f
                        last = now
                        val step = timeline.targetStep() ?: continue
                        if ((depth > 0f && step >= LastStep) || (depth < 0f && step <= 0)) continue
                        timeline.autoScroll(depth * maxSpeedPx * seconds)
                    }
                }
            }
        }
    }

    private fun edgeDepth(edgePx: Float, slopPx: Float): Float {
        if (timeline.expansion.value < 1f) return 0f
        val finger = timeline.fingerY() ?: return 0f
        val viewport = timeline.lastGeometry?.viewport ?: return 0f
        val topLine = minOf(edgePx, liftFinger - slopPx)
        val bottomLine = maxOf(viewport - edgePx, liftFinger + slopPx)
        val up = ((topLine - finger) / edgePx).coerceIn(0f, 1f)
        val down = ((finger - bottomLine) / edgePx).coerceIn(0f, 1f)
        return if (down >= up) down else -up
    }
}

@Composable
internal fun rememberJournalMoveController(
    timeline: JournalTimelineState,
    scope: CoroutineScope,
): JournalMoveController {
    val controller = remember(timeline, scope) { JournalMoveController(timeline, scope).also { timeline.mover = it } }
    val density = LocalDensity.current
    val edge = with(density) { AutoScrollEdge.toPx() }
    val speed = with(density) { AutoScrollMaxSpeed.toPx() }
    val slop = LocalViewConfiguration.current.touchSlop
    LaunchedEffect(controller.phase) {
        if (controller.phase == JournalMovePhase.Held) controller.track(edge, speed, slop)
    }
    return controller
}

@Composable
internal fun rememberPressCanceller(source: MutableInteractionSource): () -> Unit {
    val lastPress = remember(source) { mutableStateOf<PressInteraction.Press?>(null) }
    LaunchedEffect(source) {
        source.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> lastPress.value = interaction
                is PressInteraction.Release, is PressInteraction.Cancel -> lastPress.value = null
                else -> Unit
            }
        }
    }
    return { lastPress.value?.let { source.tryEmit(PressInteraction.Cancel(it)) } ?: Unit }
}

@Composable
internal fun Modifier.journalLongPressMove(
    key: Any,
    enabled: Boolean,
    epoch: () -> Int,
    onStart: (Float, Int) -> Boolean,
    onDrag: (Float) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
): Modifier {
    if (!enabled) return this
    val currentEpoch by rememberUpdatedState(epoch)
    val start by rememberUpdatedState(onStart)
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    val cancel by rememberUpdatedState(onCancel)
    return pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val epochAtDown = currentEpoch()
            awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            val started = start(down.position.y, epochAtDown)
            var finished = false
            try {
                while (!finished) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    val dy = change?.positionChangeIgnoreConsumed()?.y ?: 0f
                    val cancelled = change == null || (change.changedToUpIgnoreConsumed() && change.isConsumed)
                    val up = !cancelled && change.changedToUpIgnoreConsumed()
                    val allUp = event.changes.none { it.pressed }
                    event.changes.fastForEach { it.consume() }
                    when {
                        !started -> if (cancelled || up || allUp) finished = true
                        cancelled -> {
                            finished = true
                            cancel()
                        }
                        up -> {
                            finished = true
                            end()
                        }
                        else -> drag(dy)
                    }
                }
            } finally {
                if (!finished && started) cancel()
            }
        }
    }
}
