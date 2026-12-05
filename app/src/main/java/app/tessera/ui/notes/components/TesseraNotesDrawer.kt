package app.tessera.ui.notes.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.tessera.R
import app.tessera.core.ui.tessera.TesseraDrawerItem
import app.tessera.core.ui.tessera.TesseraDrawerShell
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderPlacement
import app.tessera.domain.model.FolderTreeNode
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Settings

@Composable
fun TesseraNotesDrawer(
  drawerState: DrawerState,
  folderTree: List<FolderTreeNode>,
  selectedFolderId: FolderId?,
  selectedSystemKey: String,
  showSharedSection: Boolean,
  onSystemSelect: (String) -> Unit,
  onFolderSelect: (FolderId?) -> Unit,
  onCreateRootFolder: () -> Unit,
  onCreateSubfolder: (FolderId) -> Unit,
  onDeleteFolder: (FolderId) -> Unit,
  onSettingsClick: () -> Unit,
  onEditFolder: (FolderId) -> Unit = {},
  onReorderFolder: (FolderPlacement) -> Unit = {},
  reorderTick: Int = 0,
  content: @Composable () -> Unit,
) {
  val scrollState = rememberScrollState()
  TesseraDrawerShell(
    drawerState = drawerState,
    contentScrollState = scrollState,
    header = { Text(stringResource(R.string.app_name)) },
    content = {
      TesseraDrawerItem(
        label = stringResource(R.string.folders_all_notes),
        selected = selectedSystemKey == "all" && selectedFolderId == null,
        onClick = { onSystemSelect("all"); onFolderSelect(null) },
        leadingIcon = { Icon(Icons.Rounded.Inbox, contentDescription = null) },
      )
      TesseraDrawerItem(
        label = stringResource(R.string.drawer_pinned),
        selected = selectedSystemKey == "pinned",
        onClick = { onSystemSelect("pinned") },
        leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
      )
      TesseraDrawerItem(
        label = stringResource(R.string.notes_archive),
        selected = selectedSystemKey == "archive",
        onClick = { onSystemSelect("archive") },
        leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null) },
      )
      TesseraDrawerItem(
        label = stringResource(R.string.drawer_trash),
        selected = selectedSystemKey == "trash",
        onClick = { onSystemSelect("trash") },
        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
      )
      if (showSharedSection) {
        TesseraDrawerItem(
          label = stringResource(R.string.drawer_shared),
          selected = selectedSystemKey == "shared",
          onClick = { onSystemSelect("shared") },
          leadingIcon = { Icon(Icons.Rounded.Group, contentDescription = null) },
        )
      }
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .then(
            if (LocalClassicMaterial.current) {
              Modifier
                .padding(NavigationDrawerItemDefaults.ItemPadding)
                .padding(start = TesseraSpacing.lg)
            } else {
              Modifier.padding(
                top = TesseraSpacing.xl,
                start = TesseraSpacing.lg,
                end = TesseraSpacing.sm,
                bottom = TesseraSpacing.xs,
              )
            },
          ),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val classic = LocalClassicMaterial.current
        Text(
          text = stringResource(R.string.drawer_folders_section),
          style = if (classic) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelSmall,
          color = if (classic) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onCreateRootFolder) {
          Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.folders_create))
        }
      }
      DrawerFolderList(
        folderTree = folderTree,
        selectedFolderId = selectedFolderId,
        reorderTick = reorderTick,
        onFolderSelect = onFolderSelect,
        onEditFolder = onEditFolder,
        onCreateSubfolder = onCreateSubfolder,
        onDeleteFolder = onDeleteFolder,
        onReorderFolder = onReorderFolder,
        drawerOpen = drawerState.targetValue != DrawerValue.Closed,
        scrollState = scrollState,
      )
      Spacer(modifier = Modifier.padding(TesseraSpacing.xs))
    },
    footer = {
      TesseraDrawerItem(
        label = stringResource(R.string.settings_title),
        selected = false,
        onClick = onSettingsClick,
        leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
      )
    },
    screenContent = content,
  )
}
