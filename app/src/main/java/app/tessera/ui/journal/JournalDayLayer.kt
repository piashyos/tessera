package app.tessera.ui.journal

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.lerp
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.ui.journal.components.JournalCardMetrics
import app.tessera.ui.journal.components.journalCardCornerRadiusPx
import app.tessera.ui.navigation.BehindDepthTargets
import dev.chrisbanes.haze.HazeState
import java.time.LocalDate
import kotlin.math.roundToInt

object JournalTags {
    const val Container = "journal_day_container"
    const val Title = "journal_day_transition_title"
    const val SourceCopy = "journal_day_source_copy"
    const val Dim = "journal_behind_dim"
}

internal enum class JournalSourceKind { Card, Cell }

private const val StopGapMillis = 40L

private const val VelocityWindowMillis = 50L

private class ReleaseVelocity {
    private val times = ArrayList<Long>()
    private val ys = ArrayList<Float>()
    private var releasedAt = Long.MIN_VALUE

    fun reset() {
        times.clear()
        ys.clear()
        releasedAt = Long.MIN_VALUE
    }

    fun start(change: PointerInputChange) {
        reset()
        times += change.uptimeMillis
        ys += 0f
    }

    fun add(change: PointerInputChange) {
        var cursor = change.previousPosition.y
        var travelled = ys.lastOrNull() ?: 0f
        change.historical.fastForEach {
            travelled += it.position.y - cursor
            cursor = it.position.y
            put(it.uptimeMillis, travelled)
        }
        travelled += change.position.y - cursor
        put(change.uptimeMillis, travelled)
    }

    private fun put(time: Long, y: Float) {
        if (times.isNotEmpty() && time < times.last()) return
        times += time
        ys += y
    }

    fun release(uptimeMillis: Long) {
        releasedAt = uptimeMillis
    }

    fun velocityY(): Float {
        if (releasedAt == Long.MIN_VALUE || times.size < 2) return 0f
        val last = times.last()
        if (releasedAt - last > StopGapMillis) return 0f
        var first = times.lastIndex
        while (first > 0 && last - times[first - 1] <= VelocityWindowMillis) first--
        val dt = (last - times[first]).coerceAtLeast(1L)
        return (ys.last() - ys[first]) * 1000f / dt
    }
}

internal fun Modifier.dayCloseDrag(layer: JournalDayLayerState, onStart: () -> Unit = {}): Modifier = composed {
    val velocity = remember { ReleaseVelocity() }
    pointerInput(velocity) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            velocity.start(down)
            var leadId = down.id
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val lead = event.changes.fastFirstOrNull { it.id == leadId }
                if (lead != null && lead.pressed) {
                    velocity.add(lead)
                } else {
                    val next = event.changes.fastFirstOrNull { it.pressed && it.id != leadId }
                    if (next != null) {
                        leadId = next.id
                        velocity.start(next)
                    } else {
                        velocity.release((lead ?: event.changes.first()).uptimeMillis)
                    }
                }
            } while (event.changes.fastAny { it.pressed })
        }
    }.pointerInput(layer) {
        detectVerticalDragGestures(
            onDragStart = {
                layer.onDragStart()
                onStart()
            },
            onDragEnd = { layer.onDragEnd(velocity.velocityY()) },
            onDragCancel = { layer.onDragCancel() },
            onVerticalDrag = { _, amount -> layer.dragBy(amount) },
        )
    }
}

