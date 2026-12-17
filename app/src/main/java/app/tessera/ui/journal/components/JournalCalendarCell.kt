package app.tessera.ui.journal.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.ui.journal.JournalLine
import java.time.LocalDate

object JournalCellTags {
    const val Chip = "journal_cell_chip"
    const val More = "journal_cell_more"
    const val Number = "journal_cell_number"
}

const val JOURNAL_CELL_MAX_ROWS = 3

private val CellTopPadding = TesseraSpacing.xs
private val CellBottomPadding = 2.dp
private val CellRowGap = 2.dp
private val NumberVerticalPadding = 3.dp
private val ChipMinHeight = 16.dp
private val NumberMinHeight = 22.dp
private val ChipMargin = 2.dp
private val ChipHorizontalPadding = TesseraSpacing.xs

fun journalCellRows(availableHeight: Dp, numberHeight: Dp, chipHeight: Dp): Int {
    val free = availableHeight - CellTopPadding - CellBottomPadding - numberHeight - CellRowGap
    if (free <= 0.dp) return 1
    val rows = ((free + CellRowGap) / (chipHeight + CellRowGap)).toInt()
    return rows.coerceIn(1, JOURNAL_CELL_MAX_ROWS)
}

data class JournalCellChips(val shown: List<JournalLine>, val moreCount: Int)

fun journalCellChips(lines: List<JournalLine>, rows: Int): JournalCellChips = when {
    lines.size <= rows -> JournalCellChips(lines, 0)
    rows <= 1 -> JournalCellChips(emptyList(), lines.size)
    else -> JournalCellChips(lines.take(rows - 1), lines.size - (rows - 1))
}

@Composable
fun JournalCalendarCellContent(
    date: LocalDate,
    today: LocalDate,
    lines: List<JournalLine>,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val numberStyle = MaterialTheme.typography.labelMedium
    val chipStyle = MaterialTheme.typography.labelSmall
    val numberHeight = maxOf(NumberMinHeight, with(density) { numberStyle.lineHeight.toDp() } + NumberVerticalPadding * 2)
    val chipHeight = maxOf(ChipMinHeight, with(density) { chipStyle.lineHeight.toDp() })
    val future = date.isAfter(today)
    val isToday = date == today
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val rows = journalCellRows(maxHeight, numberHeight, chipHeight)
        val chips = journalCellChips(lines, rows)
        Column(
            modifier = Modifier.fillMaxSize().padding(top = CellTopPadding, bottom = CellBottomPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .testTag(JournalCellTags.Number)
                    .defaultMinSize(minWidth = numberHeight, minHeight = numberHeight)
                    .then(if (isToday) Modifier.background(scheme.primary, CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = date.dayOfMonth.toString(),
                    style = numberStyle,
                    color = when {
                        isToday -> scheme.onPrimary
                        future -> scheme.onSurface.copy(alpha = 0.38f)
                        else -> scheme.onSurface
                    },
                    maxLines = 1,
                )
            }
            AnimatedContent(
                targetState = chips,
                transitionSpec = { fadeIn(TesseraMotion.smoothSpring()) togetherWith fadeOut(TesseraMotion.smoothSpring()) },
                label = "journalCellChips",
            ) { shownChips ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    shownChips.shown.forEach { line ->
                        Box(
                            modifier = Modifier
                                .testTag(JournalCellTags.Chip)
                                .padding(top = CellRowGap, start = ChipMargin, end = ChipMargin)
                                .fillMaxWidth()
                                .heightIn(min = ChipMinHeight)
                                .clip(MaterialTheme.shapes.extraSmall)
                                .background(scheme.secondaryContainer)
                                .padding(start = ChipHorizontalPadding),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = line.text,
                                style = chipStyle,
                                color = scheme.onSecondaryContainer,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                            )
                        }
                    }
                    if (shownChips.moreCount > 0) {
                        Text(
                            text = "+${shownChips.moreCount}",
                            style = chipStyle,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier
                                .testTag(JournalCellTags.More)
                                .fillMaxWidth()
                                .padding(top = CellRowGap, start = ChipMargin + ChipHorizontalPadding),
                        )
                    }
                }
            }
        }
    }
}
