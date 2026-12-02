package app.tessera.ui.notes.components

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tessera.R
import app.tessera.core.ui.components.classicPopupBlock
import app.tessera.core.ui.components.TesseraInputField
import app.tessera.core.ui.components.TesseraPopup
import app.tessera.core.ui.tessera.EmojiCategory
import app.tessera.core.ui.tessera.EntityIcon
import app.tessera.core.ui.tessera.EntityIconView
import app.tessera.core.ui.tessera.LocalTagAppearances
import app.tessera.core.ui.tessera.LucideIconSet
import app.tessera.core.ui.tessera.TagChipColors
import app.tessera.core.ui.tessera.TesseraChip
import app.tessera.core.ui.tessera.TesseraChipRow
import app.tessera.core.ui.tessera.TesseraDrawerItem
import app.tessera.core.ui.tessera.deviceEmojiCategories
import app.tessera.core.ui.tessera.emojiMatches
import app.tessera.core.ui.tessera.lucideIconLabelRes
import app.tessera.core.ui.tessera.chipColors
import app.tessera.core.ui.tessera.parseEntityIcon
import app.tessera.core.ui.tessera.rememberTagChipColors
import app.tessera.core.ui.tessera.toRaw
import app.tessera.core.ui.theme.AccentColor
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.accentRoles
import app.tessera.core.ui.theme.TesseraSpacing
import dev.chrisbanes.haze.HazeState

/**
 * Glass popup that sets the colour and icon of a tag or a folder (and the name of a folder).
 * Creating a folder, editing one and styling a tag are the same popup: [name] `null` hides the
 * name field (a tag), [showReset] adds "Reset" (a tag and an existing folder).
 *
 * The popup only reports what was chosen — [onSave] gets `(name, colorKey, iconRaw)`; whether the
 * save worked is the caller's business ([nameTaken] shows the error under the name field, and
 * [onNameEdited] tells the caller to hide it again). Swipe, scrim and back close without saving.
 */
