package app.tessera.ui.update

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.tessera.R
import app.tessera.domain.model.AppUpdateState

data class AppUpdateUi(
    val state: AppUpdateState,
    val onOpenSheet: () -> Unit,
)

val LocalAppUpdate = compositionLocalOf { AppUpdateUi(AppUpdateState.None) {} }

object AppUpdateTags {
    const val Row = "update-row"
    const val RowSlot = "update-row-slot"
    const val DrawerSlot = "update-drawer-slot"
    const val Pill = "update-pill"
    const val Sheet = "update-sheet"
    const val Notes = "update-notes"
    const val Download = "update-download"
    const val Cancel = "update-cancel"
    const val Install = "update-install"
    const val Allow = "update-allow"
    const val Retry = "update-retry"
    const val Progress = "update-progress"
    const val ProgressText = "update-progress-text"
    const val Message = "update-message"
}

fun AppUpdateState.Downloading.fraction(): Float =
    if (verifying) 1f else if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f

fun AppUpdateState.Downloading.percent(): Int = (fraction() * 100).toInt()

@Composable
fun rememberLastVisible(state: AppUpdateState): AppUpdateState {
    val holder = remember { LastVisible(state) }
    if (state !is AppUpdateState.None) holder.value = state
    return holder.value
}

private class LastVisible(var value: AppUpdateState)

@Composable
fun formatSize(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

@Composable
fun updateRowSubtitle(state: AppUpdateState): String =
    when (state) {
        AppUpdateState.None -> ""
        is AppUpdateState.Available -> stringResource(R.string.update_row_subtitle, state.release.version, formatSize(state.release.sizeBytes))
        is AppUpdateState.Downloading -> stringResource(R.string.update_row_downloading, state.percent())
        is AppUpdateState.Ready -> stringResource(R.string.update_row_ready)
        is AppUpdateState.Failed -> stringResource(R.string.update_row_failed)
        is AppUpdateState.SignatureMismatch -> stringResource(R.string.update_row_signature)
    }
