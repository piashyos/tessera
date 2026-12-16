package app.tessera.ui.update

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.tessera.R
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.domain.model.AppRelease
import app.tessera.domain.model.AppUpdateState
import app.tessera.domain.model.UpdateFailure

@Composable
fun SheetPhase(
    phase: AppUpdateState,
    release: AppRelease,
    canInstall: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    onAllow: () -> Unit,
) {
    when (phase) {
        AppUpdateState.None -> Unit
        is AppUpdateState.Available -> PhaseColumn { ActionButton(R.string.update_download, AppUpdateTags.Download, onDownload) }
        is AppUpdateState.Downloading -> DownloadingPhase(phase, onCancel)
        is AppUpdateState.Ready ->
            if (canInstall) {
                PhaseColumn { ActionButton(R.string.update_install, AppUpdateTags.Install, onInstall) }
            } else {
                PhaseColumn {
                    PhaseMessage(stringResource(R.string.update_permission_text))
                    ActionButton(R.string.update_permission_allow, AppUpdateTags.Allow, onAllow)
                }
            }

        is AppUpdateState.Failed ->
            PhaseColumn {
                PhaseMessage(failureText(phase.reason, release))
                ActionButton(R.string.update_retry, AppUpdateTags.Retry, onDownload)
            }

        is AppUpdateState.SignatureMismatch ->
            PhaseColumn { PhaseMessage(stringResource(R.string.update_error_signature)) }
    }
}

@Composable
private fun failureText(reason: UpdateFailure, release: AppRelease): String =
    when (reason) {
        UpdateFailure.Network -> stringResource(R.string.update_error_network)
        UpdateFailure.Space -> stringResource(R.string.update_error_space, formatSize(release.sizeBytes))
        UpdateFailure.Corrupt -> stringResource(R.string.update_error_corrupt)
    }

@Composable
private fun PhaseColumn(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TesseraSpacing.xxl)
            .padding(top = TesseraSpacing.lg, bottom = TesseraSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(TesseraSpacing.md),
    ) { content() }
}

@Composable
private fun PhaseMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag(AppUpdateTags.Message),
    )
}

@Composable
private fun ActionButton(label: Int, tag: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.testTag(tag).fillMaxWidth()) { Text(stringResource(label)) }
}

@Composable
private fun DownloadingPhase(phase: AppUpdateState.Downloading, onCancel: () -> Unit) {
    val progress = animateFloatAsState(phase.fraction(), TesseraMotion.smoothSpring(), label = "update-progress")
    PhaseColumn {
        LinearProgressIndicator(
            progress = { progress.value },
            modifier = Modifier.testTag(AppUpdateTags.Progress).fillMaxWidth(),
        )
        Text(
            text = stringResource(R.string.update_progress, formatSize(phase.downloadedBytes), formatSize(phase.totalBytes)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(AppUpdateTags.ProgressText),
        )
        OutlinedButton(onClick = onCancel, modifier = Modifier.testTag(AppUpdateTags.Cancel).fillMaxWidth()) {
            Text(stringResource(R.string.update_cancel))
        }
    }
}
