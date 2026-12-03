package app.tessera.ui.settings

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.core.app.ApplicationProvider
import app.tessera.R
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class AppearanceRevealTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val state = mutableStateOf(SettingsState(gradientEnabled = false, grainEnabled = false))
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val intensity = context.getString(R.string.settings_grain_intensity)
    private val serifSection = context.getString(R.string.settings_serif_section)

    private fun showAppearance(initial: SettingsState) {
        state.value = initial
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                AppearanceScreen(state = state.value)
            }
        }
    }

    private fun update(change: (SettingsState) -> SettingsState) {
        composeRule.runOnIdle { state.value = change(state.value) }
    }

    private fun frames(count: Int) = repeat(count) {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun settle() = composeRule.mainClock.advanceTimeBy(1000)

    private fun serifTop(): Dp = composeRule.onNodeWithText(serifSection).getUnclippedBoundsInRoot().top

    @Test
    fun grainSlidersGrowInAfterTheToggleAndShrinkAwayAfterItIsOff() {
        showAppearance(SettingsState(gradientEnabled = false, grainEnabled = false))
        val collapsedTop = serifTop()
        composeRule.onNodeWithText(intensity).assertDoesNotExist()

        update { it.copy(grainEnabled = true) }
        frames(10)
        val midTop = serifTop()
        composeRule.onNodeWithText(intensity).assertExists()
        settle()
        val fullTop = serifTop()
        assertTrue("grew from the first frame", midTop > collapsedTop)
        assertTrue("still growing after ten frames", midTop < fullTop)

        update { it.copy(grainEnabled = false) }
        frames(10)
        val shrinkingTop = serifTop()
        composeRule.onNodeWithText(intensity).assertExists()
        assertTrue("shrinking", shrinkingTop < fullTop)
        settle()
        composeRule.onNodeWithText(intensity).assertDoesNotExist()
        assertEquals(collapsedTop, serifTop())
    }

    @Test
    fun motionRowGrowsInAfterTheGradientToggleAndShrinksAway() {
        showAppearance(SettingsState(gradientEnabled = false, grainEnabled = false))
        val collapsedTop = serifTop()
        composeRule.onNodeWithTag(UiTestTags.AppearanceMotionRow).assertDoesNotExist()

        update { it.copy(gradientEnabled = true) }
        frames(10)
        val midTop = serifTop()
        composeRule.onNodeWithTag(UiTestTags.AppearanceMotionRow).assertExists()
        settle()
        val fullTop = serifTop()
        assertTrue(midTop > collapsedTop)
        assertTrue(midTop < fullTop)

        update { it.copy(gradientEnabled = false) }
        frames(10)
        composeRule.onNodeWithTag(UiTestTags.AppearanceMotionRow).assertExists()
        settle()
        composeRule.onNodeWithTag(UiTestTags.AppearanceMotionRow).assertDoesNotExist()
        assertEquals(collapsedTop, serifTop())
    }

    private fun gradientRow() = composeRule.onNodeWithTag(UiTestTags.AppearanceGradientRow)

    private fun grainRow() = composeRule.onNodeWithTag(UiTestTags.AppearanceGrainRow)

    @Test
    fun classicToggleCollapsesTheBackgroundRowsAndSerifGroupAndGrowsThemBack() {
        showAppearance(SettingsState(gradientEnabled = true, grainEnabled = true))
        gradientRow().assertIsDisplayed()

        update { it.copy(classicMaterial = true) }
        frames(10)
        gradientRow().assertExists()
        composeRule.onNodeWithText(serifSection).assertExists()
        settle()
        gradientRow().assertDoesNotExist()
        grainRow().assertDoesNotExist()
        composeRule.onNodeWithText(serifSection).assertDoesNotExist()

        update { it.copy(classicMaterial = false) }
        frames(3)
        val growingTop = gradientRow().getUnclippedBoundsInRoot().top
        settle()
        gradientRow().assertIsDisplayed()
        assertNotEquals(gradientRow().getUnclippedBoundsInRoot().top, growingTop)
        composeRule.onNodeWithText(serifSection).assertIsDisplayed()
    }

    @Test
    fun savedVisibleRowsStandAtTheirFullSizeOnTheFirstFrame() {
        showAppearance(SettingsState(gradientEnabled = true, grainEnabled = true))
        composeRule.onNodeWithText(intensity).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.AppearanceMotionRow).assertIsDisplayed()
        val firstFrameTop = serifTop()
        settle()
        assertEquals(serifTop(), firstFrameTop)
    }
}
