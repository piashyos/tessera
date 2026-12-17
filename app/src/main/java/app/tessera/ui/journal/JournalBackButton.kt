package app.tessera.ui.journal

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tessera.R
import app.tessera.core.ui.Haptics
import app.tessera.core.ui.rememberHaptics
import app.tessera.core.ui.tessera.TesseraTopBarIconButton
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.theme.LocalClassicMaterial

internal val LocalJournalBackHaptics = compositionLocalOf<Haptics?> { null }

object JournalBackTags {
    const val Icon = "journal_back_icon"
}

@Composable
internal fun JournalBackButton(
    enabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val classic = LocalClassicMaterial.current
    val ownHaptics = rememberHaptics()
    val haptics = LocalJournalBackHaptics.current ?: ownHaptics
    TesseraTopBarIconButton(
        onClick = {
            if (enabled) {
                haptics.tick()
                onBack()
            }
        },
        contentDescription = stringResource(R.string.editor_back),
        modifier = modifier,
    ) {
        if (classic) {
            Icon(
                imageVector = TesseraIcons.ArrowBack,
                contentDescription = null,
                modifier = Modifier.testTag(JournalBackTags.Icon),
            )
        } else {
            Icon(
                imageVector = TesseraIcons.ChevronLeft,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp).testTag(JournalBackTags.Icon),
            )
        }
    }
}
