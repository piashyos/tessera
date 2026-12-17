package app.tessera.ui.journal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraTheme
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope

internal const val ProbeTag = "journal_slot_probe"

internal class DayBodyHost(private val rule: ComposeContentTestRule) {
    var date: LocalDate by mutableStateOf(dec(14))
    var today: LocalDate by mutableStateOf(JournalToday)
    var byDate: Map<LocalDate, List<JournalLine>> by mutableStateOf(emptyMap())
    val changes = mutableListOf<LocalDate>()
    var probeClicks = 0
    var innerLayers = false
    lateinit var state: JournalDayBodyState
    lateinit var scope: CoroutineScope

    fun set(block: DayBodyHost.() -> Unit) {
        rule.runOnUiThread {
            block()
            Snapshot.sendApplyNotifications()
        }
    }

    fun show(
        initialDate: LocalDate = dec(14),
        dark: Boolean = false,
        classic: Boolean = false,
        fontScale: Float = 1f,
        entries: Map<LocalDate, List<String>> = sampleDays(),
        withProbe: Boolean = false,
        topInset: Dp = 0.dp,
    ) {
        date = initialDate
        byDate = journalContent(days = entries).byDate
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        state = rememberJournalDayBodyState()
                        scope = rememberCoroutineScope()
                        Column {
                            Spacer(Modifier.height(topInset))
                            JournalDayBody(
                                modifier = Modifier.weight(1f),
                                date = date,
                                today = today,
                                byDate = byDate,
                                onDateChange = {
                                    changes += it
                                    date = it
                                },
                                state = state,
                                onInnerLayersChange = { innerLayers = it },
                                timeline = { day, _ ->
                                    if (withProbe) {
                                        Box(Modifier.fillMaxSize().clickable { probeClicks++ }.testTag(ProbeTag))
                                    } else {
                                        JournalTimelineSlotPlaceholder(day)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
