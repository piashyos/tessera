package app.tessera.ui.journal

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.unit.Density
import app.tessera.core.preferences.JournalViewMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.ui.theme.TesseraTheme
import java.time.LocalDate

val JournalToday: LocalDate = LocalDate.of(2026, 12, 14)

fun journalContent(
    viewMode: JournalViewMode = JournalViewMode.Feed,
    today: LocalDate = JournalToday,
    days: Map<LocalDate, List<String>> = emptyMap(),
): JournalState.Content {
    val entries = days.flatMap { (date, texts) ->
        texts.mapIndexed { index, text -> journalEntry(date, 540 + index * 5, text, id = "$date-$index") }
    }
    val byDate = groupJournalDays(entries)
    return JournalState.Content(viewMode, today, buildJournalFeed(byDate, today), byDate)
}

fun dec(day: Int): LocalDate = LocalDate.of(2026, 12, day)

fun sampleDays(): Map<LocalDate, List<String>> = mapOf(
    dec(14) to listOf("Call with the team", "Writing the journal spec", "Coffee"),
    dec(13) to List(7) { "Entry number $it" },
    dec(11) to listOf("Run"),
    dec(8) to listOf("One", "Two", "Three"),
    dec(1) to listOf("First of December"),
)

internal class JournalHost(private val rule: ComposeContentTestRule) {
    var state: JournalState by mutableStateOf(JournalState.Loading(JournalViewMode.Feed, JournalToday))
    var toggles = 0
    var backdrop: JournalBackdrop by mutableStateOf(JournalBackdrop.None)
    lateinit var layer: JournalDayLayerState
    internal var editing = JournalEditing()
    var doubleTapTimeoutMillis: Long? = null

    fun sync() = rule.runOnUiThread { Snapshot.sendApplyNotifications() }

    fun update(next: JournalState) {
        rule.runOnUiThread {
            state = next
            Snapshot.sendApplyNotifications()
        }
    }

    fun show(
        initial: JournalState,
        classic: Boolean = false,
        dark: Boolean = false,
        fontScale: Float = 1f,
        autoToggle: Boolean = true,
        palette: ThemePalette = ThemePalette.Default,
    ) {
        state = initial
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                val base = androidx.compose.ui.platform.LocalViewConfiguration.current
                val configuration = remember(base, doubleTapTimeoutMillis) {
                    val timeout = doubleTapTimeoutMillis
                    if (timeout == null) base else object : androidx.compose.ui.platform.ViewConfiguration by base {
                        override val doubleTapTimeoutMillis: Long get() = timeout
                    }
                }
                CompositionLocalProvider(androidx.compose.ui.platform.LocalViewConfiguration provides configuration) {
                TesseraTheme(darkTheme = dark, dynamicColor = false, palette = palette, classic = classic) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        layer = rememberJournalDayLayerState()
                        JournalScreen(
                            state = state,
                            onBack = {},
                            onToggleViewMode = {
                                toggles++
                                if (autoToggle) {
                                    val current = state
                                    if (current is JournalState.Content) {
                                        state = current.copy(
                                            viewMode = if (current.viewMode == JournalViewMode.Feed) JournalViewMode.Calendar else JournalViewMode.Feed,
                                        )
                                    }
                                }
                            },
                            layer = layer,
                            backdrop = backdrop,
                            editing = editing,
                        )
                    }
                }
                }
            }
        }
    }
}
