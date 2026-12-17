package app.tessera.ui.journal

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.ui.theme.GrainOverlay

data class JournalBackdrop(
    val themeMode: ThemeMode,
    val amoled: Boolean,
    val grainEnabled: Boolean,
    val grainIntensity: Float,
    val grainSize: Int,
    val gradientEnabled: Boolean,
    val motionEnabled: Boolean,
) {
    companion object {
        val None = JournalBackdrop(
            themeMode = ThemeMode.AUTO,
            amoled = false,
            grainEnabled = false,
            grainIntensity = 0f,
            grainSize = 1,
            gradientEnabled = false,
            motionEnabled = false,
        )
    }
}

@Composable
internal fun DayBackdrop(
    backdrop: JournalBackdrop,
    alpha: () -> Float,
    modifier: Modifier = Modifier,
) {
    val dark = backdrop.themeMode.resolveDark(isSystemInDarkTheme())
    val gradient = backdrop.gradientEnabled && !(backdrop.amoled && dark)
    if (!backdrop.grainEnabled && !gradient) return
    GrainOverlay(
        enabled = backdrop.grainEnabled,
        intensity = backdrop.grainIntensity,
        grainSize = backdrop.grainSize,
        gradientEnabled = gradient,
        motionEnabled = backdrop.motionEnabled,
        modifier = modifier.graphicsLayer { this.alpha = alpha() },
    ) {}
}
