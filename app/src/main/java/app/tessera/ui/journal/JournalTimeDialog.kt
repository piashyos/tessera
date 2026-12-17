package app.tessera.ui.journal

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.tessera.R
import app.tessera.core.ui.theme.LocalClassicMaterial

object JournalTimeDialogTags {
    const val Dialog = "journal_time_dialog"
    const val Confirm = "journal_time_dialog_confirm"
    const val Dismiss = "journal_time_dialog_dismiss"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JournalTimeDialog(
    minuteOfDay: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberTimePickerState(minuteOfDay / 60, minuteOfDay % 60, is24Hour = true)
    val classic = LocalClassicMaterial.current
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(JournalTimeDialogTags.Dialog),
        shape = if (classic) AlertDialogDefaults.shape else MaterialTheme.shapes.extraLarge,
        containerColor = if (classic) AlertDialogDefaults.containerColor else MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(stringResource(R.string.journal_time_picker_title)) },
        text = { TimePicker(state) },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(state.hour * 60 + state.minute) },
                modifier = Modifier.testTag(JournalTimeDialogTags.Confirm),
            ) { Text(stringResource(R.string.share_failed_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag(JournalTimeDialogTags.Dismiss)) {
                Text(
                    text = stringResource(R.string.link_cancel),
                    color = if (classic) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}
