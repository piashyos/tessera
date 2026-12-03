package app.tessera.core.ui.tessera

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Card
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraSpacing

object TesseraNoteCardTags {
  const val PinnedBar = "tessera_note_card_pinned_bar"
  const val Root = "tessera_note_card_root"
  const val SelectedCheck = "tessera_note_card_selected_check"
}

private const val MaxInlineTags = 3

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TesseraNoteCard(
  title: String,
  preview: String,
  dateLabel: String,
  tags: List<String>,
  isPinned: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier = Modifier,
  selected: Boolean = false,
  avatars: (@Composable () -> Unit)? = null,
  // Folder-colour fill (AccentColor.cardTint()); selection still wins over it.
  tint: Color? = null,
  highlighted: Boolean = false,
  selectionActive: Boolean = false,
) {
  if (LocalClassicMaterial.current) {
    ClassicNoteCard(title, preview, dateLabel, tags, isPinned, onClick, onLongClick, modifier, selected, avatars, tint, highlighted, selectionActive)
    return
  }
  val haptics = LocalHapticFeedback.current
  // Selection is expressed the PixelPlayer way — a corner-radius morph plus a tonal shift —
  // rather than a border. Both run on the expressive spatial/effects springs.
  val cornerRadius by animateDpAsState(
    targetValue = if (selected) 28.dp else 14.dp,
    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
    label = "noteCardCorner",
  )
  val toned = selected || highlighted
  val containerColor by animateColorAsState(
    targetValue = if (toned) MaterialTheme.colorScheme.secondaryContainer
                  else tint ?: MaterialTheme.colorScheme.surfaceBright,
    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
    label = "noteCardColor",
  )
  val shape = RoundedCornerShape(cornerRadius)
  Surface(
    color = containerColor,
    shape = shape,
    border = null,
    modifier = modifier
      .testTag(TesseraNoteCardTags.Root)
      .fillMaxWidth()
      .heightIn(min = 78.dp)
      // Clip the touch/indication node to the card shape so the tap ripple stays inside the
      // rounded corners instead of bleeding into the rectangular bounds.
      .clip(shape)
      .combinedClickable(
        onClick = onClick,
        onLongClick = {
          haptics.performHapticFeedback(HapticFeedbackType.LongPress)
          onLongClick()
        },
      ),
  ) {
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
      if (isPinned) {
        Box(
          modifier = Modifier
            .testTag(TesseraNoteCardTags.PinnedBar)
            .width(3.dp)
            .fillMaxHeight()
            .padding(vertical = TesseraSpacing.md)
            .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(modifier = Modifier.width(TesseraSpacing.md))
      } else {
        Spacer(modifier = Modifier.width(TesseraSpacing.lg))
      }
      Column(
        modifier = Modifier.weight(1f).padding(vertical = TesseraSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TesseraSpacing.xs),
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = if (toned) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = preview,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (tags.isNotEmpty()) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            tags.take(MaxInlineTags).forEach { tag ->
              val tagColors = rememberTagChipColors(tag)
              val tagIcon = rememberTagIcon(tag)
              Row(
                modifier = Modifier
                  .clip(CircleShape)
                  .background(tagColors.container)
                  .padding(horizontal = TesseraSpacing.sm, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.xs),
              ) {
                if (tagIcon != null) EntityIconView(tagIcon, tint = tagColors.content, size = 12.dp)
                Text(
                  text = if (tagIcon != null) tag else "#$tag",
                  style = MaterialTheme.typography.labelSmall,
                  color = tagColors.content,
                  maxLines = 1,
                )
              }
            }
            val overflow = tags.size - MaxInlineTags
            if (overflow > 0) {
              Text(
                text = "+$overflow",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
        if (avatars != null) {
          Spacer(modifier = Modifier.padding(top = 2.dp))
          avatars()
        }
      }
      Spacer(modifier = Modifier.width(TesseraSpacing.md))
      Text(
        text = dateLabel,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(end = TesseraSpacing.lg, top = TesseraSpacing.md),
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClassicNoteCard(
  title: String,
  preview: String,
  dateLabel: String,
  tags: List<String>,
  isPinned: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier,
  selected: Boolean,
  avatars: (@Composable () -> Unit)?,
  tint: Color?,
  highlighted: Boolean,
  selectionActive: Boolean,
) {
  val haptics = LocalHapticFeedback.current
  val scheme = MaterialTheme.colorScheme
  val containerColor = when {
    selected -> scheme.secondaryContainer
    highlighted -> scheme.secondaryContainer
    else -> tint ?: scheme.surfaceBright
  }
  val shape = MaterialTheme.shapes.large
  Card(
    modifier = modifier
      .testTag(TesseraNoteCardTags.Root)
      .fillMaxWidth()
      .clip(shape)
      .semantics { if (selectionActive || selected) this.selected = selected }
      .combinedClickable(
        onClick = onClick,
        onLongClick = {
          haptics.performHapticFeedback(HapticFeedbackType.LongPress)
          onLongClick()
        },
      ),
    shape = shape,
    colors = CardDefaults.cardColors(containerColor = containerColor),
    elevation = CardDefaults.cardElevation(
      defaultElevation = 0.dp,
      pressedElevation = 0.dp,
      focusedElevation = 0.dp,
      hoveredElevation = 0.dp,
      draggedElevation = 0.dp,
      disabledElevation = 0.dp,
    ),
  ) {
    Box {
      Column(
        modifier = Modifier.fillMaxWidth().padding(TesseraSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(TesseraSpacing.xs),
      ) {
        Row(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(TesseraSpacing.xs),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected || highlighted) scheme.onSecondaryContainer else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
              )
              if (isPinned) {
                Icon(
                  imageVector = Icons.Rounded.PushPin,
                  contentDescription = null,
                  tint = scheme.onSurfaceVariant,
                  modifier = Modifier.padding(start = TesseraSpacing.xs).size(18.dp),
                )
              }
            }
            if (preview.isNotBlank()) {
              Text(
                text = preview,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          Row(
            modifier = Modifier.padding(start = TesseraSpacing.md).height(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.xs),
          ) {
            if (selected) {
              Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(20.dp).testTag(TesseraNoteCardTags.SelectedCheck),
              )
            }
            Text(
              text = dateLabel,
              style = MaterialTheme.typography.bodySmall,
              color = scheme.onSurfaceVariant,
            )
          }
        }
        if (tags.isNotEmpty()) ClassicTagRow(tags)
        if (avatars != null) {
          Spacer(modifier = Modifier.padding(top = 2.dp))
          avatars()
        }
      }
    }
  }
}

@Composable
private fun ClassicTagChip(tag: String) {
  val tagColors = rememberTagChipColors(tag)
  val tagIcon = rememberTagIcon(tag)
  Row(
    modifier = Modifier
      .clip(MaterialTheme.shapes.small)
      .background(tagColors.container)
      .padding(horizontal = TesseraSpacing.sm, vertical = TesseraSpacing.xs),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.xs),
  ) {
    if (tagIcon != null) EntityIconView(tagIcon, tint = tagColors.content, size = 14.dp)
    Text(
      text = if (tagIcon != null) tag else "#$tag",
      style = MaterialTheme.typography.labelMedium,
      color = tagColors.content,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun ClassicTagOverflow(count: Int) {
  Text(
    text = "+$count",
    style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
private fun ClassicTagRow(tags: List<String>) {
  val shown = tags.take(MaxInlineTags)
  val gap = with(LocalDensity.current) { TesseraSpacing.xs.roundToPx() }
  SubcomposeLayout { constraints ->
    val loose = Constraints(maxWidth = Constraints.Infinity)
    val chips = shown.mapIndexed { i, tag -> subcompose("tag$i") { ClassicTagChip(tag) }.first().measure(loose) }
    val counters = mutableMapOf<Int, Placeable>()
    fun counter(hidden: Int) = counters.getOrPut(hidden) { subcompose("more$hidden") { ClassicTagOverflow(hidden) }.first().measure(loose) }
    fun fitting(count: Int): Boolean {
      val hidden = tags.size - count
      val chipsWidth = chips.take(count).sumOf { it.width } + gap * (count - 1).coerceAtLeast(0)
      if (hidden == 0) return chipsWidth <= constraints.maxWidth
      return chipsWidth + (if (count > 0) gap else 0) + counter(hidden).width <= constraints.maxWidth
    }
    val count = (chips.size downTo 0).firstOrNull(::fitting) ?: 0
    val hidden = tags.size - count
    val placed = if (count == 0 && chips.isNotEmpty()) {
      val first = subcompose("tagFirst") { ClassicTagChip(tags.first()) }.first().measure(Constraints(maxWidth = constraints.maxWidth))
      val rest = tags.size - 1
      val restCounter = if (rest > 0) counter(rest) else null
      if (restCounter != null && first.width + gap + restCounter.width <= constraints.maxWidth) listOf(first, restCounter) else listOf(first)
    } else {
      chips.take(count) + listOfNotNull(if (hidden > 0) counter(hidden) else null)
    }
    val height = placed.maxOfOrNull { it.height } ?: 0
    val width = placed.sumOf { it.width } + gap * (placed.size - 1).coerceAtLeast(0)
    layout(width.coerceIn(constraints.minWidth, constraints.maxWidth), height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
      var x = 0
      placed.forEach {
        it.placeRelative(x, (height - it.height) / 2)
        x += it.width + gap
      }
    }
  }
}
