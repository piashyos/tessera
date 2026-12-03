package app.tessera.ui.settings.components

import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraSpacing
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Lucide

/**
 * A single row inside a [SettingsGroup]: optional leading icon, a title with an optional subtitle,
 * and an optional [trailing] slot (use [SettingsValue], [SettingsChevron], or a `Switch`).
 *
 * 56dp min height, 16dp horizontal padding. Becomes clickable only when [onClick] is non-null.
 * [destructive] tints the icon and title with the error color (e.g. "Empty trash").
 */
@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    subtitle: String? = null,
    destructive: Boolean = false,
    onClick: (() -> Unit)? = null,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    segment: Pair<Int, Int>? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val toggle = if (checked != null && onCheckedChange != null) ({ onCheckedChange(!checked) }) else onClick
    if (segment != null || LocalSettingsTile.current) {
        ClassicTileRow(
            title, modifier, leadingIcon, subtitle, onClick, checked, onCheckedChange, segment, trailing,
            danger = destructive && !LocalClassicMaterial.current,
        )
        return
    }
    if (LocalClassicMaterial.current) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = subtitle?.let { text -> { Text(text) } },
            leadingContent = leadingIcon?.let { icon ->
                {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                }
            },
            trailingContent = trailing,
            modifier = modifier.then(if (toggle != null) Modifier.clickable(onClick = toggle) else Modifier),
        )
        return
    }
    val contentColor =
        if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val iconColor =
        if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (toggle != null) Modifier.clickable(onClick = toggle) else Modifier)
            .padding(horizontal = TesseraSpacing.lg, vertical = TesseraSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.lg),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(24.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            Box(contentAlignment = Alignment.Center) { trailing() }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun classicTileShapes(segment: Pair<Int, Int>?): ListItemShapes {
    val baseShapes = ListItemDefaults.segmentedShapes(segment?.first ?: 1, segment?.second ?: 3)
    val soleShape = MaterialTheme.shapes.large.takeIf { segment?.second == 1 }
    return baseShapes.copy(
        shape = soleShape ?: baseShapes.shape,
        selectedShape = soleShape ?: baseShapes.shape,
        pressedShape = soleShape ?: baseShapes.pressedShape,
        focusedShape = soleShape ?: baseShapes.focusedShape,
        hoveredShape = soleShape ?: baseShapes.hoveredShape,
        draggedShape = soleShape ?: baseShapes.draggedShape,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ClassicTileRow(
    title: String,
    modifier: Modifier,
    leadingIcon: ImageVector?,
    subtitle: String?,
    onClick: (() -> Unit)?,
    checked: Boolean?,
    onCheckedChange: ((Boolean) -> Unit)?,
    segment: Pair<Int, Int>?,
    trailing: (@Composable () -> Unit)?,
    danger: Boolean,
) {
    val shapes = classicTileShapes(segment)
    val baseColors = ListItemDefaults.segmentedColors()
    val tile = settingsTileColor
    val error = MaterialTheme.colorScheme.error
    val colors = baseColors.copy(
        containerColor = tile,
        contentColor = if (danger) error else baseColors.contentColor,
        selectedContainerColor = tile,
        selectedContentColor = baseColors.contentColor,
        selectedLeadingContentColor = baseColors.leadingContentColor,
        selectedTrailingContentColor = baseColors.trailingContentColor,
        selectedSupportingContentColor = baseColors.supportingContentColor,
    )
    val supporting: (@Composable () -> Unit)? = subtitle?.let { text -> { Text(text) } }
    val leading: (@Composable () -> Unit)? = leadingIcon?.let { icon -> { SettingsIconBox(icon, danger) } }
    when {
        checked != null && onCheckedChange != null -> SegmentedListItem(
            checked = checked,
            onCheckedChange = onCheckedChange,
            shapes = shapes,
            modifier = modifier.semantics { role = Role.Switch },
            colors = colors,
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            content = { Text(title) },
        )
        onClick != null -> SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            modifier = modifier,
            colors = colors,
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            content = { Text(title) },
        )
        else -> ClassicStaticTile(
            title = title,
            subtitle = subtitle,
            leadingIcon = leadingIcon,
            trailing = trailing,
            color = tile,
            shape = shapes.shape,
            modifier = modifier,
            danger = danger,
        )
    }
}

@Composable
private fun ClassicStaticTile(
    title: String,
    subtitle: String?,
    leadingIcon: ImageVector?,
    trailing: (@Composable () -> Unit)?,
    color: Color,
    shape: Shape,
    modifier: Modifier,
    danger: Boolean,
) {
    val error = MaterialTheme.colorScheme.error
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(color)
            .heightIn(min = 56.dp)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leadingIcon != null) SettingsIconBox(leadingIcon, danger)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (danger) error else MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) { trailing() }
        }
    }
}

@Composable
private fun SettingsIconBox(icon: ImageVector, danger: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(if (danger) colors.errorContainer else colors.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (danger) colors.onErrorContainer else colors.onSecondaryContainer,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** Trailing read-only value text for a [SettingsRow] (e.g. the currently selected theme). */
@Composable
fun SettingsValue(text: String) {
    if (LocalClassicMaterial.current) {
        Text(text)
        return
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Trailing chevron affordance for a [SettingsRow] that opens another screen or sheet. */
@Composable
fun SettingsChevron() {
    Icon(
        imageVector = Lucide.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
    )
}
