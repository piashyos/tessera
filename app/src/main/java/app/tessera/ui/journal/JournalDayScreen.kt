package app.tessera.ui.journal

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.util.fastForEach
import app.tessera.R
import app.tessera.core.ui.tessera.TesseraTopBar
import app.tessera.core.ui.tessera.TesseraTopBarIconButton
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraSpacing
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import java.time.LocalDate

object JournalDayTags {
    const val Header = "journal_day_header"
    const val Body = "journal_day_body"
    const val TodayButton = "journal_day_today_button"
    const val Block = "journal_day_strip_block"
    const val Strip = "journal_day_strip"
    const val Month = "journal_day_month"
    const val Handle = "journal_day_handle"
    const val Slot = "journal_day_slot"
    const val SlotBlocker = "journal_day_slot_blocker"
    const val InputBlocker = "journal_day_input_blocker"

    fun slot(date: LocalDate) = "journal_day_slot_${date.toEpochDay()}"

    fun monthDot(date: LocalDate) = "journal_day_month_dot_${date.toEpochDay()}"
}

@Composable
internal fun JournalDayScreen(
    date: LocalDate,
    today: LocalDate,
    byDate: Map<LocalDate, List<JournalLine>>,
    onDateChange: (LocalDate) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    headerModifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
    headerAlpha: () -> Float = { 1f },
    bodyAlpha: () -> Float = { 1f },
    onInnerLayersChange: (Boolean) -> Unit = {},
    inputBlocked: Boolean = false,
    bodyState: JournalDayBodyState = rememberJournalDayBodyState(),
    timeline: @Composable (LocalDate, JournalDayBodyState) -> Unit = { day, _ -> JournalTimelineSlotPlaceholder(day) },
    floating: @Composable BoxScope.(JournalDayBodyState, HazeState?) -> Unit = { _, _ -> },
) {
    val classic = LocalClassicMaterial.current
    val hazeState = remember { HazeState() }
    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().then(if (classic) Modifier else Modifier.hazeSource(hazeState))) {
            TesseraTopBar(
                title = { Text(journalDayLabel(date, today), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = titleModifier.semantics { heading() }) },
                modifier = headerModifier
                    .testTag(JournalDayTags.Header)
                    .graphicsLayer { alpha = headerAlpha() },
                classicContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                navigationIcon = {
                    JournalBackButton(enabled = !bodyState.moving, onBack = onBack)
                },
                actions = {
                    AnimatedVisibility(
                        visible = date != today,
                        enter = fadeIn(TesseraMotion.smoothSpring()) + scaleIn(TesseraMotion.smoothSpring()),
                        exit = fadeOut(TesseraMotion.smoothSpring()) + scaleOut(TesseraMotion.smoothSpring()),
                    ) {
                        TextButton(
                            onClick = { onDateChange(today) },
                            modifier = Modifier.padding(end = TesseraSpacing.xs).testTag(JournalDayTags.TodayButton),
                        ) {
                            Text(stringResource(R.string.note_date_today))
                        }
                    }
                },
            )
            JournalDayBody(
                date = date,
                today = today,
                byDate = byDate,
                onDateChange = onDateChange,
                state = bodyState,
                onInnerLayersChange = onInnerLayersChange,
                timeline = timeline,
                modifier = Modifier
                    .testTag(JournalDayTags.Body)
                    .graphicsLayer { alpha = bodyAlpha() },
            )
        }
        floating(bodyState, if (classic) null else hazeState)
        if (inputBlocked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(JournalDayTags.InputBlocker)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent().changes.fastForEach { it.consume() }
                        }
                    },
            )
        }
    }
}
