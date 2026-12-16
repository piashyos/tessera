package app.tessera.ui.update

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.tessera.R
import app.tessera.core.text.parseReleaseNotes
import app.tessera.core.ui.tessera.TesseraBottomSheet
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.domain.model.AppRelease
import app.tessera.domain.model.AppUpdateState
import app.tessera.domain.model.releaseOrNull

private const val FallbackInstalledVersion = "0.1.0"

@Composable
fun rememberInstalledVersion(): String {
    val context = LocalContext.current
    return remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
            ?: FallbackInstalledVersion
    }
}

@Composable
fun ProvideAppUpdate(
    viewModel: AppUpdateViewModel,
    modifier: Modifier = Modifier,
    installedVersion: String = rememberInstalledVersion(),
    content: @Composable () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val sheetOpen by viewModel.sheetOpen.collectAsState()
    val ui = remember(state, viewModel) { AppUpdateUi(state, viewModel::openSheet) }
    val install = rememberInstallController(viewModel.state, viewModel.sheetOpen)
    CompositionLocalProvider(LocalAppUpdate provides ui) { content() }
    if (sheetOpen && state !is AppUpdateState.None) {
        AppUpdateSheet(
            state = state,
            installedVersion = installedVersion,
            onDismiss = viewModel::closeSheet,
            onDownload = viewModel::startDownload,
            modifier = modifier,
            onCancel = viewModel::cancelDownload,
            onInstall = install.install,
            onAllow = install.requestPermission,
            canInstall = install.canInstall,
        )
    }
}

@Composable
fun AppUpdateSheet(
    state: AppUpdateState,
    installedVersion: String,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
    onCancel: () -> Unit = {},
    onInstall: () -> Unit = {},
    onAllow: () -> Unit = {},
    canInstall: Boolean = true,
) {
    val release = state.releaseOrNull() ?: return
    TesseraBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        header = { Text(stringResource(R.string.update_sheet_title, release.version)) },
    ) {
        Text(
            text = stringResource(R.string.update_sheet_installed, installedVersion, formatSize(release.sizeBytes)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .testTag(AppUpdateTags.Sheet)
                .padding(horizontal = TesseraSpacing.xxl)
                .padding(bottom = TesseraSpacing.md),
        )
        ReleaseNotesSection(release, Modifier.weight(1f, fill = false))
        AnimatedContent(
            targetState = state to canInstall,
            contentKey = { phaseKey(it.first, it.second) },
            transitionSpec = {
                (fadeIn(TesseraMotion.smoothSpring()) togetherWith fadeOut(TesseraMotion.smoothSpring()))
                    .using(SizeTransform(clip = false) { _, _ -> TesseraMotion.smoothSpring() })
            },
            label = "update-sheet-phase",
        ) { (phase, installable) ->
            SheetPhase(phase, phase.releaseOrNull() ?: release, installable, onDownload, onCancel, onInstall, onAllow)
        }
    }
}

private fun phaseKey(state: AppUpdateState, canInstall: Boolean): Any =
    if (state is AppUpdateState.Ready && !canInstall) "ready-permission" else state::class

@Composable
internal fun ReleaseNotesSection(release: AppRelease, modifier: Modifier) {
    val blocks = remember(release.notes) { parseReleaseNotes(release.notes) }
    if (blocks.isEmpty()) return
    val scroll = rememberScrollState()
    ReleaseNotesList(
        blocks = blocks,
        modifier = modifier
            .testTag(AppUpdateTags.Notes)
            .softScrollEdges(scroll)
            .verticalScroll(scroll)
            .padding(horizontal = TesseraSpacing.xxl),
    )
}
