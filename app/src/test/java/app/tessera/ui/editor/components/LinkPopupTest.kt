package app.tessera.ui.editor.components

import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import app.tessera.core.ui.theme.TesseraTheme
import dev.chrisbanes.haze.HazeState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The link dialog (link spec §4.4): what "Save" hands over, the error, "Remove" only for an existing link. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class LinkPopupTest {
    @get:Rule val rule = createComposeRule()

    private val saved = mutableListOf<String>()
    private var removed = 0
    private var dismissed = 0

    private fun show(initialUrl: String? = null, showInvalid: Boolean = false) {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface {
                    LinkPopup(
                        visible = true,
                        initialUrl = initialUrl,
                        onSave = { saved += it },
                        onRemove = { removed++ },
                        onDismiss = { dismissed++ },
                        hazeState = HazeState(),
                        showInvalid = showInvalid,
                    )
                }
            }
        }
    }

    private fun field() = rule.onNodeWithTag(LinkPopupUrlTag)

    @Test fun anAddressWithoutASchemeIsSavedWithHttps() {
        show()
        field().performTextInput("example.com/a")
        rule.onNodeWithText("Save").performClick()
        assertEquals(listOf("https://example.com/a"), saved)
    }

    @Test fun aCanonicalAddressIsSavedAsItIs() {
        show()
        field().performTextInput("  HTTPS://Example.com/Path  ")
        rule.onNodeWithText("Save").performClick()
        assertEquals(listOf("https://Example.com/Path"), saved)
    }

    @Test fun whatIsNoWebLinkStaysInTheDialogWithAMessage() {
        show()
        for (bad in listOf("javascript:alert(1)", "two words", "ftp://x.io", "https://bank.com@evil.com")) {
            field().performTextReplacement(bad)
            rule.onNodeWithText("Save").performClick()
            rule.onNodeWithText("Not a valid link").assertIsDisplayed()
        }
        assertEquals(emptyList<String>(), saved)
    }

    @Test fun editingClearsTheMessage() {
        show(showInvalid = true)
        rule.onNodeWithText("Not a valid link").assertIsDisplayed()
        field().performTextInput("x")
        rule.onNodeWithText("Not a valid link").assertDoesNotExist()
    }

    @Test fun saveIsOffForAnEmptyField() {
        show()
        rule.onNodeWithText("Save").assertIsNotEnabled()
        field().performTextInput("a.io")
        rule.onNodeWithText("Save").assertIsEnabled()
    }

    @Test fun anExistingLinkShowsItsAddressAndRemove() {
        show(initialUrl = "https://x.io/p")
        rule.onNodeWithText("https://x.io/p").assertIsDisplayed()
        rule.onNodeWithText("Remove").performClick()
        assertEquals(1, removed)
    }

    @Test fun aNewLinkHasNoRemoveAndCancelDismisses() {
        show()
        rule.onNodeWithText("Remove").assertDoesNotExist()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(1, dismissed)
    }
}
