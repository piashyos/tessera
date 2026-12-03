package app.tessera.ui.settings.components

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Switch
import androidx.compose.ui.unit.height
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.graphics.Shape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicSettingsTilesTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun aToggleTileSwitchesOnATapOnTheWholeTile() {
        var on by mutableStateOf(false)
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
                SettingsGroup {
                    SettingsRow(
                        title = "Flag",
                        checked = on,
                        onCheckedChange = { on = it },
                        trailing = { Switch(checked = on, onCheckedChange = null) },
                    )
                }
            }
        }

        composeRule.onNodeWithText("Flag").performClick()
        assertTrue(on)
        composeRule.onNodeWithText("Flag").performClick()
        assertEquals(false, on)
    }

    @Test
    fun aTileWithoutAnActionHasNoClick() {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
                SettingsGroup {
                    SettingsRow(title = "About", subtitle = "1.0")
                }
            }
        }

        composeRule.onNodeWithText("About")
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
    }

    @Test
    fun aTransitionTileClicks() {
        var clicks by mutableIntStateOf(0)
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
                SettingsGroup {
                    SettingsRow(title = "Open", onClick = { clicks += 1 })
                    SettingsRow(title = "Static")
                }
            }
        }

        composeRule.onNodeWithText("Open").assertHasClickAction().performClick()
        assertEquals(1, clicks)
        composeRule.onNodeWithText("Static")
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Test
    fun aSoleTileIsRoundedOnAllSidesAndTheFirstOfSeveralIsNot() {
        var sole: Shape? = null
        var first: Shape? = null
        var large: Shape? = null
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
                large = MaterialTheme.shapes.large
                sole = classicTileShapes(0 to 1).shape
                first = classicTileShapes(0 to 3).shape
            }
        }

        assertEquals(large, sole)
        assertNotEquals(large, first)
    }

    @Test
    fun aTileWithoutAnActionHasTheSizeAndTextOffsetOfItsNeighbours() {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
                SettingsGroup {
                    SettingsRow(title = "Open", subtitle = "Sub", leadingIcon = Icons.Rounded.Info, onClick = {})
                    SettingsRow(title = "Static", subtitle = "Sub", leadingIcon = Icons.Rounded.Info)
                }
            }
        }

        val open = composeRule.onNodeWithText("Open").getUnclippedBoundsInRoot()
        val static = composeRule.onNodeWithText("Static").getUnclippedBoundsInRoot()
        val openText = composeRule.onNodeWithText("Open", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val staticText = composeRule.onNodeWithText("Static", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(open.height.value, static.height.value, 0.5f)
        assertEquals(64f, static.height.value, 0.5f)
        assertEquals(openText.left.value - open.left.value, staticText.left.value - static.left.value, 0.5f)
    }
}
