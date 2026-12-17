package app.tessera.ui.journal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.JournalEntryId
import java.time.LocalDate

internal class RecordingHaptic : HapticFeedback {
    val types = mutableListOf<HapticFeedbackType>()

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        types += hapticFeedbackType
    }

    fun count(type: HapticFeedbackType) = types.count { it == type }
}

internal class MoveHost(private val rule: ComposeContentTestRule) {
    var lines by mutableStateOf<List<JournalLine>>(emptyList())
    var date: LocalDate = JournalToday
    var now: Int? = minutes(14, 7)
    var applyMoves = true
    var restoration: StateRestorationTester? = null
    var freeTaps = 0
    val haptic = RecordingHaptic()
    val moves = mutableListOf<Pair<JournalEntryId, Int>>()
    val started = mutableListOf<JournalEntryId>()
    lateinit var timeline: JournalTimelineState
    lateinit var body: JournalDayBodyState

    val density: Float get() = rule.density.density

    fun sync() = rule.runOnUiThread { Snapshot.sendApplyNotifications() }

    fun frame(count: Int = 1) = repeat(count) {
        sync()
        rule.mainClock.advanceTimeByFrame()
        rule.onRoot().fetchSemanticsNode()
    }

    fun settle() {
        sync()
        rule.mainClock.advanceTimeBy(3_000)
        rule.onRoot().fetchSemanticsNode()
    }

    fun show(
        lines: List<JournalLine>,
        dark: Boolean = false,
        classic: Boolean = false,
        fontScale: Float = 1f,
        content: (@androidx.compose.runtime.Composable (JournalTimelineState, JournalDayBodyState) -> Unit)? = null,
    ) {
        this.lines = lines
        rule.mainClock.autoAdvance = false
        val body: @androidx.compose.runtime.Composable () -> Unit = {
            val current = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(current.density, fontScale),
                LocalHapticFeedback provides haptic,
            ) {
                TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        timeline = rememberJournalTimelineState(date)
                        body = rememberJournalDayBodyState()
                        if (content != null) {
                            content(timeline, body)
                        } else {
                            Box(Modifier.fillMaxSize()) {
                                JournalDayTimeline(
                                    date = date,
                                    today = JournalToday,
                                    nowMinute = now ?: 0,
                                    lines = this@MoveHost.lines,
                                    bodyState = body,
                                    timelineState = timeline,
                                    editing = JournalEditing(
                                        onStartEdit = { _, line -> started += line.id },
                                        onFreeTap = { _, _ -> freeTaps++ },
                                        onMove = { id, minute -> onMove(id, minute) },
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
        val tester = restoration
        if (tester != null) tester.setContent(body) else rule.setContent(body)
        frame(3)
    }

    private fun onMove(id: JournalEntryId, minute: Int) {
        moves += id to minute
        if (applyMoves) {
            val moved = lines.firstOrNull { it.id == id } ?: return
            lines = lines.filter { it.id != id }.let { rest ->
                rest.toMutableList().apply { add(rest.indexOfLast { it.minuteOfDay <= minute } + 1, moved.copy(minuteOfDay = minute)) }
            }
        }
    }

    fun top(id: JournalEntryId): Float =
        rule.onNodeWithTag(JournalTimelineTags.card(id), useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y

    fun topOrNull(id: JournalEntryId): Float? =
        rule.onAllNodesWithTag(JournalTimelineTags.card(id), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y

    fun hourLabels(): Int =
        (0 until 24).count { rule.onAllNodesWithTag(JournalTimelineTags.hour(it), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    fun exists(tag: String): Boolean =
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    fun cardCenter(id: JournalEntryId): Offset {
        val node = rule.onNodeWithTag(JournalTimelineTags.card(id), useUnmergedTree = true).fetchSemanticsNode()
        return node.positionInRoot + Offset(node.size.width / 2f, node.size.height / 2f)
    }

    fun press(id: JournalEntryId) {
        rule.onNodeWithTag(JournalTimelineTags.card(id), useUnmergedTree = true).performTouchInput { down(center) }
    }

    fun holdUntilLifted() {
        rule.mainClock.advanceTimeBy(700)
        rule.onRoot().fetchSemanticsNode()
    }

    fun moveFinger(dyPx: Float) {
        rule.onNodeWithTag(JournalTimelineTags.Root, useUnmergedTree = true).performTouchInput { moveBy(Offset(0f, dyPx)) }
        frame()
    }

    fun release() {
        rule.onNodeWithTag(JournalTimelineTags.Root, useUnmergedTree = true).performTouchInput { up() }
    }

    fun system(cancel: Boolean = true) {
        rule.onNodeWithTag(JournalTimelineTags.Root, useUnmergedTree = true).performTouchInput { if (cancel) cancel() }
    }

    fun fingerToStep(id: JournalEntryId, step: Int) {
        val geometry = timeline.lastGeometry!!
        val index = geometry.indexOf(id)
        val now = geometry.yOf(index, 1f) + timeline.dragDy
        moveFinger(geometry.stepTops[step] + 1f - now)
    }

    val mover: JournalMoveController get() = timeline.mover!!

    fun tag(tag: String): Rect? =
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

    fun framesUntil(limit: Int = 300, done: () -> Boolean): Int {
        var count = 0
        while (!done() && count < limit) {
            frame()
            count++
        }
        return count
    }

    fun jumpTo(p: Float) {
        rule.runOnUiThread { runBlocking { timeline.jumpTo(p) } }
        frame()
    }
}
