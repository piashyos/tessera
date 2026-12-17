package app.tessera.ui.journal

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.util.lerp
import app.tessera.R
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraShape
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.ui.journal.components.JournalLineHeightStyle
import app.tessera.domain.model.JournalEntryId
import app.tessera.ui.journal.components.JournalEntryCard
import app.tessera.ui.journal.components.JournalEntryCardMetrics
import androidx.compose.ui.platform.LocalViewConfiguration
import app.tessera.ui.journal.components.JournalEntryEdit
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withTimeoutOrNull

internal class JournalTimelineCallbacks(
    val onFreeTap: () -> Unit = {},
    val onEntryTap: (JournalLine) -> Unit = {},
    val onTimeTap: (JournalLine) -> Unit = {},
)

internal class JournalTimelineEditing(
    val id: JournalEntryId,
    val edit: JournalEntryEdit,
)

private data class RevealTarget(
    val top: Float,
    val height: Float,
    val cursorTop: Float,
    val cursorBottom: Float,
    val viewport: Float,
)

object JournalTimelineTags {
    const val Root = "journal_timeline"
    const val NowRow = "journal_timeline_now"
    const val NowPlate = "journal_timeline_now_plate"
    const val Hint = "journal_timeline_hint"
    const val HintSlot = "journal_timeline_hint_slot"
    const val MovePlate = "journal_timeline_move_plate"
    const val MoveMark = "journal_timeline_move_mark"

    fun entry(id: JournalEntryId) = "journal_timeline_entry_${id.value}"

    fun card(id: JournalEntryId) = "journal_timeline_card_${id.value}"

    fun time(id: JournalEntryId) = "journal_timeline_time_${id.value}"

    fun dot(id: JournalEntryId) = "journal_timeline_dot_${id.value}"

    fun hour(hour: Int) = "journal_timeline_hour_$hour"
}

private data class EntrySlot(val id: JournalEntryId)

private data class HourSlot(val hour: Int)

private object NowSlot

private object HintSlot

private object PlateSlot

private object MarkSlot

private val TimeStart = TesseraSpacing.sm
private val TimeColumn = 44.dp
private val EntryTimeToAxis = 14.dp
private val RightMargin = TesseraSpacing.lg
private val StackTop = TesseraSpacing.md
private val ItemGap = TesseraSpacing.sm
private val NowRowMin = 24.dp
private val NowPlateMin = 18.dp
private val MovePlateMin = 24.dp
private val MovePlatePadding = 6.dp
private val NowLineThickness = 2.dp
private val TailMin = 120.dp
private val TimeTouchHeight = 40.dp
private val StepHeight = 12.dp
private val StepPad = TesseraSpacing.xs
private val DotSize = 9.dp
private val TickLong = 14.dp
private val TickMiddle = 8.dp
private val TickShort = 4.dp
private val AxisThickness = 1.dp
private val NowPlatePadding = TesseraSpacing.sm
private val PlateGap = 6.dp
private val MoveMarkWidth = 14.dp
private val MoveMarkHeight = 3.dp
private const val InitialNowFraction = 1f / 3f
private val RevealMargin = TesseraSpacing.sm
private const val RevealWindowMs = 600L

