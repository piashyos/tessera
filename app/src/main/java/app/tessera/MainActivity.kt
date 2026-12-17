package app.tessera

import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import app.tessera.core.preferences.UserPreferences
import app.tessera.core.util.CurrentActivityHolder
import app.tessera.core.ui.theme.GrainOverlay
import app.tessera.core.ui.theme.LocalSerifOff
import app.tessera.ui.editor.LocalCoverAttributionHidden
import app.tessera.ui.editor.LocalCoverGradient
import app.tessera.core.ui.theme.TesseraTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.first

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject
    lateinit var currentActivityHolder: CurrentActivityHolder

    @Inject
    lateinit var userPreferences: UserPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        super.onCreate(savedInstanceState)
        // Drop the OS-enforced translucent scrim behind the gesture nav bar so the app background
        // (and its grain) shows through — the area under the nav pill is fully transparent.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            // Seed with the last known theme (not null/AUTO) so a recreation — e.g. after a system
            // dark-mode or window-size change — keeps the user's theme instead of flashing to the
            // system default while DataStore re-emits.
            val themeMode by produceState(
                initialValue = userPreferences.cachedThemeMode,
                userPreferences,
            ) {
                userPreferences.themeMode.collect { value = it }
            }
            LaunchedEffect(userPreferences) { userPreferences.journalViewMode.first() }
            val dynamicColor by produceState(
                initialValue = userPreferences.cachedDynamicColor,
                userPreferences,
            ) {
                userPreferences.dynamicColor.collect { value = it }
            }
            val themePalette by produceState(
                initialValue = userPreferences.cachedThemePalette,
                userPreferences,
            ) {
                userPreferences.themePalette.collect { value = it }
            }
            val themeStyle by produceState(
                initialValue = userPreferences.cachedThemeStyle,
                userPreferences,
            ) {
                userPreferences.themeStyle.collect { value = it }
            }
            val amoled by produceState(
                initialValue = userPreferences.cachedAmoled,
                userPreferences,
            ) {
                userPreferences.amoled.collect { value = it }
            }
            val grainEnabled by produceState(
                initialValue = userPreferences.cachedGrainEnabled,
                userPreferences,
            ) {
                userPreferences.grainEnabled.collect { value = it }
            }
            val grainIntensity by produceState(
                initialValue = userPreferences.cachedGrainIntensity,
                userPreferences,
            ) {
                userPreferences.grainIntensity.collect { value = it }
            }
            val grainSize by produceState(
                initialValue = userPreferences.cachedGrainSize,
                userPreferences,
            ) {
                userPreferences.grainSize.collect { value = it }
            }
            val gradientEnabled by produceState(
                initialValue = userPreferences.cachedGradientEnabled,
                userPreferences,
            ) {
                userPreferences.gradientEnabled.collect { value = it }
            }
            val backgroundMotionEnabled by produceState(
                initialValue = userPreferences.cachedBackgroundMotionEnabled,
                userPreferences,
            ) {
                userPreferences.backgroundMotionEnabled.collect { value = it }
            }
            val serifOff by produceState(
                initialValue = userPreferences.cachedSerifOff,
                userPreferences,
            ) {
                userPreferences.serifOff.collect { value = it }
            }
            val coverGradient by produceState(
                initialValue = userPreferences.cachedCoverGradient,
                userPreferences,
            ) {
                userPreferences.coverGradient.collect { value = it }
            }
            val coverAttributionHidden by produceState(
                initialValue = userPreferences.cachedCoverAttributionHidden,
                userPreferences,
            ) {
                userPreferences.coverAttributionHidden.collect { value = it }
            }
            val classic = rememberClassicMaterial(userPreferences)

            // Keep status/navigation bar icon tint in sync with the active theme. With
            // edge-to-edge the bars are transparent, so we only flip light/dark icons:
            // dark icons on a light theme, light icons on a dark theme.
            val resolvedDark = themeMode.resolveDark(isSystemInDarkTheme())
            val view = LocalView.current
            LaunchedEffect(resolvedDark) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !resolvedDark
                controller.isAppearanceLightNavigationBars = !resolvedDark
            }

            TesseraTheme(
                themeMode = themeMode,
                classic = classic,
                dynamicColor = if (classic) true else dynamicColor,
                palette = themePalette,
                style = themeStyle,
                amoled = amoled,
            ) {
                GrainOverlay(
                    enabled = grainEnabled && !classic,
                    intensity = grainIntensity,
                    grainSize = grainSize,
                    // AMOLED black stays pure: no gradient behind it.
                    gradientEnabled = gradientEnabled && !classic && !(amoled && resolvedDark),
                    motionEnabled = backgroundMotionEnabled,
                ) {
                    CompositionLocalProvider(
                        LocalSerifOff provides serifOff,
                        LocalCoverGradient provides coverGradient,
                        LocalCoverAttributionHidden provides coverAttributionHidden,
                    ) { TesseraApp() }
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            window.decorView.dispatchConfigurationChanged(newConfig)
        }
    }

    override fun onResume() {
        super.onResume()
        currentActivityHolder.activity = this
    }

    override fun onDestroy() {
        if (currentActivityHolder.activity === this) {
            currentActivityHolder.activity = null
        }
        super.onDestroy()
    }
}