@Composable
internal fun JournalDayLayer(
    layer: JournalDayLayerState,
    kind: JournalSourceKind,
    today: LocalDate,
    byDate: Map<LocalDate, List<JournalLine>>,
    onDateChange: (LocalDate) -> Unit,
    sourceCopy: @Composable (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: JournalBackdrop = JournalBackdrop.None,
    monthExpanded: Boolean = false,
    onMonthExpandedChange: (Boolean) -> Unit = {},
    timeline: @Composable (LocalDate, JournalDayBodyState) -> Unit = { day, _ -> JournalTimelineSlotPlaceholder(day) },
    onEditEnd: () -> Unit = {},
    floating: @Composable BoxScope.(LocalDate, JournalDayBodyState, HazeState?) -> Unit = { _, _, _ -> },
) {
    val day = layer.openDay ?: return
    val classic = LocalClassicMaterial.current
    val scheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val screenColor = if (classic) scheme.surfaceContainer else scheme.background
    val sourceColor = if (kind == JournalSourceKind.Card) scheme.surfaceBright else screenColor
    val cardRadius = if (kind == JournalSourceKind.Card) journalCardCornerRadiusPx() else 0f
    val dragRadius = with(density) { BehindDepthTargets.CornerRadius.toPx() }
    val titleStartScale =
        if (kind == JournalSourceKind.Card) typography.titleMedium.fontSize.value / typography.titleLarge.fontSize.value else 1f
    val cardTitleOffset = with(density) {
        Offset(JournalCardMetrics.HorizontalPadding.toPx(), JournalCardMetrics.VerticalPadding.toPx())
    }
    val bodyState = rememberJournalDayBodyState(monthExpanded, onMonthExpandedChange)
    val opening by remember(layer) { derivedStateOf { layer.progress < 1f } }
    val doubleTapWindow = LocalViewConfiguration.current.doubleTapTimeoutMillis
    var shellCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var headerTitleOffset by remember { mutableStateOf<Offset?>(null) }
    var headerTitleWidth by remember { mutableStateOf<Int?>(null) }

    fun progress() = layer.progress.coerceIn(0f, 1f)

    fun containerNow(): Rect {
        val source = layer.sourceRect(day)
        return if (source == null) {
            draggedScreenRect(layer.screen, layer.dragY)
        } else {
            containerRect(source, layer.screen, layer.progress, layer.dragY)
        }
    }

    fun titlePosition(target: Offset): Offset {
        val dragged = draggedScreenRect(layer.screen, layer.dragY)
        val scale = dragScale(layer.dragY, layer.screen.height)
        val destination = dragged.topLeft + target * scale
        val source = layer.sourceRect(day)
        val start = when {
            source == null -> destination
            kind == JournalSourceKind.Card -> source.topLeft + cardTitleOffset
            else -> source.topLeft
        }
        return titleOffset(start, destination, progress())
    }

    Box(modifier = modifier.fillMaxSize().graphicsLayer { alpha = 1f - layer.dismiss }) {
        Box(
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
        )
        Box(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val rect = containerNow()
                    val width = rect.width.roundToInt().coerceAtLeast(0)
                    val height = rect.height.roundToInt().coerceAtLeast(0)
                    val placeable = measurable.measure(Constraints.fixed(width, height))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(rect.left.roundToInt(), rect.top.roundToInt())
                    }
                }
                .testTag(JournalTags.Container)
                .pointerInput(layer, doubleTapWindow) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (layer.blocksDown(down.uptimeMillis, doubleTapWindow)) {
                            down.consume()
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.fastForEach { it.consume() }
                            } while (event.changes.fastAny { it.pressed })
                        }
                    }
                }
                .graphicsLayer {
                    val radius = lerp(cardRadius, dragRadius * dragRadiusFraction(layer.dragY, layer.screen.height), progress())
                    shape = RoundedCornerShape(radius.coerceAtLeast(0f))
                    clip = true
                }
                .drawBehind {
                    val color = androidx.compose.ui.graphics.lerp(sourceColor, screenColor, progress())
                    drawRect(color)
                },
        ) {
            Box(
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val width = layer.screen.width.roundToInt()
                        val height = layer.screen.height.roundToInt()
                        val placeable = measurable.measure(Constraints.fixed(width, height))
                        layout(constraints.constrainWidth(width), constraints.constrainHeight(height)) {
                            placeable.place(0, 0)
                        }
                    }
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0f)
                        val screen = layer.screen
                        if (screen.width > 0f && screen.height > 0f) {
                            val rect = containerNow()
                            val uniform = rect.width / screen.width
                            scaleX = uniform
                            scaleY = uniform
                        }
                    }
                    .onGloballyPositioned { shellCoordinates = it },
            ) {
                if (!classic) DayBackdrop(backdrop, alpha = { progress() })
                JournalDayScreen(
                    date = day,
                    today = today,
                    byDate = byDate,
                    onDateChange = { if (!bodyState.moving) onDateChange(it) },
                    onInnerLayersChange = { layer.hasInnerLayers = it },
                    inputBlocked = opening || bodyState.moving || layer.dragging || layer.closing || layer.dragY > 0f,
                    bodyState = bodyState,
                    timeline = timeline,
                    onBack = {
                        if (!bodyState.moving) {
                            onEditEnd()
                            layer.close()
                        }
                    },
                    floating = { state, haze -> floating(day, state, haze) },
                    headerModifier = Modifier.dayCloseDrag(layer, onEditEnd),
                    titleModifier = Modifier
                        .drawWithContent { }
                        .onGloballyPositioned { coordinates ->
                            val shell = shellCoordinates
                            if (shell != null && shell.isAttached && coordinates.isAttached) {
                                headerTitleOffset = shell.localPositionOf(coordinates, Offset.Zero)
                                headerTitleWidth = coordinates.size.width
                            }
                        },
                    headerAlpha = { dayHeaderAlpha(progress()) },
                    bodyAlpha = { dayBodyAlpha(progress()) },
                )
            }
        }
        Box(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val source = layer.sourceRect(day)
                    val width = source?.width?.roundToInt() ?: 0
                    val height = source?.height?.roundToInt() ?: 0
                    val placeable = measurable.measure(Constraints.fixed(width, height))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        val rect = containerNow()
                        placeable.place(rect.left.roundToInt(), rect.top.roundToInt())
                    }
                }
                .graphicsLayer { alpha = layer.copyAlpha() }
                .testTag(JournalTags.SourceCopy),
        ) {
            sourceCopy(day)
        }
        Text(
            text = journalDayLabel(day, today),
            style = typography.titleLarge,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .layout { measurable, constraints ->
                    val titleWidth = headerTitleWidth
                    val placeable = measurable.measure(
                        if (titleWidth != null) Constraints(maxWidth = titleWidth) else Constraints(),
                    )
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        val position = titlePosition(headerTitleOffset ?: Offset.Zero)
                        placeable.place(position.x.roundToInt(), position.y.roundToInt())
                    }
                }
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0f)
                    val scale = lerp(titleStartScale, dragScale(layer.dragY, layer.screen.height), progress())
                    scaleX = scale
                    scaleY = scale
                    alpha = flyingTitleAlpha(kind == JournalSourceKind.Card, progress(), headerTitleOffset != null)
                }
                .testTag(JournalTags.Title)
                .clearAndSetSemantics {},
        )
    }
}
