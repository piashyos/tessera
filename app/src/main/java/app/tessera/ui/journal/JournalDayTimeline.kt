package app.tessera.ui.journal

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.ui.journal.components.JournalEntryEdit
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
internal fun JournalDayTimeline(
    date: LocalDate,
    today: LocalDate,
    nowMinute: Int,
    lines: List<JournalLine>?,
    bodyState: JournalDayBodyState,
    modifier: Modifier = Modifier,
    timelineState: JournalTimelineState = rememberJournalTimelineState(date),
    editing: JournalEditing = JournalEditing(),
    frozen: Boolean = false,
) {
    val edit = editing.edit?.takeIf { it.date == date }
    val editId = edit?.keyId
    val doubleTapWindow = LocalViewConfiguration.current.doubleTapTimeoutMillis
    var dialogId by rememberSaveable { mutableStateOf<String?>(null) }
    val dialogLine = dialogId?.let { id -> lines?.firstOrNull { it.id.value == id } }

    LaunchedEffect(dialogId, dialogLine) {
        if (dialogId != null && lines != null && dialogLine == null) dialogId = null
    }
    BackHandler(enabled = edit != null) { editing.onFinish() }

    val scope = rememberCoroutineScope()
    val move = rememberJournalMoveController(timelineState, scope)
    val moving = move.active
    val dayLive = LocalJournalDayLive.current
    val haptic = LocalHapticFeedback.current
    val keyboard = LocalSoftwareKeyboardController.current
    val currentEdit by rememberUpdatedState(edit)
    val currentEditing by rememberUpdatedState(editing)
    val currentLines by rememberUpdatedState(lines)
    val held = remember { FrozenTimeline() }
    val currentBody by rememberUpdatedState(bodyState)
    DisposableEffect(move) {
        onDispose { if (move.active) currentBody.moving = false }
    }
    move.hooks = JournalMoveHooks(
        onStart = { line ->
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val before = held.lines ?: currentLines
            held.lines = settledForMove(before, currentEdit)
            if (before != null && held.lines!!.size < before.size) move.expandDelayMillis = JournalMoveExpandDelayMillis
            held.editing = null
            currentBody.moving = true
            if (currentEdit != null) {
                keyboard?.hide()
                currentEditing.onFinish()
            }
        },
        onStep = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
        onMove = { id, minute -> currentEditing.onMove(id, minute) },
        onEnd = {
            currentBody.moving = false
            if (currentBody.collapsedHeightPx > 0f) {
                timelineState.rearmSlotBank(currentBody.collapsedHeightPx * (1f - currentBody.stripReveal))
            }
        },
    )
    LaunchedEffect(lines, moving) { move.settlePending(lines) }
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(move, windowInfo) {
        snapshotFlow { windowInfo.isWindowFocused }.collect { focused -> if (!focused) move.cancel() }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, move) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) move.cancel() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    PredictiveBackHandler(enabled = moving) { progress ->
        progress.collect { }
        move.cancel()
    }

    val stripTarget = remember { floatArrayOf(1f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(editId != null, frozen, moving) {
        val hidden = editId != null
        val initial = first[0]
        first[0] = false
        if (!moving) stripTarget[0] = if (hidden) 0f else 1f
        if (frozen) return@LaunchedEffect
        if (initial && hidden) bodyState.snapStripReveal(0f) else bodyState.animateStripReveal(stripTarget[0])
    }

    val callbacks = JournalTimelineCallbacks(
        onFreeTap = { editing.onFreeTap(date, doubleTapWindow) },
        onEntryTap = { line -> editing.onStartEdit(date, line) },
        onTimeTap = { line ->
            if (edit != null && edit.keyId != line.id) editing.onFinish()
            dialogId = line.id.value
            if (edit != null && edit.keyId == line.id) keyboard?.hide()
        },
    )
    val timelineEditing = edit?.let {
        JournalTimelineEditing(
            id = it.keyId,
            edit = JournalEntryEdit(
                text = it.text,
                onTextChange = editing.onTextChange,
                onDone = editing.onFinish,
                onDelete = editing.onDelete,
                dialogOpen = dialogId == it.keyId.value,
            ),
        )
    }

    if (!frozen && !moving) {
        held.lines = lines
        held.editing = timelineEditing
    }
    val heldEditing = held.editing
    val shownEditing = if (timelineEditing == null && heldEditing != null && (frozen || moving)) {
        JournalTimelineEditing(
            id = heldEditing.id,
            edit = JournalEntryEdit(
                text = heldEditing.edit.text,
                onTextChange = heldEditing.edit.onTextChange,
                onDone = heldEditing.edit.onDone,
                onDelete = heldEditing.edit.onDelete,
                dialogOpen = heldEditing.edit.dialogOpen,
                live = false,
                onCursor = heldEditing.edit.onCursor,
            ),
        )
    } else {
        heldEditing
    }
    val shownLines = held.lines?.let { applyPendingMove(it, move.pending) }
    AnimatedVisibility(
        visible = shownLines != null,
        modifier = modifier.fillMaxSize(),
        enter = fadeIn(TesseraMotion.smoothSpring()),
        exit = fadeOut(TesseraMotion.smoothSpring()),
    ) {
        JournalTimeline(
            entries = shownLines.orEmpty(),
            nowMinute = if (date == today) nowMinute else null,
            state = timelineState,
            modifier = Modifier.fillMaxSize().imePadding(),
            slotTop = { (bodyState.collapsedHeightPx * bodyState.stripReveal).roundToInt().toFloat() },
            callbacks = callbacks,
            editing = shownEditing,
            move = move,
            moveEnabled = dayLive && !frozen,
        )
    }
    if (dialogLine != null) {
        JournalTimeDialog(
            minuteOfDay = dialogLine.minuteOfDay,
            onConfirm = { minute ->
                editing.onTimeChosen(dialogLine.id, minute)
                timelineState.revealId = dialogLine.id
                dialogId = null
            },
            onDismiss = { dialogId = null },
        )
    }
}

private class FrozenTimeline {
    var lines: List<JournalLine>? = null
    var editing: JournalTimelineEditing? = null
}

internal fun settledForMove(lines: List<JournalLine>?, edit: JournalEdit?): List<JournalLine>? {
    if (lines == null || edit == null) return lines
    return lines.mapNotNull { line ->
        when {
            line.id != edit.keyId -> line
            edit.text.isBlank() -> null
            else -> line.copy(text = journalPreviewText(edit.text), body = edit.text)
        }
    }
}

internal fun applyPendingMove(lines: List<JournalLine>, pending: PendingMove?): List<JournalLine> {
    if (pending == null) return lines
    val moved = lines.firstOrNull { it.id == pending.id } ?: return lines
    val rest = lines.filter { it.id != pending.id }
    val at = rest.indexOfLast { it.minuteOfDay <= pending.minuteOfDay } + 1
    return rest.toMutableList().apply { add(at, moved.copy(minuteOfDay = pending.minuteOfDay)) }
}
