package app.tessera.ui.notes.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tessera.R
import app.tessera.core.ui.components.TesseraPopup
import app.tessera.core.ui.tessera.TesseraDialog
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.core.ui.components.classicPopupBlock
import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import com.composables.icons.lucide.Folder as FolderIcon
import dev.chrisbanes.haze.HazeState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff

/**
 * Glass-styled modal for moving a note into a folder. Each folder row can be
 * deleted in place (with a confirmation dialog); "No folder" detaches the note.
 */
@Composable
fun FolderPickerPopup(
    visible: Boolean,
    folders: List<Folder>,
    onPick: (FolderId?) -> Unit,
    onDismiss: () -> Unit,
    hazeState: HazeState,
    onDeleteFolder: (FolderId) -> Unit = {},
) {
    val subfolderIndent = if (LocalClassicMaterial.current) TesseraSpacing.lg else TesseraSpacing.xl
    var pendingDelete by remember(visible) { mutableStateOf<Folder?>(null) }

    TesseraPopup(
        visible = visible,
        onDismiss = onDismiss,
        hazeState = hazeState,
    ) {
        Text(
            text = stringResource(R.string.note_action_move),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = if (LocalClassicMaterial.current) null else FontWeight.SemiBold,
            modifier = Modifier.classicPopupBlock(),
        )
        FolderPickerRow(
            icon = Icons.Rounded.FolderOff,
            label = stringResource(R.string.folder_picker_none),
            onClick = { onPick(null); onDismiss() },
        )
        folders.forEach { folder ->
            FolderPickerRow(
                icon = Icons.Rounded.Folder,
                label = folder.name,
                onClick = { onPick(folder.id); onDismiss() },
                onDelete = { pendingDelete = folder },
                indent = if (folder.parentId != null) subfolderIndent else 0.dp,
            )
        }
    }

    pendingDelete?.let { folder ->
        TesseraDialog(
            onDismissRequest = { pendingDelete = null },
            title = stringResource(R.string.folders_delete_confirm_title),
            text = stringResource(R.string.folders_delete_confirm_message, folder.name),
            confirmLabel = stringResource(R.string.folders_delete),
            onConfirm = {
                onDeleteFolder(folder.id)
                pendingDelete = null
            },
            dismissLabel = stringResource(R.string.folders_cancel),
            destructive = true,
        )
    }
}

@Composable
private fun FolderPickerRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
    indent: Dp = 0.dp,
) {
    if (LocalClassicMaterial.current) {
        ListItem(
            headlineContent = { Text(label) },
            leadingContent = { Icon(imageVector = icon, contentDescription = null) },
            trailingContent = onDelete?.let { delete ->
                {
                    IconButton(onClick = delete) {
                        Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.folders_delete))
                    }
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(onClick = onClick).padding(start = indent),
        )
        return
    }
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp + indent, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.folders_delete),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