@Composable
fun AppearancePopup(
    visible: Boolean,
    title: String,
    name: String?,
    initialColor: String?,
    initialIcon: String?,
    onSave: (name: String, color: String?, icon: String?) -> Unit,
    onDismiss: () -> Unit,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    showReset: Boolean = false,
    nameTaken: Boolean = false,
    onNameEdited: () -> Unit = {},
    // `null` = what the device font can draw (computed once, and only when the popup is first shown); tests and
    // screenshots pass a set so as not to depend on the host font.
    emojiCategories: List<EmojiCategory>? = null,
) {
    var nameText by remember(visible, name) { mutableStateOf(name.orEmpty()) }
    var color by remember(visible, initialColor) { mutableStateOf(AccentColor.fromKey(initialColor)) }
    var icon by remember(visible, initialIcon) { mutableStateOf(parseEntityIcon(initialIcon)) }
    // The emoji set is not computed before the first show, and stays through the fade-out: the tab row and the grid
    // must not change while the card leaves. The tab and the category follow the opening (not `visible`), so
    // they are not reset on the frames of the close either; a new opening starts from the icon again.
    var shown by remember { mutableStateOf(false) }
    var wasVisible by remember { mutableStateOf(false) }
    var opening by remember { mutableIntStateOf(0) }
    if (visible && !wasVisible) opening++
    wasVisible = visible
    if (visible) shown = true
    val categories = emojiCategories ?: if (shown) deviceEmojiCategories else emptyList()
    var emojiTabChosen by remember(opening, initialIcon) { mutableStateOf(icon is EntityIcon.Emoji) }
    // A font that draws no emoji at all leaves nothing to pick: no tab row, icons only.
    val emojiTab = emojiTabChosen && categories.isNotEmpty()
    var categoryIndex by remember(opening, initialIcon) {
        val emoji = (icon as? EntityIcon.Emoji)?.text
        mutableStateOf(categories.indexOfFirst { c -> emoji != null && c.emojis.any { emojiMatches(it, emoji) } }.coerceAtLeast(0))
    }
    // The saved emoji the set does not have stays in the grid as long as the popup is open, whatever is picked meanwhile.
    val extraEmoji = remember(opening, initialIcon, categories) {
        (parseEntityIcon(initialIcon) as? EntityIcon.Emoji)?.text
            ?.takeIf { saved -> categories.none { c -> c.emojis.any { emojiMatches(it, saved) } } }
    }
    // A key this version does not know (written by a newer one) reads as "none" here; saving without
    // touching the field must hand it back unchanged, not erase it.
    var colorTouched by remember(visible, initialColor) { mutableStateOf(false) }
    var iconTouched by remember(visible, initialIcon) { mutableStateOf(false) }
    val canSave = name == null || nameText.trim().isNotBlank()
    val submit: () -> Unit = {
        if (canSave) {
            onSave(
                nameText.trim(),
                if (colorTouched) color?.key else initialColor,
                if (iconTouched) icon?.toRaw() else initialIcon,
            )
        }
    }

    TesseraPopup(
        visible = visible,
        onDismiss = onDismiss,
        hazeState = hazeState,
        modifier = modifier,
        footer = {
            if (LocalClassicMaterial.current) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.folders_cancel))
                }
            } else {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.folders_cancel))
                }
            }
            Button(
                onClick = submit,
                enabled = canSave,
                modifier = if (LocalClassicMaterial.current) Modifier else Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.folders_save))
            }
        },
    ) {
        Row(modifier = Modifier.classicPopupBlock(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = if (LocalClassicMaterial.current) null else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (showReset) {
                TextButton(
                    onClick = {
                        color = null
                        icon = null
                        colorTouched = true
                        iconTouched = true
                    },
                ) {
                    Text(stringResource(R.string.appearance_reset))
                }
            }
        }
        if (name != null) {
            Column(modifier = Modifier.classicPopupBlock(), verticalArrangement = Arrangement.spacedBy(TesseraSpacing.xs)) {
                TesseraInputField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        onNameEdited()
                    },
                    placeholder = stringResource(R.string.folders_new_hint),
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    imeAction = ImeAction.Done,
                    onImeAction = submit,
                )
                if (nameTaken) {
                    Text(
                        text = stringResource(R.string.folders_name_taken),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = TesseraSpacing.lg),
                    )
                }
            }
        }

        SectionLabel(R.string.appearance_color)
        // 40 dp slots around 32 dp dots: the 8 dp visual step (TesseraSpacing.sm) with a touch target that is not tiny.
        // Opens scrolled so that the saved colour is in view (the 11 slots are wider than the card).
        val slotPx = with(LocalDensity.current) { dotSlotSize().toPx() }.toInt()
        val colorScroll = rememberScrollState(initial = slotPx * ((AccentColor.fromKey(initialColor)?.ordinal ?: -1) + 1))
        Row(modifier = Modifier.horizontalScroll(colorScroll).classicPopupBlock()) {
            NoColorDot(
                selected = color == null,
                label = stringResource(if (name == null) R.string.appearance_color_auto else R.string.appearance_color_none),
                onClick = {
                    color = null
                    colorTouched = true
                },
            )
            AccentColor.entries.forEach { accent ->
                ColorDot(
                    accent = accent,
                    selected = color == accent,
                    onClick = {
                        color = accent
                        colorTouched = true
                    },
                )
            }
        }

        SectionLabel(R.string.appearance_icon)
        val iconTint = color?.chipColors()?.content ?: MaterialTheme.colorScheme.onSurfaceVariant
        if (categories.isNotEmpty()) {
            TesseraChipRow(
                chips = listOf(
                    TesseraChip(TabIcons, stringResource(R.string.appearance_tab_icons), !emojiTab),
                    TesseraChip(TabEmoji, stringResource(R.string.appearance_emoji), emojiTab),
                ),
                onChipClick = { emojiTabChosen = it == TabEmoji },
                contentPadding = if (LocalClassicMaterial.current) PaddingValues(horizontal = TesseraSpacing.lg, vertical = TesseraSpacing.sm) else PaddingValues(0.dp),
            )
        }
        val noIconCell: @Composable (Modifier) -> Unit = { cellModifier ->
            IconCell(
                modifier = cellModifier,
                selected = icon == null,
                label = stringResource(R.string.appearance_icon_none),
                onClick = {
                    icon = null
                    iconTouched = true
                },
            ) {
                Icon(Icons.Rounded.Block, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            }
        }
        if (!emojiTab) {
            IconGrid(
                listOf(noIconCell) + LucideIconSet.map { cell ->
                    { cellModifier: Modifier ->
                        IconCell(
                            modifier = cellModifier,
                            selected = (icon as? EntityIcon.Vector)?.key == cell.key,
                            label = stringResource(lucideIconLabelRes(cell.key)),
                            onClick = {
                                icon = cell
                                iconTouched = true
                            },
                        ) {
                            EntityIconView(cell, tint = iconTint, size = 22.dp)
                        }
                    }
                },
            )
        } else {
            // Category slots scroll like the colour row; the picked category's sample sits on a secondaryContainer disc.
            // Opens scrolled to the picked category, like the colour row.
            Row(modifier = Modifier.horizontalScroll(rememberScrollState(initial = slotPx * categoryIndex)).classicPopupBlock()) {
                categories.forEachIndexed { index, category ->
                    DotSlot(selected = index == categoryIndex, label = stringResource(category.label), onClick = { categoryIndex = index }) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(if (index == categoryIndex) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            EntityIconView(EntityIcon.Emoji(category.emojis.first()), tint = iconTint, size = 22.dp)
                        }
                    }
                }
            }
            val shown = categories[categoryIndex].emojis
            IconGrid(
                listOf(noIconCell) + listOfNotNull(extraEmoji).plus(shown).map { emoji ->
                    { cellModifier: Modifier ->
                        IconCell(
                            modifier = cellModifier,
                            selected = (icon as? EntityIcon.Emoji)?.text?.let { emojiMatches(it, emoji) } == true,
                            label = emoji,
                            onClick = {
                                icon = EntityIcon.Emoji(emoji)
                                iconTouched = true
                            },
                        ) {
                            EntityIconView(EntityIcon.Emoji(emoji), tint = iconTint, size = 22.dp)
                        }
                    }
                },
            )
        }

        if (name == null) {
            Box(Modifier.classicPopupBlock()) { TagPreview(tag = title.removePrefix("#"), color = color, icon = icon) }
        } else {
            Box(Modifier.classicPopupBlock()) { FolderPreview(name = nameText.trim(), color = color, icon = icon) }
        }

    }
}

