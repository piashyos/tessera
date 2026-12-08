package app.tessera.ui.settings

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.tessera.R
import app.tessera.core.preferences.SerifPlace
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.preferences.ThemeStyle
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.ui.theme.serifAt
import app.tessera.ui.settings.components.ClassicTileGap
import app.tessera.ui.settings.components.SettingsChevron
import app.tessera.ui.settings.components.SettingsGroup
import app.tessera.ui.settings.components.SettingsRow
import app.tessera.ui.settings.components.classicTileShapes
import app.tessera.ui.settings.components.settingsTileColor
import app.tessera.ui.settings.components.ThemePickerSheet
import com.composables.icons.lucide.Blend
import com.composables.icons.lucide.Grip
import com.composables.icons.lucide.Heading
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.PanelLeft
import com.composables.icons.lucide.PenLine
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.SunMoon
import com.composables.icons.lucide.Waves
import kotlin.math.roundToInt

/** Everything about how the app looks: theme, background gradient and its animation, film grain. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    state: SettingsState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onSelectThemeMode: (ThemeMode) -> Unit = {},
    onSetClassicMaterial: (Boolean) -> Unit = {},
    onSetDynamicColor: (Boolean) -> Unit = {},
    onSelectPalette: (ThemePalette) -> Unit = {},
    onSelectStyle: (ThemeStyle) -> Unit = {},
    onSetAmoled: (Boolean) -> Unit = {},
    onSetGradientEnabled: (Boolean) -> Unit = {},
    onSetBackgroundMotionEnabled: (Boolean) -> Unit = {},
    onSetGrainEnabled: (Boolean) -> Unit = {},
    onSetGrainIntensity: (Float) -> Unit = {},
    onSetGrainSize: (Int) -> Unit = {},
    onSetSerif: (SerifPlace, Boolean) -> Unit = { _, _ -> },
    onSetCoverGradient: (Boolean) -> Unit = {},
) {
    var showThemeSheet by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val classic = LocalClassicMaterial.current

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag(UiTestTags.AppearanceRoot)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = if (classic) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_appearance),
                        style = if (classic) LocalTextStyle.current else MaterialTheme.typography.headlineLarge.serifAt(SerifPlace.HEADERS),
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag(UiTestTags.AppearanceBack),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = if (classic) {
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    )
                } else {
                    TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    )
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = TesseraSpacing.xxxl),
        ) {
            item {
                SettingsGroup(first = true) {
                    SettingsRow(
                        modifier = Modifier.testTag(UiTestTags.AppearanceClassicRow),
                        leadingIcon = Lucide.Sparkles,
                        title = stringResource(R.string.settings_classic_material_title),
                        subtitle = stringResource(R.string.settings_classic_material_subtitle),
                        checked = state.classicMaterial,
                        onCheckedChange = onSetClassicMaterial,
                        trailing = {
                            Switch(
                                checked = state.classicMaterial,
                                onCheckedChange = if (classic) null else onSetClassicMaterial,
                                modifier = if (classic) Modifier else Modifier.labeled(R.string.settings_classic_material_title),
                            )
                        },
                    )
                    SettingsRow(
                        modifier = Modifier.testTag(UiTestTags.AppearanceThemeRow),
                        leadingIcon = Lucide.SunMoon,
                        title = stringResource(R.string.settings_theme_sheet_title),
                        subtitle = themeChoiceLabel(state.themeMode),
                        onClick = { showThemeSheet = true },
                        trailing = { SettingsChevron() },
                    )
                    RevealVisibility(visible = !state.classicMaterial) {
                        Column(verticalArrangement = Arrangement.spacedBy(ClassicTileGap)) {
                            SettingsRow(
                                modifier = Modifier.testTag(UiTestTags.AppearanceGradientRow),
                                leadingIcon = Lucide.Blend,
                                title = stringResource(R.string.settings_gradient_title),
                                subtitle = stringResource(R.string.settings_gradient_subtitle),
                                checked = state.gradientEnabled,
                                onCheckedChange = onSetGradientEnabled,
                                trailing = {
                                    Switch(
                                        checked = state.gradientEnabled,
                                        onCheckedChange = onSetGradientEnabled,
                                        modifier = Modifier.labeled(R.string.settings_gradient_title),
                                    )
                                },
                            )
                            RevealVisibility(visible = state.gradientEnabled) {
                                SettingsRow(
                                    modifier = Modifier.testTag(UiTestTags.AppearanceMotionRow),
                                    leadingIcon = Lucide.Waves,
                                    title = stringResource(R.string.settings_background_motion_title),
                                    subtitle = stringResource(R.string.settings_background_motion_subtitle),
                                    checked = state.backgroundMotionEnabled,
                                    onCheckedChange = onSetBackgroundMotionEnabled,
                                    trailing = {
                                        Switch(
                                            checked = state.backgroundMotionEnabled,
                                            onCheckedChange = onSetBackgroundMotionEnabled,
                                            modifier = Modifier.labeled(R.string.settings_background_motion_title),
                                        )
                                    },
                                )
                            }
                            SettingsRow(
                                modifier = Modifier.testTag(UiTestTags.AppearanceGrainRow),
                                leadingIcon = Lucide.Grip,
                                title = stringResource(R.string.settings_grain_title),
                                subtitle = stringResource(R.string.settings_grain_subtitle),
                                checked = state.grainEnabled,
                                onCheckedChange = onSetGrainEnabled,
                                trailing = {
                                    Switch(
                                        checked = state.grainEnabled,
                                        onCheckedChange = onSetGrainEnabled,
                                        modifier = Modifier.labeled(R.string.settings_grain_title),
                                    )
                                },
                            )
                            RevealVisibility(visible = state.grainEnabled) {
                                Column(verticalArrangement = Arrangement.spacedBy(ClassicTileGap)) {
                                    GrainIntensityRow(
                                        label = stringResource(R.string.settings_grain_intensity),
                                        value = state.grainIntensity,
                                        onValueChange = onSetGrainIntensity,
                                    )
                                    GrainIntensityRow(
                                        label = stringResource(R.string.settings_grain_size),
                                        value = state.grainSize.toFloat(),
                                        onValueChange = { onSetGrainSize(it.roundToInt()) },
                                        valueRange = 1f..4f,
                                        steps = 2,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                RevealVisibility(visible = !state.classicMaterial) {
                    SettingsGroup(label = stringResource(R.string.settings_serif_section)) {
                        SerifRow(SerifPlace.EDITOR, Lucide.PenLine, R.string.settings_serif_editor, R.string.settings_serif_editor_subtitle, state, onSetSerif)
                        SerifRow(SerifPlace.HEADERS, Lucide.Heading, R.string.settings_serif_headers, R.string.settings_serif_headers_subtitle, state, onSetSerif)
                        SerifRow(SerifPlace.DRAWER, Lucide.PanelLeft, R.string.settings_serif_drawer, R.string.settings_serif_drawer_subtitle, state, onSetSerif)
                    }
                }
            }
            item {
                SettingsGroup(modifier = Modifier.padding(top = TesseraSpacing.xxl)) {
                    SettingsRow(
                        modifier = Modifier.testTag(AppearanceCoverGradientRowTag),
                        leadingIcon = Lucide.Image,
                        title = stringResource(R.string.settings_cover_gradient_title),
                        subtitle = stringResource(R.string.settings_cover_gradient_subtitle),
                        checked = state.coverGradient,
                        onCheckedChange = onSetCoverGradient,
                        trailing = {
                            Switch(
                                checked = state.coverGradient,
                                onCheckedChange = onSetCoverGradient,
                                modifier = Modifier.labeled(R.string.settings_cover_gradient_title),
                            )
                        },
                    )
                }
            }
        }
    }

    if (showThemeSheet) {
        ThemePickerSheet(
            selected = state.themeMode,
            dynamicColor = state.dynamicColor,
            selectedPalette = state.themePalette,
            selectedStyle = state.themeStyle,
            amoled = state.amoled,
            classic = state.classicMaterial,
            onSelectTheme = onSelectThemeMode,
            onToggleDynamic = onSetDynamicColor,
            onSelectPalette = onSelectPalette,
            onSelectStyle = onSelectStyle,
            onToggleAmoled = onSetAmoled,
            onDismiss = { showThemeSheet = false },
        )
    }
}

internal const val AppearanceCoverGradientRowTag = "appearance-cover-gradient-row"

@Composable
private fun RevealVisibility(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(TesseraMotion.smoothSpring()) + fadeIn(TesseraMotion.smoothSpring()),
        exit = shrinkVertically(TesseraMotion.smoothSpring()) + fadeOut(TesseraMotion.smoothSpring()),
    ) { content() }
}

@Composable
private fun SerifRow(
    place: SerifPlace,
    icon: ImageVector,
    @StringRes title: Int,
    @StringRes subtitle: Int,
    state: SettingsState,
    onSetSerif: (SerifPlace, Boolean) -> Unit,
) {
    val enabled = place !in state.serifOff
    SettingsRow(
        modifier = Modifier.testTag(UiTestTags.appearanceSerifRow(place)),
        leadingIcon = icon,
        title = stringResource(title),
        subtitle = stringResource(subtitle),
        checked = enabled,
        onCheckedChange = { onSetSerif(place, it) },
        trailing = {
            Switch(
                checked = enabled,
                onCheckedChange = { onSetSerif(place, it) },
                modifier = Modifier.labeled(title),
            )
        },
    )
}

/** Names a row's Switch for TalkBack (the Switch is its own node, apart from the row's text). */
@Composable
internal fun Modifier.labeled(@StringRes title: Int): Modifier {
    val label = stringResource(title)
    return semantics { contentDescription = label }
}

/**
 * Labelled slider for the film-grain overlay (intensity, size). Tracks the drag locally for a smooth thumb and only
 * persists on release (via [Slider.onValueChangeFinished]) so it doesn't spam DataStore mid-drag.
 * Re-seeds from [value] when the persisted value changes elsewhere.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GrainIntensityRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
) {
    var sliderValue by remember(value) { mutableStateOf(value) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(classicTileShapes(null).shape)
            .background(settingsTileColor)
            .padding(horizontal = TesseraSpacing.lg, vertical = TesseraSpacing.sm),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = sliderValue,
            onValueChange = { sliderValue = it },
            onValueChangeFinished = { onValueChange(sliderValue) },
            valueRange = valueRange,
            steps = steps,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFBF4)
@Composable
private fun AppearanceLightPreview() {
    TesseraTheme(darkTheme = false, dynamicColor = false) {
        AppearanceScreen(state = SettingsState())
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF101116, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AppearanceDarkPreview() {
    TesseraTheme(darkTheme = true, dynamicColor = false) {
        AppearanceScreen(state = SettingsState())
    }
}
