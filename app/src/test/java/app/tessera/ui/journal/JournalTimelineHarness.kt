package app.tessera.ui.journal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.JournalEntryId
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal const val TimelineHostTag = "timeline_host"

internal fun jline(index: Int, minute: Int, text: String = "Entry $index") =
    JournalLine(JournalEntryId("e$index"), minute, text, text)

internal fun minutes(hour: Int, minute: Int = 0) = hour * 60 + minute

internal class TimelineHost(private val rule: ComposeContentTestRule) {
    var entries by mutableStateOf<List<JournalLine>>(emptyList())
    var nowMinute by mutableStateOf<Int?>(null)
    var date: LocalDate by mutableStateOf(JournalToday)
    var slotTop by mutableStateOf(0f)
    var topPadding by mutableStateOf(0.dp)
    lateinit var state: JournalTimelineState
    lateinit var scope: CoroutineScope

    fun sync() = rule.runOnUiThread { Snapshot.sendApplyNotifications() }

    fun frame(count: Int = 1) = repeat(count) {
        sync()
        rule.mainClock.advanceTimeByFrame()
        rule.onRoot().fetchSemanticsNode()
    }

    fun settle() {
        sync()
        rule.mainClock.advanceTimeBy(3_000)
    }

    fun set(block: TimelineHost.() -> Unit) {
        rule.runOnUiThread {
            block()
            Snapshot.sendApplyNotifications()
        }
    }

    fun launch(block: suspend JournalTimelineState.() -> Unit) {
        rule.runOnUiThread { scope.launch { state.block() } }
    }

    fun show(
        entries: List<JournalLine>,
        height: Dp = 600.dp,
        nowMinute: Int? = null,
        dark: Boolean = false,
        classic: Boolean = false,
        fontScale: Float = 1f,
        palette: ThemePalette = ThemePalette.Default,
        date: LocalDate = JournalToday,
        content: (@androidx.compose.runtime.Composable (JournalTimelineState) -> Unit)? = null,
    ) {
        this.entries = entries
        this.nowMinute = nowMinute
        this.date = date
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TesseraTheme(darkTheme = dark, dynamicColor = false, palette = palette, classic = classic) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        state = rememberJournalTimelineState(this@TimelineHost.date)
                        scope = rememberCoroutineScope()
                        Box(modifier = Modifier.fillMaxSize().padding(top = this@TimelineHost.topPadding)) {
                        Box(modifier = Modifier.fillMaxWidth().height(height).testTag(TimelineHostTag)) {
                            if (content != null) {
                                content(state)
                            } else {
                                Box(Modifier.fillMaxSize().offset { IntOffset(0, this@TimelineHost.slotTop.roundToInt()) }) {
                                    JournalTimeline(
                                        entries = this@TimelineHost.entries,
                                        nowMinute = this@TimelineHost.nowMinute,
                                        state = state,
                                        slotTop = { this@TimelineHost.slotTop },
                                    )
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
    }

    fun top(id: JournalEntryId): Float =
        rule.onNodeWithTag(JournalTimelineTags.card(id), useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y

    fun timeTop(id: JournalEntryId): Float =
        rule.onNodeWithTag(JournalTimelineTags.time(id), useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y

    fun bounds(tag: String): Rect =
        rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    fun topOf(tag: String): Float =
        rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y

    fun rightOf(tag: String): Float =
        rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().let { it.positionInRoot.x + it.size.width }

    fun heightOf(tag: String): Float =
        rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().size.height.toFloat()
}