@Composable
internal fun JournalTimeline(
    entries: List<JournalLine>,
    nowMinute: Int?,
    state: JournalTimelineState,
    modifier: Modifier = Modifier,
    slotTop: () -> Float = { 0f },
    callbacks: JournalTimelineCallbacks = JournalTimelineCallbacks(),
    editing: JournalTimelineEditing? = null,
    move: JournalMoveController? = null,
    moveEnabled: Boolean = true,
) {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val fontScale = density.fontScale.coerceAtLeast(1f)
    val axisLeftPx = with(density) { (TimeStart + TimeColumn * fontScale + TesseraSpacing.xs).roundToPx() }
    val axisLeft = with(density) { axisLeftPx.toDp() }
    val cardStartDp = axisLeft + TesseraSpacing.md

    val gapKey = nowGapKey(entries, nowMinute)
    val weights = remember { mutableStateMapOf<Any, Float>().apply { gapKey?.let { put(it, 1f) } } }
    val appliedGap = remember { arrayOf<Any?>(gapKey) }
    LaunchedEffect(gapKey) {
        if (appliedGap[0] == gapKey) return@LaunchedEffect
        appliedGap[0] = gapKey
        val from = weights.toMap()
        val keys = from.keys + listOfNotNull(gapKey)
        if (state.held || state.expansion.value > 0f) {
            keys.forEach { key -> weights[key] = if (key == gapKey) 1f else 0f }
            keys.filter { it != gapKey }.forEach { weights.remove(it) }
            return@LaunchedEffect
        }
        animate(0f, 1f, animationSpec = TesseraMotion.smoothSpring()) { q, _ ->
            keys.forEach { key -> weights[key] = lerp(from[key] ?: 0f, if (key == gapKey) 1f else 0f, q) }
        }
        keys.filter { it != gapKey }.forEach { weights.remove(it) }
    }
    var shownMinute by remember { mutableIntStateOf(nowMinute ?: 0) }
    if (nowMinute != null) shownMinute = nowMinute
    val nowComposed = nowMinute != null || weights.isNotEmpty()
    val rulerComposed by remember(state) { derivedStateOf { state.expansion.value > 0f } }
    val occupiedHours = state.freeze?.occupiedHours ?: entries.filter { it.minuteOfDay % 60 == 0 }.map { it.minuteOfDay / 60 }.toSet()
    state.occupiedHours = occupiedHours
    val moveAllowed by rememberUpdatedState(moveEnabled)
    val locked by remember(state) { derivedStateOf { state.held || state.expansion.value > 0f || !moveAllowed } }
    val heldId = move?.heldId

    val presence = remember { JournalEntryPresence(entries) }
    val shown = presence.merge(entries, editing?.id, editing?.edit?.text, state.lastGeometry, steady = state.held || state.expansion.value > 0f || move?.active == true)
    LaunchedEffect(presence.epoch) { presence.animate() }
    LaunchedEffect(presence, state) { snapshotFlow { presence.leaving > 0 }.collect { state.cardsLeaving = it } }
    LaunchedEffect(presence.moveEpoch) { if (presence.moveEpoch > 0) presence.animateMove() }

    val cursorTop = remember { mutableFloatStateOf(0f) }
    val cursorBottom = remember { mutableFloatStateOf(0f) }
    val cardPaddingPx = with(density) { JournalEntryCardMetrics.VerticalPadding.toPx() }
    val revealMarginPx = with(density) { RevealMargin.toPx() }
    val editId = editing?.id
    LaunchedEffect(editId) {
        if (editId == null) return@LaunchedEffect
        snapshotFlow {
            val geometry = state.frame.geometry
            val index = geometry?.indexOf(editId) ?: -1
            if (geometry == null || index < 0) {
                null
            } else {
                RevealTarget(
                    top = geometry.yOf(index, state.expansion.value),
                    height = geometry.heights[index],
                    cursorTop = cursorTop.floatValue,
                    cursorBottom = cursorBottom.floatValue,
                    viewport = geometry.viewport,
                )
            }
        }.filterNotNull().distinctUntilChanged().collect { target ->
            val fits = target.height + revealMarginPx <= target.viewport
            val top = if (fits) 0f else cardPaddingPx + target.cursorTop
            val bottom = if (fits) target.height else cardPaddingPx + target.cursorBottom
            state.reveal(editId, top, bottom, revealMarginPx)
        }
    }
    val revealId = state.revealId
    LaunchedEffect(revealId) {
        if (revealId == null) return@LaunchedEffect
        withTimeoutOrNull(RevealWindowMs) {
            snapshotFlow { state.contentTopOf(revealId) }.filterNotNull().distinctUntilChanged().collect {
                val index = state.lastGeometry?.indexOf(revealId) ?: -1
                val height = if (index >= 0) state.lastGeometry!!.heights[index] else 0f
                state.reveal(revealId, 0f, height, revealMarginPx)
            }
        }
        if (state.revealId == revealId) state.revealId = null
    }
    val currentFreeTap by rememberUpdatedState(callbacks.onFreeTap)

    val scrollableState = state.scrollableState
    val axisColor = colors.outlineVariant
    val dividerColor = colors.outlineVariant

    Layout(
        content = {
            shown.forEach { line ->
                key(line.id) {
                    val ghost = presence.isGhost(line.id)
                    val edit = editing?.takeIf { it.id == line.id }?.edit?.let { spec ->
                        JournalEntryEdit(spec.text, spec.onTextChange, spec.onDone, spec.onDelete, spec.dialogOpen, spec.live) { top, bottom ->
                            cursorTop.floatValue = top
                            cursorBottom.floatValue = bottom
                        }
                    }
                    val rowSource = remember(line.id) { MutableInteractionSource() }
                    val cancelPress = rememberPressCanceller(rowSource)
                    Box(
                        Modifier
                            .layoutId(EntrySlot(line.id))
                            .graphicsLayer { clip = presence.level(line.id) < 1f && move?.heldId != line.id }
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val level = presence.level(line.id).coerceIn(0f, 1f)
                                layout(placeable.width, (placeable.height * level).roundToInt()) {
                                    placeable.placeWithLayer(0, 0) { alpha = level }
                                }
                            },
                    ) {
                        TimelineEntry(
                            line = line,
                            axisLeft = axisLeft,
                            cardStartDp = cardStartDp,
                            edit = edit,
                            interactive = !ghost && !locked,
                            onTap = { callbacks.onEntryTap(line) },
                            onTimeTap = { callbacks.onTimeTap(line) },
                            lift = { move?.liftOf(line.id) ?: 0f },
                            interactionSource = rowSource,
                            moveModifier = if (move != null) {
                                Modifier.journalLongPressMove(
                                    key = line.id,
                                    enabled = !ghost && edit == null && moveEnabled,
                                    epoch = { move.windowEpoch },
                                    onStart = { finger, epochAtDown ->
                                        val started = move.begin(line, finger, epochAtDown)
                                        if (started) cancelPress()
                                        started
                                    },
                                    onDrag = move::drag,
                                    onEnd = move::end,
                                    onCancel = move::cancel,
                                )
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }
            if (nowComposed) {
                Box(Modifier.layoutId(NowSlot)) { NowRow(minute = shownMinute, axisLeft = axisLeft) }
            }
            Box(Modifier.layoutId(HintSlot).testTag(JournalTimelineTags.HintSlot)) {
                AnimatedVisibility(
                    visible = entries.isEmpty(),
                    enter = fadeIn(TesseraMotion.smoothSpring()) + expandVertically(TesseraMotion.smoothSpring()),
                    exit = fadeOut(TesseraMotion.smoothSpring()) + shrinkVertically(TesseraMotion.smoothSpring()),
                ) {
                    Text(
                        text = stringResource(R.string.journal_day_empty_hint),
                        style = typography.bodyMedium.copy(lineHeightStyle = JournalLineHeightStyle),
                        color = colors.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = cardStartDp, end = RightMargin, bottom = ItemGap)
                            .testTag(JournalTimelineTags.Hint),
                    )
                }
            }
            if (move != null && heldId != null) {
                Box(Modifier.layoutId(PlateSlot)) {
                    MovePlate(minute = if (move.phase == JournalMovePhase.Releasing || state.expansion.value >= 1f) move.targetMinute else move.originMinute)
                }
                Box(Modifier.layoutId(MarkSlot)) { MoveMark() }
            }
            if (rulerComposed) {
                for (hour in 0 until 24) {
                    if (hour in occupiedHours) continue
                    key(hour) {
                        Box(Modifier.layoutId(HourSlot(hour))) {
                            Text(
                                text = formatJournalTime(hour * 60),
                                style = typography.labelSmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                textAlign = TextAlign.End,
                                modifier = Modifier.testTag(JournalTimelineTags.hour(hour)),
                            )
                        }
                    }
                }
            }
        },
        modifier = modifier
            .onPlaced { state.bodyRootTop = it.positionInRoot().y - slotTop() }
            .testTag(JournalTimelineTags.Root)
            .clipToBounds()
            .drawBehind {
                val frame = state.frame
                val geometry = frame.geometry ?: return@drawBehind
                val thickness = AxisThickness.toPx()
                val lineX = axisLeftPx + thickness / 2f
                drawLine(axisColor, Offset(lineX, 0f), Offset(lineX, size.height), thickness)
                val p = frame.p
                if (p > 0f) {
                    val tickColor = dividerColor.copy(alpha = dividerColor.alpha * p)
                    val right = axisLeftPx.toFloat()
                    for (step in 0 until JournalRulerSteps) {
                        if (geometry.occupied[step]) continue
                        val y = geometry.stepTop(step, p) - frame.offset
                        if (y < -1f || y > size.height) continue
                        val length = when {
                            step % 12 == 0 -> TickLong
                            step % 6 == 0 -> TickMiddle
                            else -> TickShort
                        }.toPx()
                        drawLine(tickColor, Offset(right - length, y), Offset(right, y), AxisThickness.toPx())
                    }
                }
            }
            .pointerInput(state, moveEnabled) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = true)
                    val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
                    if (up != null && moveEnabled && state.expansion.value == 0f && !state.held) currentFreeTap()
                }
            }
            .scrollable(scrollableState, Orientation.Vertical, enabled = !state.held, reverseDirection = true)
            .semantics {
                verticalScrollAxisRange = ScrollAxisRange(
                    value = { state.frame.offset },
                    maxValue = { state.frame.geometry?.maxOffset(state.frame.p) ?: 0f },
                )
            },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val viewport = constraints.maxHeight.toFloat()
        val fixedWidth = Constraints.fixedWidth(width)
        val loose = Constraints(maxWidth = width)
        val entryPlaceables = HashMap<JournalEntryId, Placeable>()
        val hourPlaceables = HashMap<Int, Placeable>()
        var nowPlaceable: Placeable? = null
        var hintPlaceable: Placeable? = null
        var platePlaceable: Placeable? = null
        var markPlaceable: Placeable? = null
        measurables.forEach { measurable ->
            when (val id = measurable.layoutId) {
                is EntrySlot -> entryPlaceables[id.id] = measurable.measure(fixedWidth)
                is HourSlot -> hourPlaceables[id.hour] = measurable.measure(loose)
                NowSlot -> nowPlaceable = measurable.measure(fixedWidth)
                HintSlot -> hintPlaceable = measurable.measure(fixedWidth)
                PlateSlot -> platePlaceable = measurable.measure(loose)
                MarkSlot -> markPlaceable = measurable.measure(loose)
            }
        }
        val items = shown.mapNotNull { line ->
            entryPlaceables[line.id]?.let {
                TimelineItem(line.id, line.minuteOfDay, it.height.toFloat(), presence.level(line.id))
            }
        }
        val metrics = TimelineMetrics(
            stackTop = StackTop.toPx(),
            itemGap = ItemGap.toPx(),
            nowRowHeight = (nowPlaceable?.height ?: NowRowMin.roundToPx()).toFloat(),
            tailMin = TailMin.toPx(),
            stepHeight = StepHeight.toPx(),
            stepPad = StepPad.toPx(),
        )
        val computed = computeTimelineGeometry(
            items = items,
            gapWeights = weights,
            hintHeight = (hintPlaceable?.height ?: 0).toFloat(),
            nowMinute = nowMinute,
            viewport = viewport,
            metrics = metrics,
        )
        val geometry = state.freeze?.let { computed.frozen(it) } ?: computed
        val p = state.expansion.value
        val top = slotTop()
        if (!state.initialScrollDone) {
            state.initialScrollDone = true
            state.scrollOffset = if (nowMinute != null && geometry.nowWeight > 0f) {
                (geometry.stackNowY - viewport * InitialNowFraction).coerceIn(0f, geometry.maxOffset(0f))
            } else {
                0f
            }
        }
        if (!state.held && p == 0f) state.compensateSlot(top - state.lastSlotTop, geometry.maxOffset(0f))
        val offset = state.resolveOffset(geometry, p, state.bodyRootTop + top)
        state.lastOffset = offset
        state.lastMax = geometry.maxOffset(p)
        state.lastGeometry = geometry
        state.lastSlotTop = top
        state.frame = TimelineFrame(offset, p, geometry)

        layout(width, constraints.maxHeight) {
            val held = state.anchor?.id ?: move?.heldId
            val dragDy = state.dragDy
            items.forEachIndexed { index, item ->
                val id = item.key as JournalEntryId
                val delta = if (p == 0f) presence.moveDelta(id, geometry.stackY[index]) else 0f
                val isHeld = id == held
                val y = geometry.yOf(index, p) - offset + delta + if (isHeld) dragDy else 0f
                entryPlaceables.getValue(id).place(0, y.roundToInt(), if (isHeld) 1f else 0f)
            }
            val heldIndex = held?.let { geometry.indexOf(it) } ?: -1
            if (heldIndex >= 0) {
                val cardTop = geometry.yOf(heldIndex, p) - offset + dragDy
                val liftAlpha = held?.let { move?.plateAlphaOf(it) } ?: 0f
                platePlaceable?.let { plate ->
                    val x = axisLeftPx - PlateGap.roundToPx() - plate.width
                    plate.placeWithLayer(x, (cardTop - plate.height / 2f).roundToInt(), zIndex = 2f) { alpha = liftAlpha }
                }
                markPlaceable?.let { mark ->
                    val originStep = (move?.originMinute ?: 0) / JournalStepMinutes
                    val step = when {
                        move?.phase == JournalMovePhase.Releasing -> move.targetMinute / JournalStepMinutes
                        p >= 1f -> geometry.stepAt(geometry.yOf(heldIndex, 1f) + dragDy)
                        else -> originStep
                    }
                    val lineY = if (step == originStep) cardTop else geometry.stepTop(step, p) - offset
                    val x = axisLeftPx - PlateGap.roundToPx()
                    mark.placeWithLayer(x, (lineY - mark.height / 2f).roundToInt(), zIndex = 2f) { alpha = liftAlpha * p }
                }
            }
            nowPlaceable?.placeWithLayer(0, (geometry.nowY(p) - offset).roundToInt()) {
                alpha = geometry.nowWeight * (1f - state.expansion.value)
                scaleY = geometry.nowWeight
            }
            hintPlaceable?.place(0, (geometry.hintY - offset).roundToInt())
            val labelRight = axisLeftPx - TesseraSpacing.lg.toPx()
            hourPlaceables.forEach { (hour, placeable) ->
                val y = geometry.stepTop(hour * 12, p) - offset - placeable.height / 2f
                placeable.placeWithLayer((labelRight - placeable.width).roundToInt(), y.roundToInt()) {
                    alpha = state.expansion.value
                }
            }
        }
    }
}

