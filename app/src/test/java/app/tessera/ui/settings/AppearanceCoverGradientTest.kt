package app.tessera.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class AppearanceCoverGradientTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val compact = SettingsState(gradientEnabled = false, grainEnabled = false)

    private fun showAppearance(state: SettingsState, onSetCoverGradient: (Boolean) -> Unit = {}) {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = state.classicMaterial) {
                AppearanceScreen(state = state, onSetCoverGradient = onSetCoverGradient)
            }
        }
    }

    @Test
    fun theRowIsThereWithItsTextAndFollowsTheState() {
        showAppearance(compact.copy(coverGradient = false))

        composeRule.onNodeWithTag(AppearanceCoverGradientRowTag).assertIsDisplayed()
        composeRule.onNodeWithText("Cover gradient").assertIsDisplayed()
        composeRule.onNodeWithText("The photo fades into the page and runs under the top bar").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Cover gradient").assertIsOff()
    }

    @Test
    fun theGradientIsOnByDefault() {
        showAppearance(compact)

        composeRule.onNodeWithContentDescription("Cover gradient").assertIsOn()
    }

    @Test
    fun tappingTheRowSwitchesItOff() {
        val calls = mutableListOf<Boolean>()
        showAppearance(compact) { calls += it }

        composeRule.onNodeWithTag(AppearanceCoverGradientRowTag).performClick()

        assertEquals(listOf(false), calls)
    }

    @Test
    fun theRowStaysInTheClassicDesign() {
        showAppearance(compact.copy(classicMaterial = true))

        composeRule.onNodeWithTag(AppearanceCoverGradientRowTag).assertIsDisplayed()
    }
}
