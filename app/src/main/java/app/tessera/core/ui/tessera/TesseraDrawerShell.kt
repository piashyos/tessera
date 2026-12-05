package app.tessera.core.ui.tessera

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.tessera.core.preferences.SerifPlace
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.core.ui.theme.serifAt

object TesseraDrawerItemTags {
  fun row(label: String) = "tessera_drawer_item_$label"
}

@Composable
fun TesseraDrawerShell(
  drawerState: DrawerState,
  header: @Composable () -> Unit,
  content: @Composable ColumnScope.() -> Unit,
  modifier: Modifier = Modifier,
  footer: @Composable ColumnScope.() -> Unit = {},
  contentScrollState: ScrollState? = null,
  screenContent: @Composable () -> Unit,
) {
  ModalNavigationDrawer(
    drawerState = drawerState,
    modifier = modifier,
    drawerContent = {
      if (LocalClassicMaterial.current) {
        ClassicDrawerSheet(drawerState, header, content, footer, contentScrollState)
        return@ModalNavigationDrawer
      }
      ModalDrawerSheet(
        drawerState = drawerState,
        modifier = Modifier.width(304.dp),
        drawerContainerColor = MaterialTheme.colorScheme.surface,
      ) {
        Column(modifier = Modifier.fillMaxSize()) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .windowInsetsPadding(WindowInsets.statusBars)
              .padding(
                top = TesseraSpacing.sm,
                start = TesseraSpacing.xxl,
                end = TesseraSpacing.lg,
                bottom = TesseraSpacing.lg,
              ),
          ) {
            ProvideTextStyle(MaterialTheme.typography.headlineMedium.serifAt(SerifPlace.DRAWER)) { header() }
          }
          Column(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth()
              .then(if (contentScrollState != null) Modifier.verticalScroll(contentScrollState) else Modifier)
              .padding(horizontal = TesseraSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TesseraSpacing.xs),
            content = content,
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(TesseraSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TesseraSpacing.xs),
          ) { footer() }
        }
      }
    },
    content = screenContent,
  )
}

@Composable
private fun ClassicDrawerSheet(
  drawerState: DrawerState,
  header: @Composable () -> Unit,
  content: @Composable ColumnScope.() -> Unit,
  footer: @Composable ColumnScope.() -> Unit,
  contentScrollState: ScrollState?,
) {
  ModalDrawerSheet(drawerState = drawerState) {
    Column(modifier = Modifier.fillMaxSize()) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 56.dp)
          .padding(NavigationDrawerItemDefaults.ItemPadding)
          .padding(horizontal = TesseraSpacing.lg),
        contentAlignment = Alignment.CenterStart,
      ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
          ProvideTextStyle(MaterialTheme.typography.titleSmall) { header() }
        }
      }
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .then(if (contentScrollState != null) Modifier.verticalScroll(contentScrollState) else Modifier),
        content = content,
      )
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Column(modifier = Modifier.fillMaxWidth(), content = footer)
    }
  }
}

@Composable
fun TesseraDrawerItem(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  leadingIcon: (@Composable () -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
  indentLevel: Int = 0,
  containerColor: Color? = null,
  pillModifier: Modifier = Modifier,
  interactionSource: MutableInteractionSource? = null,
) {
  if (LocalClassicMaterial.current) {
    NavigationDrawerItem(
      label = { Text(label) },
      selected = selected,
      onClick = onClick,
      modifier = modifier
        .testTag(TesseraDrawerItemTags.row(label))
        .padding(start = (indentLevel * 16).dp)
        .padding(NavigationDrawerItemDefaults.ItemPadding)
        .then(pillModifier),
      colors = if (containerColor != null) {
        NavigationDrawerItemDefaults.colors(unselectedContainerColor = containerColor)
      } else {
        NavigationDrawerItemDefaults.colors()
      },
      icon = leadingIcon?.let { icon -> { Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) { icon() } } },
      badge = trailing,
      interactionSource = interactionSource,
    )
    return
  }
  val background = if (selected) MaterialTheme.colorScheme.secondaryContainer else containerColor ?: Color.Transparent
  val textColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                  else MaterialTheme.colorScheme.onSurface
  Row(
    modifier = modifier
      .testTag(TesseraDrawerItemTags.row(label))
      .fillMaxWidth()
      .padding(start = (indentLevel * 40).dp)
      .then(pillModifier)
      .clip(RoundedCornerShape(24.dp))
      .background(background)
      .clickable(interactionSource = interactionSource, indication = LocalIndication.current, onClick = onClick)
      .padding(horizontal = TesseraSpacing.lg, vertical = TesseraSpacing.md),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.md),
  ) {
    if (leadingIcon != null) {
      Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        leadingIcon()
      }
    }
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge,
      color = textColor,
      modifier = Modifier.weight(1f),
    )
    if (trailing != null) {
      Spacer(modifier = Modifier.width(TesseraSpacing.sm))
      trailing()
    }
  }
}
