package app.tessera.ui.editor.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.tessera.R
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.text.notedoc.ListType
import app.tessera.core.text.notedoc.Mark
import app.tessera.core.text.notedoc.ParagraphKind
import app.tessera.ui.editor.engine.FormatState
import app.tessera.ui.editor.engine.ParagraphFormat

/**
 * IME-anchored formatting bar that replaces the old `MarkdownToolbar`. A horizontally-scrollable 48dp row of 36dp toggle buttons grouped by
 * function, with thin [outlineVariant] separators between groups. Active formats render on
 * a `secondaryContainer` pill.
 *
 * Emits [RichBodyActions] — the trailing overflow button anchors the [MarkdownFormatMenu] (paragraph / headings)
 * Material 3 dropdown. The buttons read [formatState]; undo/redo follow `canUndo`/`canRedo`.
 */
@Composable
fun EditorFormatBar(
  actions: RichBodyActions?,
  modifier: Modifier = Modifier,
  menuExpanded: Boolean = false,
  onToggleMenu: () -> Unit = {},
  formatState: FormatState = FormatState.Empty,
  /** The link button: the screen opens its [LinkPopup]. */
  onLinkClick: () -> Unit = {},
  onHighlightClick: () -> Unit = {},
) {
  val classic = LocalClassicMaterial.current
  val fs = formatState
  val kind = ((fs.paragraph as? ParagraphFormat.Single)?.kind)
  fun marked(m: Mark) = m in fs.marks
  fun isList(type: ListType) = (kind as? ParagraphKind.ListItem)?.type == type
  // Layout: [undo][redo] are pinned at the start and [⋯] at the end — the panic action and the
  // overflow menu must never hide inside the horizontal scroll. Only the format groups scroll.
  Row(
    modifier = if (classic) modifier else modifier.height(48.dp).padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = if (classic) Arrangement.Start else Arrangement.spacedBy(2.dp),
  ) {
    // Pinned: [↶][↷]
    FormatToggle(TesseraIcons.Undo, R.string.toolbar_undo, active = false, toggle = false, enabled = fs.canUndo) { actions?.undo() }
    FormatToggle(TesseraIcons.Redo, R.string.toolbar_redo, active = false, toggle = false, enabled = fs.canRedo) { actions?.redo() }
    GroupSeparator()

    Row(
      modifier = Modifier
        .weight(1f, fill = false)
        .horizontalScroll(rememberScrollState()),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = if (classic) Arrangement.Start else Arrangement.spacedBy(2.dp),
    ) {
      // The lists come first so they are in the frame of a phone, then marks, headings, indents, blocks.
      FormatToggle(TesseraIcons.ListChecks, R.string.toolbar_checklist, isList(ListType.Check)) { actions?.toggleTaskList() }
      FormatToggle(TesseraIcons.ListBulleted, R.string.toolbar_bullet, isList(ListType.Bullet)) { actions?.toggleBulletList() }
      FormatToggle(if (classic) TesseraIcons.Notes else TesseraIcons.ListMinus, R.string.editor_list_dash, isList(ListType.Dash)) { actions?.toggleDashList() }
      FormatToggle(TesseraIcons.ListOrdered, R.string.toolbar_ordered, isList(ListType.Number)) { actions?.toggleOrderedList() }
      GroupSeparator()
      FormatToggle(TesseraIcons.Bold, R.string.toolbar_bold, marked(Mark.Bold)) { actions?.toggleBold() }
      FormatToggle(TesseraIcons.Italic, R.string.toolbar_italic, marked(Mark.Italic)) { actions?.toggleItalic() }
      FormatToggle(TesseraIcons.Underline, R.string.toolbar_underline, marked(Mark.Underline)) { actions?.toggleUnderline() }
      FormatToggle(TesseraIcons.Strikethrough, R.string.toolbar_strikethrough, marked(Mark.Strike)) { actions?.toggleStrikethrough() }
      FormatToggle(TesseraIcons.Link, R.string.editor_link, active = fs.link != null, enabled = fs.canLink, onClick = onLinkClick)
      FormatToggle(TesseraIcons.Highlight, R.string.editor_highlight, active = fs.highlightActive, enabled = fs.canHighlight, onClick = onHighlightClick)
      GroupSeparator()
      FormatToggle(TesseraIcons.Heading1, R.string.toolbar_h1, kind == ParagraphKind.Title) { actions?.toggleHeading1() }
      FormatToggle(TesseraIcons.Heading2, R.string.toolbar_h2, kind == ParagraphKind.Heading) { actions?.toggleHeading2() }
      GroupSeparator()
      FormatToggle(TesseraIcons.IndentIncrease, R.string.editor_indent, active = false, toggle = false, enabled = fs.canIndent) { actions?.indent() }
      FormatToggle(TesseraIcons.IndentDecrease, R.string.editor_outdent, active = false, toggle = false, enabled = fs.canOutdent) { actions?.outdent() }
      GroupSeparator()
      FormatToggle(TesseraIcons.Quote, R.string.toolbar_quote, kind == ParagraphKind.Quote) { actions?.toggleQuote() }
      FormatToggle(TesseraIcons.Code, R.string.toolbar_code, kind == ParagraphKind.Mono) { actions?.toggleCode() }
      FormatToggle(TesseraIcons.Minus, R.string.toolbar_divider, active = false, toggle = false) { actions?.insertHorizontalRule() }
      GroupSeparator()
      FormatToggle(TesseraIcons.Table, R.string.toolbar_table, active = false, toggle = false) { actions?.insertTable() }
      FormatToggle(TesseraIcons.Image, R.string.toolbar_image, active = false, toggle = false) { actions?.onInsertImage() }
      FormatToggle(TesseraIcons.Camera, R.string.toolbar_camera, active = false, toggle = false) { actions?.onCaptureImage() }
    }

    GroupSeparator()
    // Pinned: [⋯] — toggles the block-format panel the caller renders directly above this bar.
    FormatToggle(TesseraIcons.MoreHorizontal, R.string.toolbar_more, active = menuExpanded, onClick = onToggleMenu)
  }
}

