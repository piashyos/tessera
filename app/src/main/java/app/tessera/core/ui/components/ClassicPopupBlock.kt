package app.tessera.core.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraSpacing

@Composable
fun Modifier.classicPopupBlock(vertical: Dp = TesseraSpacing.sm): Modifier =
    if (LocalClassicMaterial.current) padding(horizontal = TesseraSpacing.lg, vertical = vertical) else this
