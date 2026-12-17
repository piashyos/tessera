package app.tessera.ui.journal.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tessera.R
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.tessera.tesseraGlass
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraElevation
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraShape
import app.tessera.core.ui.theme.tesseraGlassShadow
import app.tessera.core.ui.theme.tesseraShadow
import dev.chrisbanes.haze.HazeState

object JournalCreateButtonTags {
    const val Button = "journal_create_button"
}

@Composable
internal fun JournalCreateButton(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(TesseraMotion.snappySpring()) + scaleIn(TesseraMotion.snappySpring(), initialScale = 0.6f),
        exit = fadeOut(TesseraMotion.snappySpring()) + scaleOut(TesseraMotion.snappySpring(), targetScale = 0.6f),
    ) {
        val description = stringResource(R.string.journal_entry_create)
        if (LocalClassicMaterial.current) {
            ExtendedFloatingActionButton(
                onClick = onClick,
                icon = { Icon(TesseraIcons.Plus, contentDescription = description) },
                text = { Text(stringResource(R.string.journal_entry_create_extended)) },
                modifier = Modifier.testTag(JournalCreateButtonTags.Button),
            )
        } else {
            val fabColor = MaterialTheme.colorScheme.primaryContainer
            val glass = hazeState != null
            Surface(
                onClick = onClick,
                color = if (glass) Color.Transparent else fabColor,
                contentColor = contentColorFor(fabColor),
                shape = TesseraShape.fab,
                modifier = Modifier
                    .semantics { role = Role.Button }
                    .size(52.dp)
                    .then(
                        if (glass) {
                            Modifier.tesseraGlassShadow(TesseraElevation.Level3, TesseraShape.fab)
                        } else {
                            Modifier.tesseraShadow(TesseraElevation.Level3, shape = TesseraShape.fab)
                        },
                    )
                    .testTag(JournalCreateButtonTags.Button),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize().tesseraGlass(hazeState, fabColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(TesseraIcons.Plus, contentDescription = description)
                }
            }
        }
    }
}
