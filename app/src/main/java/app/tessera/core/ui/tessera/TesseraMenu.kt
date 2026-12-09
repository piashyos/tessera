package app.tessera.core.ui.tessera

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.DpOffset

object TesseraMenuTags {
  const val Group = "tessera_menu_group"
}

@Immutable
class TesseraMenuItem(
  val text: String,
  val onClick: () -> Unit,
  val icon: ImageVector? = null,
  val destructive: Boolean = false,
  val testTag: String? = null,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TesseraMenu(
  expanded: Boolean,
  onDismissRequest: () -> Unit,
  groups: List<List<TesseraMenuItem>>,
  modifier: Modifier = Modifier,
  offset: DpOffset = DpOffset.Zero,
) {
  val visibleGroups = groups.filter { it.isNotEmpty() }
  DropdownMenuPopup(
    expanded = expanded,
    onDismissRequest = onDismissRequest,
    modifier = modifier,
    popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(
      dropdownMenuAnchorPosition = MenuAnchorPosition.Below,
      offset = offset,
    ),
  ) {
    visibleGroups.forEachIndexed { groupIndex, items ->
      if (groupIndex > 0) Spacer(Modifier.height(MenuDefaults.GroupSpacing))
      DropdownMenuGroup(
        shapes = MenuDefaults.groupShape(groupIndex, visibleGroups.size),
        modifier = Modifier.testTag(TesseraMenuTags.Group),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
      ) {
        items.forEachIndexed { itemIndex, item ->
          TesseraMenuRow(item, MenuDefaults.itemShape(itemIndex, items.size).shape, onDismissRequest)
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TesseraMenuRow(
  item: TesseraMenuItem,
  shape: Shape,
  onDismissRequest: () -> Unit,
) {
  val error = MaterialTheme.colorScheme.error
  val colors = if (item.destructive) {
    MenuDefaults.itemColors().copy(textColor = error, leadingIconColor = error)
  } else {
    MenuDefaults.itemColors()
  }
  DropdownMenuItem(
    onClick = {
      onDismissRequest()
      item.onClick()
    },
    text = { Text(item.text) },
    shape = shape,
    modifier = if (item.testTag != null) Modifier.testTag(item.testTag) else Modifier,
    leadingIcon = item.icon?.let { icon ->
      { Icon(icon, contentDescription = null, modifier = Modifier.size(MenuDefaults.LeadingIconSize)) }
    },
    colors = colors,
  )
}
