package app.tessera.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextStyle
import app.tessera.core.preferences.SerifPlace
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.Inter
import app.tessera.core.ui.theme.LocalSerifOff
import app.tessera.core.ui.theme.PlayfairDisplay
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.ui.theme.serifAt
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class AppearanceSerifTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val compact = SettingsState(gradientEnabled = false, grainEnabled = false)

    private fun showAppearance(state: SettingsState, onSetSerif: (SerifPlace, Boolean) -> Unit = { _, _ -> }) {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = state.classicMaterial) {
                AppearanceScreen(state = state, onSetSerif = onSetSerif)
            }
        }
    }

    @Test
    fun tesseraDesignListsTheThreeSerifPlacesWithTheirState() {
        showAppearance(compact.copy(serifOff = setOf(SerifPlace.EDITOR)))

        composeRule.onNodeWithText("Serif font").assertIsDisplayed()
        SerifPlace.entries.forEach { composeRule.onNodeWithTag(UiTestTags.appearanceSerifRow(it)).assertIsDisplayed() }
        composeRule.onNodeWithContentDescription("Editor").assertIsOff()
        composeRule.onNodeWithContentDescription("Screen titles").assertIsOn()
        composeRule.onNodeWithContentDescription("Side menu").assertIsOn()
    }

    @Test
    fun tappingARowFlipsOnlyThatPlace() {
        val calls = mutableListOf<Pair<SerifPlace, Boolean>>()
        showAppearance(compact.copy(serifOff = setOf(SerifPlace.EDITOR))) { place, enabled -> calls += place to enabled }

        composeRule.onNodeWithTag(UiTestTags.appearanceSerifRow(SerifPlace.DRAWER)).performClick()
        composeRule.onNodeWithTag(UiTestTags.appearanceSerifRow(SerifPlace.EDITOR)).performClick()

        assertEquals(listOf(SerifPlace.DRAWER to false, SerifPlace.EDITOR to true), calls)
    }

    @Test
    fun classicDesignHasNoSerifGroup() {
        showAppearance(compact.copy(classicMaterial = true))

        composeRule.onNodeWithText("Serif font").assertDoesNotExist()
        SerifPlace.entries.forEach { composeRule.onNodeWithTag(UiTestTags.appearanceSerifRow(it)).assertDoesNotExist() }
    }

    @Test
    fun aSwitchedOffPlaceGetsInterWhileTheOthersKeepPlayfair() {
        lateinit var headers: TextStyle
        lateinit var drawer: TextStyle
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalSerifOff provides setOf(SerifPlace.HEADERS)) {
                    headers = MaterialTheme.typography.headlineLarge.serifAt(SerifPlace.HEADERS)
                    drawer = MaterialTheme.typography.headlineMedium.serifAt(SerifPlace.DRAWER)
                }
            }
        }
        composeRule.waitForIdle()

        assertEquals(Inter, headers.fontFamily)
        assertEquals(PlayfairDisplay, drawer.fontFamily)
    }
}
