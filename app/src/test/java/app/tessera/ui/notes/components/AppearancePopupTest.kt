package app.tessera.ui.notes.components

import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.tessera.core.ui.tessera.EmojiCatalog
import app.tessera.core.ui.tessera.EmojiCategory
import app.tessera.core.ui.theme.TesseraTheme
import dev.chrisbanes.haze.HazeState
import org.junit.Assert.assertEquals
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
class AppearancePopupTest {
    @get:Rule
    val rule = createComposeRule()

    private val saved = mutableListOf<Triple<String, String?, String?>>()
    private var dismissed = 0

    private fun show(
        title: String = "Folder",
        name: String? = "",
        initialColor: String? = null,
        initialIcon: String? = null,
        showReset: Boolean = false,
        nameTakenOnStart: Boolean = false,
        emojiCategories: List<EmojiCategory> = EmojiCatalog,
    ) {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface {
                    var taken by remember { mutableStateOf(nameTakenOnStart) }
                    AppearancePopup(
                        visible = true,
                        title = title,
                        name = name,
                        initialColor = initialColor,
                        initialIcon = initialIcon,
                        onSave = { n, c, i -> saved += Triple(n, c, i) },
                        onDismiss = { dismissed++ },
                        hazeState = HazeState(),
                        showReset = showReset,
                        nameTaken = taken,
                        onNameEdited = { taken = false },
                        emojiCategories = emojiCategories,
                    )
                }
            }
        }
    }

    // The footer buttons and the title row are never scrolled away, so a plain click finds them.
    private fun click(text: String) = rule.onNodeWithText(text).performClick()

    private fun pick(description: String) = rule.onNodeWithContentDescription(description).performScrollTo().performClick()

    @Test
    fun `save of a folder is off while the name is blank`() {
        show()
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("   ")
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("Work")
        rule.onNodeWithText("Save").assertIsEnabled()
    }

    @Test
    fun `a taken name shows an error that goes away when the name is edited`() {
        show(name = "Work", nameTakenOnStart = true)
        rule.onNodeWithText("A folder with this name already exists").assertExists()
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("2")
        rule.onNodeWithText("A folder with this name already exists").assertDoesNotExist()
    }

    @Test
    fun `a tag has no name field and saves colour and icon`() {
        show(title = "#work", name = null, showReset = true)
        assertEquals(0, rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
        rule.onNodeWithText("Save").assertIsEnabled()
        pick("Blue")
        pick("Star")
        click("Save")
        assertEquals(listOf(Triple("", "blue", "lucide:star")), saved)
    }

    @Test
    fun `a folder saves its trimmed name with colour and icon`() {
        show()
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("  Work ")
        pick("Teal")
        pick("Work")
        click("Save")
        assertEquals(listOf(Triple("Work", "teal", "lucide:briefcase")), saved)
    }

    // The cells picked below are the first of their category: on the first row, not under the pinned footer.
    @Test
    fun `a picked emoji is saved as emoji`() {
        show(title = "#work", name = null)
        click("Emoji")
        pick("Travel & places")
        pick("🚗")
        click("Save")
        assertEquals(listOf(Triple("", null, "emoji:🚗")), saved)
    }

    @Test
    fun `an emoji of another category is reached through the category row`() {
        show(title = "#work", name = null)
        click("Emoji")
        pick("Food & drink")
        pick("🍏")
        click("Save")
        assertEquals(listOf(Triple("", null, "emoji:🍏")), saved)
    }

    @Test
    fun `an emoji and an icon replace each other`() {
        show(title = "#work", name = null)
        pick("Star")
        click("Emoji")
        pick("Travel & places")
        pick("🚗")
        click("Icons")
        pick("Star")
        click("Save")
        assertEquals(listOf(Triple("", null, "lucide:star")), saved)
    }

    @Test
    fun `no icon on the emoji tab clears the emoji`() {
        show(title = "#work", name = null, initialIcon = "emoji:🏠")
        pick("No icon")
        click("Save")
        assertEquals(listOf(Triple("", null, null)), saved)
    }

    @Test
    fun `the popup opens on the emoji tab with the saved emoji selected`() {
        show(title = "#work", name = null, initialIcon = "emoji:🏠")
        rule.onNodeWithContentDescription("🏠").assertIsSelected()
        // The Lucide grid is not composed on this tab.
        rule.onNodeWithContentDescription("Star").assertDoesNotExist()
    }

    @Test
    fun `the popup opens on the icons tab for a vector icon`() {
        show(title = "#work", name = null, initialIcon = "lucide:star")
        rule.onNodeWithContentDescription("Star").assertIsSelected()
        rule.onNodeWithContentDescription("🏠").assertDoesNotExist()
    }

    @Test
    fun `a saved emoji outside the set stays visible and selected`() {
        // U+1FAD0 (blueberries) is Emoji 13: not in the set, but still a valid stored emoji.
        show(title = "#work", name = null, initialIcon = "emoji:\uD83E\uDED0")
        rule.onNodeWithContentDescription("\uD83E\uDED0").assertIsSelected()
        click("Save")
        assertEquals(listOf(Triple("", null, "emoji:\uD83E\uDED0")), saved)
    }

    // Travel & places holds "\u2708\uFE0F"; an older version stored it without U+FE0F. One cell, selected, no "outside the set" twin.
    @Test
    fun `a saved emoji without the variation selector opens on its category selected`() {
        show(title = "#work", name = null, initialIcon = "emoji:\u2708")
        rule.onNodeWithContentDescription("\u2708\uFE0F").assertIsSelected()
    }

    @Test
    fun `a saved emoji with the variation selector opens on its category selected`() {
        show(title = "#work", name = null, initialIcon = "emoji:\u2708\uFE0F")
        rule.onNodeWithContentDescription("\u2708\uFE0F").assertIsSelected()
    }

    @Test
    fun `the saved emoji outside the set stays in the grid after another is picked`() {
        val blueberries = "\uD83E\uDED0" // Emoji 13: not in the set
        show(title = "#work", name = null, initialIcon = "emoji:$blueberries")
        pick("Travel & places")
        pick("\uD83D\uDE97")
        rule.onNodeWithContentDescription(blueberries).assertIsNotSelected()
        pick(blueberries)
        click("Save")
        assertEquals(listOf(Triple("", null, "emoji:$blueberries")), saved)
    }

    @Test
    fun `without a single drawable emoji there is no emoji tab and the saved emoji is kept`() {
        show(title = "#work", name = null, initialIcon = "emoji:\uD83C\uDFE0", emojiCategories = emptyList())
        rule.onNodeWithText("Emoji").assertDoesNotExist()
        click("Save")
        assertEquals(listOf(Triple("", null, "emoji:\uD83C\uDFE0")), saved)
    }

    private fun showToggling(initialIcon: String?, open: androidx.compose.runtime.MutableState<Boolean>) {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface {
                    AppearancePopup(
                        visible = open.value,
                        title = "#work",
                        name = null,
                        initialColor = null,
                        initialIcon = initialIcon,
                        onSave = { n, c, i -> saved += Triple(n, c, i) },
                        onDismiss = { dismissed++ },
                        hazeState = HazeState(),
                        emojiCategories = EmojiCatalog,
                    )
                }
            }
        }
    }

    @Test
    fun `the emoji tab and its grid stay while the card fades out, and a new opening starts from the icon`() {
        val open = mutableStateOf(true)
        rule.mainClock.autoAdvance = false
        showToggling("lucide:star", open)
        rule.mainClock.advanceTimeBy(500)
        click("Emoji")
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithContentDescription("\uD83D\uDE00").assertExists() // first smiley: the emoji grid is up
        rule.onNodeWithContentDescription("Star").assertDoesNotExist()

        open.value = false
        repeat(3) {
            rule.mainClock.advanceTimeByFrame()
            // fade-out frames: still the Emoji tab with its grid, no switch back to the icons
            rule.onNodeWithText("Emoji").assertExists()
            rule.onNodeWithContentDescription("\uD83D\uDE00").assertExists()
            rule.onNodeWithContentDescription("Star").assertDoesNotExist()
        }

        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        open.value = true
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Star").assertExists() // opens on the icons tab again (the icon is a vector)
        rule.onNodeWithContentDescription("\uD83D\uDE00").assertDoesNotExist()
    }

    @Test
    fun `an untouched key of a newer version is saved back as it was`() {
        show(initialColor = "neon", initialIcon = "lucide:no-such-icon", name = "Work")
        click("Save")
        assertEquals(listOf(Triple("Work", "neon", "lucide:no-such-icon")), saved)
    }

    @Test
    fun `touching the colour replaces only the colour`() {
        show(initialColor = "neon", initialIcon = "lucide:no-such-icon", name = "Work")
        pick("Red")
        click("Save")
        assertEquals(listOf(Triple("Work", "red", "lucide:no-such-icon")), saved)
    }

    @Test
    fun `the footer buttons are on screen without scrolling`() {
        show(title = "#work", name = null)
        rule.onNodeWithText("Save").assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed()
    }

    @Test
    fun `reset clears colour and icon`() {
        show(title = "#work", name = null, initialColor = "red", initialIcon = "lucide:heart", showReset = true)
        click("Reset")
        click("Save")
        assertEquals(listOf(Triple("", null, null)), saved)
    }

    @Test
    fun `cancel closes without saving`() {
        show()
        click("Cancel")
        assertEquals(1, dismissed)
        assertTrue(saved.isEmpty())
    }
}
