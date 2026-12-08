package app.tessera.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.settings.components.HiddenCoverAttributionRowTag
import app.tessera.ui.settings.components.HiddenSettingsSheetTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class SettingsHiddenMenuTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(classic: Boolean = false, hidden: Boolean = false, onSet: (Boolean) -> Unit = {}) {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                Surface(Modifier.fillMaxSize()) {
                    SettingsScreen(state = SettingsState(coverAttributionHidden = hidden), onSetCoverAttributionHidden = onSet)
                }
            }
        }
    }

    private fun tapVersion(times: Int) {
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(SettingsVersionRowTag))
        repeat(times) { rule.onNodeWithTag(SettingsVersionRowTag).performClick() }
        rule.waitForIdle()
    }

    private fun sheetShown() = rule.onAllNodesWithTagCount(HiddenSettingsSheetTag) > 0

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTagCount(tag: String) =
        onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size

    @Test
    fun nineTapsOnTheVersionDoNotOpenTheHiddenSheet() {
        show()
        tapVersion(9)

        assertFalse(sheetShown())
        rule.onNodeWithText("Hidden settings").assertDoesNotExist()
    }

    @Test
    fun tenTapsOnTheVersionOpenTheHiddenSheet() {
        show()
        tapVersion(10)

        assertEquals(true, sheetShown())
        rule.onNodeWithText("Hidden settings").assertExists()
        rule.onNodeWithText("Hide Unsplash credit").assertExists()
        rule.onNodeWithText("Photo credit on the note cover").assertExists()
    }

    @Test
    fun tenTapsOpenItInTheClassicDesignToo() {
        show(classic = true)
        tapVersion(10)

        assertEquals(true, sheetShown())
        rule.onNodeWithText("Hide Unsplash credit").assertExists()
    }

    @Test
    fun nineTapsDoNotOpenItInTheClassicDesign() {
        show(classic = true)
        tapVersion(9)

        assertFalse(sheetShown())
    }

    @Test
    fun theSwitchReportsTrueWhenTappedAndFollowsTheState() {
        val calls = mutableListOf<Boolean>()
        show { calls += it }
        tapVersion(10)

        rule.onNodeWithContentDescription("Hide Unsplash credit").assertIsOff()
        rule.onNodeWithContentDescription("Hide Unsplash credit").performClick()
        rule.onNodeWithTag(HiddenCoverAttributionRowTag).performClick()

        assertEquals(listOf(true, true), calls)
    }

    @Test
    fun theSwitchIsOnWhenTheCreditIsHidden() {
        show(hidden = true)
        tapVersion(10)

        rule.onNodeWithContentDescription("Hide Unsplash credit").assertIsOn()
    }

    @Test
    fun theVersionRowGivesNothingAwayToTalkBack() {
        show()
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(SettingsVersionRowTag))

        val row = rule.onNodeWithTag(SettingsVersionRowTag)
        row.assertHasNoClickAction()
        val config = row.fetchSemanticsNode().config
        assertFalse(SemanticsProperties.Role in config)
        assertFalse(SemanticsActions.OnClick in config)
        assertFalse(SemanticsActions.OnLongClick in config)
    }

    @Test
    fun theVersionRowGivesNothingAwayInTheClassicDesignEither() {
        show(classic = true)
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(SettingsVersionRowTag))

        val config = rule.onNodeWithTag(SettingsVersionRowTag).fetchSemanticsNode().config
        assertFalse(SemanticsProperties.Role in config)
        assertFalse(SemanticsActions.OnClick in config)
    }
}

