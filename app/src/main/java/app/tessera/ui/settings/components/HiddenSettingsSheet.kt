package app.tessera.ui.settings.components

import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.tessera.R
import app.tessera.core.ui.tessera.TesseraBottomSheet
import app.tessera.ui.settings.labeled
import com.composables.icons.lucide.EyeOff
import com.composables.icons.lucide.Lucide

internal const val HiddenSettingsSheetTag = "hidden-settings-sheet"
internal const val HiddenCoverAttributionRowTag = "hidden-settings-cover-attribution-row"

@Composable
fun HiddenSettingsSheet(
    coverAttributionHidden: Boolean,
    onSetCoverAttributionHidden: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TesseraBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier.testTag(HiddenSettingsSheetTag),
        header = { Text(stringResource(R.string.settings_hidden_title)) },
    ) {
        SettingsRow(
            modifier = Modifier.testTag(HiddenCoverAttributionRowTag),
            leadingIcon = Lucide.EyeOff,
            title = stringResource(R.string.settings_hidden_cover_attribution_title),
            subtitle = stringResource(R.string.settings_hidden_cover_attribution_subtitle),
            checked = coverAttributionHidden,
            onCheckedChange = onSetCoverAttributionHidden,
            trailing = {
                Switch(
                    checked = coverAttributionHidden,
                    onCheckedChange = onSetCoverAttributionHidden,
                    modifier = Modifier.labeled(R.string.settings_hidden_cover_attribution_title),
                )
            },
        )
    }
}
