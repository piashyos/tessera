package app.tessera.ui.notes.components

import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.tessera.R
import app.tessera.core.ui.tessera.TesseraDrawerItem
import app.tessera.core.ui.tessera.TesseraDrawerShell
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraShape
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.ui.update.AppUpdateTags
import app.tessera.ui.update.LocalAppUpdate
import app.tessera.ui.update.UpdateVisibility
import app.tessera.domain.model.releaseOrNull
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderPlacement
import app.tessera.domain.model.FolderTreeNode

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
  onUpdateClick: () -> Unit = {},
  onJournalClick: () -> Unit = {},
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
        leadingIcon = { Icon(TesseraIcons.Inbox, contentDescription = null) },
      )
      TesseraDrawerItem(
        label = stringResource(R.string.journal_title),
        selected = false,
        onClick = onJournalClick,
        leadingIcon = { Icon(TesseraIcons.Notebook, contentDescription = null) },
      )
      TesseraDrawerItem(
        label = stringResource(R.string.drawer_pinned),
        selected = selectedSystemKey == "pinned",
        onClick = { onSystemSelect("pinned") },
        leadingIcon = { Icon(TesseraIcons.Pin, contentDescription = null) },
      )
      TesseraDrawerItem(
        label = stringResource(R.string.notes_archive),
        selected = selectedSystemKey == "archive",
        onClick = { onSystemSelect("archive") },
        leadingIcon = { Icon(TesseraIcons.Archive, contentDescription = null) },
      )
      TesseraDrawerItem(
        label = stringResource(R.string.drawer_trash),
        selected = selectedSystemKey == "trash",
        onClick = { onSystemSelect("trash") },
        leadingIcon = { Icon(TesseraIcons.Trash, contentDescription = null) },
      )
      if (showSharedSection) {
        TesseraDrawerItem(
          label = stringResource(R.string.drawer_shared),
          selected = selectedSystemKey == "shared",
          onClick = { onSystemSelect("shared") },
          leadingIcon = { Icon(TesseraIcons.Users, contentDescription = null) },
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
          Icon(TesseraIcons.Plus, contentDescription = stringResource(R.string.folders_create))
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
      UpdateDrawerItem(onUpdateClick)
      TesseraDrawerItem(
        label = stringResource(R.string.settings_title),
        selected = false,
        onClick = onSettingsClick,
        leadingIcon = { Icon(TesseraIcons.Settings, contentDescription = null) },
      )
    },
    screenContent = content,
  )
}

@Composable
private fun UpdateDrawerItem(onClick: () -> Unit) {
  val update = LocalAppUpdate.current
  UpdateVisibility(update.state, Modifier.testTag(AppUpdateTags.DrawerSlot)) { shown ->
    TesseraDrawerItem(
      label = stringResource(R.string.update_available),
      selected = false,
      onClick = {
        onClick()
        update.onOpenSheet()
      },
      leadingIcon = { Icon(TesseraIcons.ArrowUp, contentDescription = null) },
      trailing = { shown.releaseOrNull()?.let { VersionPill(it.version) } },
    )
  }
}

@Composable
private fun VersionPill(version: String) {
  Text(
    text = version,
    style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.onPrimaryContainer,
    maxLines = 1,
    softWrap = false,
    modifier = Modifier
      .testTag(AppUpdateTags.Pill)
      .clip(TesseraShape.pill)
      .background(MaterialTheme.colorScheme.primaryContainer)
      .padding(horizontal = TesseraSpacing.sm, vertical = TesseraSpacing.xs),
  )
}