@Composable
private fun RowScope.GroupSeparator() {
  if (LocalClassicMaterial.current) {
    VerticalDivider(
      modifier = Modifier
        .padding(horizontal = 4.dp)
        .height(24.dp)
        .align(Alignment.CenterVertically),
    )
    return
  }
  Box(
    Modifier
      .padding(horizontal = 4.dp)
      .width(1.dp)
      .height(24.dp)
      .align(Alignment.CenterVertically)
      .background(MaterialTheme.colorScheme.outlineVariant),
  )
}

@Composable
internal fun FormatToggle(
  icon: ImageVector,
  contentDescriptionRes: Int,
  active: Boolean,
  enabled: Boolean = true,
  toggle: Boolean = true,
  onClick: () -> Unit,
) {
  if (LocalClassicMaterial.current) {
    if (!toggle) {
      IconButton(onClick = onClick, enabled = enabled) {
        Icon(imageVector = icon, contentDescription = stringResource(contentDescriptionRes))
      }
      return
    }
    IconToggleButton(
      checked = active,
      onCheckedChange = { onClick() },
      enabled = enabled,
    ) {
      Icon(imageVector = icon, contentDescription = stringResource(contentDescriptionRes))
    }
    return
  }
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(8.dp),
    color = if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
    contentColor = if (active) {
      MaterialTheme.colorScheme.onSecondaryContainer
    } else {
      MaterialTheme.colorScheme.onSurfaceVariant
    }.copy(alpha = if (enabled) 1f else 0.38f),
    modifier = Modifier
      .size(36.dp)
      .semantics { selected = active },
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        imageVector = icon,
        contentDescription = stringResource(contentDescriptionRes),
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFBF4)
@Composable
private fun EditorFormatBarLightPreview() {
  TesseraTheme(darkTheme = false, dynamicColor = false) {
    Box(Modifier.padding(8.dp)) {
      EditorFormatBar(
        actions = null,
      )
    }
  }
}

@Preview(
  showBackground = true,
  backgroundColor = 0xFF101116,
  uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun EditorFormatBarDarkPreview() {
  TesseraTheme(darkTheme = true, dynamicColor = false) {
    Box(Modifier.padding(8.dp)) {
      EditorFormatBar(actions = null)
    }
  }
}
