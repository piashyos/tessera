package app.tessera.ui.journal.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tessera.R
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraShape
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.ui.journal.JournalFeedDay
import app.tessera.ui.journal.formatJournalTime
import app.tessera.ui.journal.journalDayLabel
import java.time.LocalDate

object JournalCardMetrics {
    val HorizontalPadding = TesseraSpacing.lg
    val VerticalPadding = TesseraSpacing.md
    val MinHeight = 78.dp
}

@Composable
fun journalCardShape(): CornerBasedShape =
    if (LocalClassicMaterial.current) MaterialTheme.shapes.large else TesseraShape.noteCard

@Composable
fun journalCardCornerRadiusPx(): Float {
    val density = LocalDensity.current
    return journalCardShape().topStart.toPx(Size(1000f, 1000f), density)
}

@Composable
fun JournalDayCard(
    day: JournalFeedDay,
    today: LocalDate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = journalCardShape()
    val color = MaterialTheme.colorScheme.surfaceBright
    if (LocalClassicMaterial.current) {
        Card(
            modifier = modifier.fillMaxWidth().clip(shape).clickable(role = Role.Button, onClick = onClick),
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = color),
            elevation = CardDefaults.cardElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        ) {
            JournalDayCardContent(day, today)
        }
    } else {
        Surface(
            color = color,
            shape = shape,
            modifier = modifier.fillMaxWidth().clip(shape).clickable(role = Role.Button, onClick = onClick),
        ) {
            JournalDayCardContent(day, today)
        }
    }
}

@Composable
fun JournalDayCardContent(
    day: JournalFeedDay,
    today: LocalDate,
    modifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = JournalCardMetrics.MinHeight)
            .animateContentSize(TesseraMotion.smoothSpring())
            .padding(horizontal = JournalCardMetrics.HorizontalPadding, vertical = JournalCardMetrics.VerticalPadding),
        verticalArrangement = Arrangement.spacedBy(TesseraSpacing.sm),
    ) {
        var shownCount by remember { mutableIntStateOf(day.count) }
        if (day.count > 0) shownCount = day.count
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text = journalDayLabel(day.date, today),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = titleModifier.weight(1f),
            )
            AnimatedVisibility(
                visible = day.count > 0,
                enter = expandHorizontally(TesseraMotion.smoothSpring(), expandFrom = Alignment.Start) + fadeIn(TesseraMotion.smoothSpring()),
                exit = shrinkHorizontally(TesseraMotion.smoothSpring(), shrinkTowards = Alignment.Start) + fadeOut(TesseraMotion.smoothSpring()),
            ) {
                Row {
                    Spacer(Modifier.width(TesseraSpacing.md))
                    Text(
                        text = pluralStringResource(R.plurals.journal_entries_count, shownCount, shownCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
        if (day.count == 0) {
            Text(
                text = stringResource(R.string.journal_today_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        day.lines.forEach { line ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatJournalTime(line.minuteOfDay),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Spacer(Modifier.width(TesseraSpacing.sm))
                Text(
                    text = line.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (day.moreCount > 0) {
            Text(
                text = stringResource(R.string.journal_more_entries, day.moreCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

fun Modifier.hiddenWhen(hide: () -> Boolean): Modifier = graphicsLayer { alpha = if (hide()) 0f else 1f }