@Composable
private fun SectionLabel(@StringRes res: Int) {
    Text(
        text = stringResource(res),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.classicPopupBlock(),
    )
}

@Composable
private fun ColorDot(accent: AccentColor, selected: Boolean, onClick: () -> Unit) {
    val colors = accent.chipColors()
    if (LocalClassicMaterial.current) {
        val roles = accentRoles(accent)
        DotSlot(selected = selected, label = stringResource(colorLabelRes(accent)), onClick = onClick) {
            Box(
                modifier = Modifier
                    .size(ClassicDotSize)
                    .clip(CircleShape)
                    .background(roles.accent)
                    .then(if (selected) Modifier.border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary), CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = roles.onAccent, modifier = Modifier.size(18.dp))
            }
        }
        return
    }
    DotSlot(selected = selected, label = stringResource(colorLabelRes(accent)), onClick = onClick) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(colors.container)
                .border(BorderStroke(1.5.dp, colors.content), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.content, modifier = Modifier.size(18.dp))
        }
    }
}

/** "No colour": an outlined dot with a diagonal. */
@Composable
private fun NoColorDot(selected: Boolean, label: String, onClick: () -> Unit) {
    val outline = MaterialTheme.colorScheme.outline
    val classic = LocalClassicMaterial.current
    DotSlot(selected = selected, label = label, onClick = onClick) {
        Box(
            modifier = Modifier
                .size(if (classic) ClassicDotSize else 32.dp)
                .clip(CircleShape)
                .border(BorderStroke(1.5.dp, outline), CircleShape)
                .drawBehind {
                    val inset = size.minDimension * 0.22f
                    drawLine(
                        color = outline,
                        start = Offset(inset, size.height - inset),
                        end = Offset(size.width - inset, inset),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun DotSlot(selected: Boolean, label: String, onClick: () -> Unit, dot: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(dotSlotSize())
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { dot() }
}

/**
 * A FlowRow, not a lazy grid: a lazy grid inside the popup's scrolling column would scroll against the swipe-to-close.
 * As many 44 dp cells per row as fit (7 on a wide card, 6 at 360 dp), sharing the width evenly (no dead strip
 * on the right); the last row is topped up with empty cells so its items stand in the columns above.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IconGrid(cells: List<@Composable (Modifier) -> Unit>) {
    val cell = if (LocalClassicMaterial.current) ClassicSlotSize else 44.dp
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().classicPopupBlock()) {
        val columns = maxOf(1, (maxWidth / cell).toInt())
        FlowRow(modifier = Modifier.fillMaxWidth(), maxItemsInEachRow = columns) {
            cells.forEach { it(Modifier.weight(1f)) }
            repeat((columns - cells.size % columns) % columns) {
                Spacer(Modifier.weight(1f).height(cell))
            }
        }
    }
}

private val ClassicDotSize = 40.dp
private val ClassicSlotSize = 48.dp

@Composable
private fun dotSlotSize() = if (LocalClassicMaterial.current) ClassicSlotSize else 40.dp

private const val TabIcons = "icons"
private const val TabEmoji = "emoji"

@Composable
private fun IconCell(modifier: Modifier, selected: Boolean, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    if (LocalClassicMaterial.current) {
        Box(modifier = modifier.height(ClassicSlotSize), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(ClassicSlotSize)
                    .clip(CircleShape)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(ClassicDotSize)
                        .clip(CircleShape)
                        .then(if (selected) Modifier.border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary), CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) { content() }
            }
        }
        return
    }
    Box(modifier = modifier.height(44.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}


/** The tag chip as it will look in the filter row; no colour means the hash colour, whatever is stored now. */
@Composable
private fun TagPreview(tag: String, color: AccentColor?, icon: EntityIcon?) {
    CompositionLocalProvider(LocalTagAppearances provides emptyMap()) {
        val colors: TagChipColors = color?.chipColors() ?: rememberTagChipColors(tag)
        if (LocalClassicMaterial.current) {
            val label = if (icon != null) tag else "#$tag"
            FilterChip(
                selected = false,
                onClick = {},
                modifier = Modifier
                    .clearAndSetSemantics { contentDescription = label }
                    .focusProperties { canFocus = false },
                label = { Text(label) },
                leadingIcon = if (icon != null) {
                    { EntityIconView(icon, tint = colors.accent, size = 18.dp) }
                } else {
                    { Box(Modifier.size(18.dp).background(colors.accent, CircleShape)) }
                },
            )
            return@CompositionLocalProvider
        }
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(colors.container)
                .heightIn(min = 32.dp)
                .padding(start = if (icon != null) TesseraSpacing.sm else TesseraSpacing.lg, end = TesseraSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.sm),
        ) {
            if (icon != null) EntityIconView(icon, tint = colors.content, size = 16.dp)
            Text(
                text = if (icon != null) tag else "#$tag",
                style = MaterialTheme.typography.labelLarge,
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The folder row as it will look in the drawer. */
@Composable
private fun FolderPreview(name: String, color: AccentColor?, icon: EntityIcon?) {
    if (LocalClassicMaterial.current) {
        val label = name.ifEmpty { stringResource(R.string.folders_new_hint) }
        TesseraDrawerItem(
            label = label,
            selected = false,
            onClick = {},
            modifier = Modifier
                .clearAndSetSemantics { contentDescription = label }
                .focusProperties { canFocus = false },
            leadingIcon = {
                val classicTint = color?.chipColors()?.accent ?: LocalContentColor.current
                if (icon != null) {
                    EntityIconView(icon, tint = classicTint, size = 24.dp)
                } else {
                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = classicTint)
                }
            },
        )
        return
    }
    val tint = color?.chipColors()?.content ?: MaterialTheme.colorScheme.onSurface
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = TesseraSpacing.md, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.md),
        ) {
            if (icon != null) {
                EntityIconView(icon, tint = tint, size = 18.dp)
            } else {
                Icon(Icons.Rounded.Folder, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Text(
                text = name.ifEmpty { stringResource(R.string.folders_new_hint) },
                style = MaterialTheme.typography.bodyMedium,
                color = if (name.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@StringRes
private fun colorLabelRes(accent: AccentColor): Int = when (accent) {
    AccentColor.Red -> R.string.color_red
    AccentColor.Orange -> R.string.color_orange
    AccentColor.Yellow -> R.string.color_yellow
    AccentColor.Green -> R.string.color_green
    AccentColor.Teal -> R.string.color_teal
    AccentColor.Blue -> R.string.color_blue
    AccentColor.Indigo -> R.string.color_indigo
    AccentColor.Purple -> R.string.color_purple
    AccentColor.Pink -> R.string.color_pink
    AccentColor.Brown -> R.string.color_brown
}
