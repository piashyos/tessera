package app.tessera.ui.editor.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import app.tessera.R
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.ui.components.ColorDot
import app.tessera.core.ui.components.NoColorDot
import app.tessera.core.ui.components.TesseraPopup
import app.tessera.core.ui.components.classicPopupBlock
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.accentRoles
import app.tessera.ui.editor.engine.HighlightSelection
import dev.chrisbanes.haze.HazeState

@Composable
fun HighlightMenu(
    expanded: Boolean,
    selection: HighlightSelection,
    onSelect: (HighlightColor?) -> Unit,
    onDismiss: () -> Unit,
    hazeState: HazeState,
    bottomInset: Dp,
) {
    TesseraPopup(
        visible = expanded,
        onDismiss = onDismiss,
        hazeState = hazeState,
        bottomInset = bottomInset,
        clearFocusOnDismiss = false,
    ) {
        Text(
            text = stringResource(R.string.editor_highlight),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = if (LocalClassicMaterial.current) null else FontWeight.SemiBold,
            modifier = Modifier.classicPopupBlock(),
        )
        Row(
            modifier = Modifier.fillMaxWidth().classicPopupBlock(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            NoColorDot(
                selected = selection == HighlightSelection.None,
                label = stringResource(R.string.appearance_color_none),
                onClick = { onSelect(null) },
                animateCheck = true,
            )
            HighlightColor.entries.forEach { color ->
                ColorDot(
                    accent = color.accent(),
                    selected = selection == HighlightSelection.Single(color),
                    onClick = { onSelect(color) },
                    fill = highlightFill(color),
                    content = accentRoles(color.accent()).content,
                    animateCheck = true,
                    outline = if (LocalClassicMaterial.current) MaterialTheme.colorScheme.outline else null,
                )
            }
        }
    }
}
