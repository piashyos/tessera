package app.tessera.ui.settings.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class SettingsTilesTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun inTheTesseraDesignTheRowsOfAGroupAreSeparateTilesWithTheClassicGap() {
        var gap = 0f
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = false) {
                gap = ClassicTileGap.value
                SettingsGroup(label = "General") {
                    SettingsRow(title = "Open", leadingIcon = Icons.Rounded.Info, onClick = {})
                    SettingsRow(title = "Static", subtitle = "Sub", leadingIcon = Icons.Rounded.Info)
                }
            }
        }

        val open = composeRule.onNodeWithText("Open").getUnclippedBoundsInRoot()
        val static = composeRule.onNodeWithText("Static").getUnclippedBoundsInRoot()
        assertEquals(gap, (static.top - open.bottom).value, 0.5f)
        assertEquals(open.left.value, static.left.value, 0.5f)
        assertEquals(open.right.value, static.right.value, 0.5f)
    }

    @Test
    fun inTheClassicDesignARowHasTheReferenceIconBoxAndTextOffset() = assertReferenceRowGeometry(classic = true)

    @Test
    fun inTheTesseraDesignARowHasTheReferenceIconBoxAndTextOffset() = assertReferenceRowGeometry(classic = false)

    private fun assertReferenceRowGeometry(classic: Boolean) {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                SettingsGroup(label = "General") {
                    SettingsRow(title = "Open", leadingIcon = Icons.Rounded.Info, onClick = {})
                    SettingsRow(title = "Static", leadingIcon = Icons.Rounded.Info)
                }
            }
        }

        for (title in listOf("Open", "Static")) {
            val tile = composeRule.onNodeWithText(title).getUnclippedBoundsInRoot()
            val text = composeRule.onNodeWithText(title, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertEquals("$title tile left", 16f, tile.left.value, 0.5f)
            assertEquals("$title tile height", 60f, (tile.bottom - tile.top).value, 0.5f)
            assertEquals("$title text offset", 68f, (text.left - tile.left).value, 0.5f)
        }
        val label = composeRule.onNodeWithText("General").getUnclippedBoundsInRoot()
        assertEquals("label inset", 28f, label.left.value, 0.5f)
    }
}