@Composable
private fun TimelineEntry(
    line: JournalLine,
    axisLeft: Dp,
    cardStartDp: Dp,
    edit: JournalEntryEdit?,
    interactive: Boolean,
    onTap: () -> Unit,
    onTimeTap: () -> Unit,
    lift: () -> Float,
    interactionSource: MutableInteractionSource,
    moveModifier: Modifier,
) {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val labelLine = with(density) { typography.labelLarge.lineHeight.takeIf { it.isSpecified }?.toDp() } ?: 18.dp
    val bodyLine = with(density) { typography.bodyLarge.lineHeight.takeIf { it.isSpecified }?.toDp() } ?: 22.dp
    val firstLineCentre = JournalEntryCardMetrics.VerticalPadding + bodyLine / 2
    Box(modifier = Modifier.fillMaxWidth().testTag(JournalTimelineTags.entry(line.id))) {
        val labelAlpha = { 1f - lift() }
        val timeText = formatJournalTime(line.minuteOfDay)
        val timeDescription = stringResource(R.string.journal_entry_change_time, timeText)
        Box(
            modifier = Modifier
                .padding(top = (firstLineCentre - TimeTouchHeight / 2).coerceAtLeast(0.dp))
                .width(axisLeft - EntryTimeToAxis)
                .height(TimeTouchHeight)
                .graphicsLayer { alpha = labelAlpha() }
                .then(
                    if (interactive) {
                        Modifier
                            .clickable(onClick = onTimeTap)
                            .semantics(mergeDescendants = true) {
                                contentDescription = timeDescription
                                role = Role.Button
                            }
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text(
                text = timeText,
                style = typography.labelLarge.copy(lineHeightStyle = JournalLineHeightStyle),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.testTag(JournalTimelineTags.time(line.id)),
            )
        }
        Box(
            modifier = Modifier
                .offset(x = axisLeft + AxisThickness / 2 - DotSize / 2, y = firstLineCentre - DotSize / 2)
                .size(DotSize)
                .graphicsLayer { alpha = labelAlpha() }
                .testTag(JournalTimelineTags.dot(line.id))
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        )
        JournalEntryCard(
            text = line.body,
            onClick = if (interactive) onTap else null,
            edit = edit,
            lift = lift,
            interactionSource = interactionSource,
            modifier = Modifier
                .padding(start = cardStartDp, end = RightMargin)
                .testTag(JournalTimelineTags.card(line.id))
                .then(moveModifier),
        )
    }
}

@Composable
private fun MovePlate(minute: Int) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .testTag(JournalTimelineTags.MovePlate)
            .heightIn(min = MovePlateMin)
            .background(colors.primaryContainer, TesseraShape.pill)
            .padding(horizontal = MovePlatePadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = formatJournalTime(minute),
            style = MaterialTheme.typography.labelLarge,
            color = colors.onPrimaryContainer,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun MoveMark() {
    Box(
        modifier = Modifier
            .testTag(JournalTimelineTags.MoveMark)
            .size(width = MoveMarkWidth, height = MoveMarkHeight)
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(MoveMarkHeight / 2)),
    )
}

@Composable
private fun NowRow(minute: Int, axisLeft: Dp) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = NowRowMin)
            .testTag(JournalTimelineTags.NowRow),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .padding(start = axisLeft)
                .fillMaxWidth()
                .height(NowLineThickness)
                .background(colors.primary),
        )
        Box(
            modifier = Modifier.width(axisLeft + NowLineThickness),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                modifier = Modifier
                    .testTag(JournalTimelineTags.NowPlate)
                    .heightIn(min = NowPlateMin)
                    .background(colors.primary, TesseraShape.pill)
                    .padding(horizontal = NowPlatePadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = formatJournalTime(minute),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onPrimary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
