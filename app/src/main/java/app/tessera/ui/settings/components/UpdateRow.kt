package app.tessera.ui.settings.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tessera.R
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.domain.model.AppUpdateState
import app.tessera.ui.update.AppUpdateTags
import app.tessera.ui.update.AppUpdateUi
import app.tessera.ui.update.UpdateVisibility
import app.tessera.ui.update.fraction
import app.tessera.ui.update.updateRowSubtitle

@Composable
fun UpdateRow(update: AppUpdateUi, modifier: Modifier = Modifier) {
    UpdateVisibility(update.state, modifier.testTag(AppUpdateTags.RowSlot)) { shown ->
        Column(modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(ClassicTileGap))
            AnimatedContent(
                targetState = shown,
                contentKey = { it::class },
                transitionSpec = {
                    (fadeIn(TesseraMotion.smoothSpring()) togetherWith fadeOut(TesseraMotion.smoothSpring()))
                        .using(SizeTransform(clip = false) { _, _ -> TesseraMotion.smoothSpring() })
                },
                label = "update-row-state",
            ) { state ->
                SettingsRow(
                    modifier = Modifier.testTag(AppUpdateTags.Row),
                    leadingIcon = TesseraIcons.ArrowUp,
                    title = stringResource(R.string.update_available),
                    subtitle = updateRowSubtitle(state),
                    onClick = update.onOpenSheet,
                    trailing = { UpdateRowTrailing(state) },
                )
            }
        }
    }
}

@Composable
private fun UpdateRowTrailing(state: AppUpdateState) {
    if (state is AppUpdateState.Downloading) {
        CircularProgressIndicator(
            progress = { state.fraction() },
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        SettingsChevron()
    }
}
