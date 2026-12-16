package app.tessera.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.settings.components.HiddenSettingsSheetTag
import app.tessera.ui.update.AppUpdateTags
import app.tessera.ui.update.AppUpdateUi
import app.tessera.ui.update.LocalAppUpdate
import app.tessera.ui.update.available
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
class SettingsUpdateHiddenMenuTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var updateOpened = 0

    private fun show(classic: Boolean = false) {
        rule.setContent {
            CompositionLocalProvider(LocalAppUpdate provides AppUpdateUi(available()) { updateOpened++ }) {
                TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                    Surface(Modifier.fillMaxSize()) { SettingsScreen(state = SettingsState()) }
                }
            }
        }
    }

    private fun tapVersion(times: Int) {
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(SettingsVersionRowTag))
        repeat(times) { rule.onNodeWithTag(SettingsVersionRowTag).performClick() }
        rule.waitForIdle()
    }

    private fun sheetShown() =
        rule.onAllNodes(hasTestTag(HiddenSettingsSheetTag)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun tenTapsOnTheVersionOpenTheHiddenSheetWithTheUpdateRowVisible() {
        show()
        tapVersion(10)

        assertEquals(true, sheetShown())
        assertEquals(0, updateOpened)
    }

    @Test
    fun tenTapsOnTheVersionOpenTheHiddenSheetWithTheUpdateRowVisibleInTheClassicDesign() {
        show(classic = true)
        tapVersion(10)

        assertEquals(true, sheetShown())
    }

    @Test
    fun nineTapsOnTheVersionAndOneOnTheUpdateRowDoNotOpenTheHiddenSheet() {
        show()
        tapVersion(9)
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(AppUpdateTags.Row))
        rule.onNodeWithTag(AppUpdateTags.Row).performClick()
        rule.waitForIdle()

        assertFalse(sheetShown())
        assertEquals(1, updateOpened)
    }

    @Test
    fun tapsOnTheUpdateRowDoNotCountTowardsTheHiddenSheet() {
        show()
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(AppUpdateTags.Row))
        repeat(10) { rule.onNodeWithTag(AppUpdateTags.Row).performClick() }
        rule.waitForIdle()

        assertFalse(sheetShown())
        assertEquals(10, updateOpened)
    }

    @Test
    fun theVersionRowStaysSilentForTalkBackNextToTheUpdateRow() {
        show()
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(SettingsVersionRowTag))

        val config = rule.onNodeWithTag(SettingsVersionRowTag).fetchSemanticsNode().config
        assertFalse(SemanticsProperties.Role in config)
        assertFalse(SemanticsActions.OnClick in config)
        assertFalse(SemanticsActions.OnLongClick in config)
    }

    @Test
    fun theVersionRowStaysSilentForTalkBackNextToTheUpdateRowInTheClassicDesign() {
        show(classic = true)
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(SettingsVersionRowTag))

        val config = rule.onNodeWithTag(SettingsVersionRowTag).fetchSemanticsNode().config
        assertFalse(SemanticsProperties.Role in config)
        assertFalse(SemanticsActions.OnClick in config)
        assertFalse(SemanticsActions.OnLongClick in config)
    }
}
