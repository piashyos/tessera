package app.tessera.ui.editor.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.ui.theme.AccentColor
import app.tessera.core.ui.theme.accentRoles

internal fun HighlightColor.accent(): AccentColor = when (this) {
    HighlightColor.Purple -> AccentColor.Purple
    HighlightColor.Pink -> AccentColor.Pink
    HighlightColor.Orange -> AccentColor.Orange
    HighlightColor.Mint -> AccentColor.Teal
    HighlightColor.Blue -> AccentColor.Blue
}

@Composable
internal fun highlightFill(color: HighlightColor): Color = accentRoles(color.accent()).container

@Composable
internal fun highlightFills(): List<Color> = HighlightColor.entries.map { highlightFill(it) }
