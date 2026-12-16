package app.tessera.ui.update

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.domain.model.AppUpdateState

@Composable
fun UpdateVisibility(
    state: AppUpdateState,
    modifier: Modifier = Modifier,
    content: @Composable (AppUpdateState) -> Unit,
) {
    val shown = rememberLastVisible(state)
    AnimatedVisibility(
        visible = state !is AppUpdateState.None,
        modifier = modifier,
        enter = expandVertically(TesseraMotion.smoothSpring()) + fadeIn(TesseraMotion.smoothSpring()),
        exit = shrinkVertically(TesseraMotion.smoothSpring()) + fadeOut(TesseraMotion.smoothSpring()),
    ) {
        content(shown)
    }
}
