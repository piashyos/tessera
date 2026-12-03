package app.tessera.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.preferences.ThemeStyle
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.settings.components.ThemePickerSheet
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class AppearanceClassicTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun showAppearance(
        state: SettingsState,
        classicTheme: Boolean = false,
        onSetClassic: (Boolean) -> Unit = {},
    ) {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classicTheme) {
                AppearanceScreen(state = state, onSetClassicMaterial = onSetClassic)
            }
        }
    }

    @Test
    fun classicHidesBackgroundRows() {
        showAppearance(SettingsState(classicMaterial = true))

        composeRule.onNodeWithTag(UiTestTags.AppearanceClassicRow).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.AppearanceThemeRow).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.AppearanceGradientRow).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.AppearanceMotionRow).assertDoesNotExist()
        composeRule.onNodeWithTag(UiTestTags.AppearanceGrainRow).assertDoesNotExist()
    }

    @Test
    fun classicSwitchIsOn() {
        showAppearance(SettingsState(classicMaterial = true))

        composeRule.onNodeWithContentDescription("Classic Material You").assertIsOn()
    }

    @Test
    fun notClassicKeepsBackgroundRows() {
        showAppearance(SettingsState(classicMaterial = false))

        composeRule.onNodeWithTag(UiTestTags.AppearanceClassicRow).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.AppearanceGradientRow).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.AppearanceGrainRow).assertIsDisplayed()
    }

    @Test
    fun clickingRowTogglesClassic() {
        var received: Boolean? = null
        showAppearance(SettingsState(classicMaterial = false)) { received = it }

        composeRule.onNodeWithTag(UiTestTags.AppearanceClassicRow).performClick()

        assertEquals(true, received)
    }

    @Test
    fun theClassicTileTogglesOnATapAndIsTheOnlyToggleInTheRow() {
        var received: Boolean? = null
        showAppearance(SettingsState(classicMaterial = true), classicTheme = true) { received = it }

        composeRule.onNodeWithTag(UiTestTags.AppearanceClassicRow).performClick()
        assertEquals(false, received)

        composeRule.onAllNodes(
            isToggleable() and hasAnyAncestor(hasTestTag(UiTestTags.AppearanceClassicRow)),
            useUnmergedTree = true,
        ).assertCountEquals(0)
        composeRule.onAllNodes(isToggleable() and hasTestTag(UiTestTags.AppearanceClassicRow)).assertCountEquals(1)
        composeRule.onNodeWithTag(UiTestTags.AppearanceClassicRow)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assertIsOn()
    }

    private fun showSheet(classic: Boolean, dynamicColor: Boolean) {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                ThemePickerSheet(
                    selected = ThemeMode.AUTO,
                    dynamicColor = dynamicColor,
                    selectedPalette = ThemePalette.Default,
                    selectedStyle = ThemeStyle.Default,
                    amoled = false,
                    classic = classic,
                    onSelectTheme = {},
                    onToggleDynamic = {},
                    onSelectPalette = {},
                    onSelectStyle = {},
                    onToggleAmoled = {},
                    onDismiss = {},
                )
            }
        }
    }

    @Test
    fun classicSheetShowsStylesWithoutPalettesAmoledOrDynamic() {
        showSheet(classic = true, dynamicColor = false)

        composeRule.onNodeWithContentDescription("Tonal Spot").assertExists()
        composeRule.onNodeWithContentDescription("Warm").assertDoesNotExist()
        composeRule.onNodeWithText("True black").assertDoesNotExist()
        composeRule.onNodeWithText("Dynamic color").assertDoesNotExist()
        composeRule.onNodeWithText("Aa").assertDoesNotExist()
    }

    @Test
    fun regularSheetWithoutDynamicShowsPalettes() {
        showSheet(classic = false, dynamicColor = false)

        composeRule.onNodeWithContentDescription("Warm").assertExists()
        composeRule.onNodeWithContentDescription("Tonal Spot").assertDoesNotExist()
        composeRule.onNodeWithText("True black").assertExists()
        composeRule.onNodeWithText("Dynamic color").assertExists()
        composeRule.onNodeWithText("Aa").assertExists()
    }
}
