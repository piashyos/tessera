package app.tessera.ui.editor.components

import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.unit.dp
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.editor.engine.HighlightSelection
import com.github.takahirom.roborazzi.captureRoboImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class HighlightScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val paragraphs = """
        # <mark class="purple">Heading</mark> with a marker
        <mark class="purple">Purple</mark> <mark class="pink">Pink</mark> <mark class="orange">Orange</mark> <mark class="mint">Mint</mark> <mark class="blue">Blue</mark> and plain text that goes on to the next line.
        - <mark class="pink">A list item</mark> with a marker
        - [x] <mark class="orange">A checked item</mark>
        - [ ] <mark class="blue">An open item</mark>
        > <mark class="mint">A quote with a marker</mark> and a tail
        A <mark class="pink">[link under a marker](https://example.com)</mark> and <mark class="blue">`code under a marker`</mark> in one line.
        **<mark class="orange">Bold</mark>** *<mark class="purple">italic</mark>* <mark class="mint"><u>underline</u></mark>
    """.trimIndent()

    private val cell = "Text above.\n" +
        "| <mark class=\"pink\">Pink</mark> | <mark class=\"blue\">[link](https://example.com)</mark> |\n" +
        "| --- | --- |\n" +
        "| <mark class=\"orange\">`code`</mark> | a <mark class=\"mint\">**bold**</mark> b |\n" +
        "Text below."

    private fun card(name: String, dark: Boolean, classic: Boolean, selection: HighlightSelection) {
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val haze = remember { HazeState() }
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().hazeSource(haze))
                        HighlightMenu(
                            expanded = true,
                            selection = selection,
                            onSelect = {},
                            onDismiss = {},
                            hazeState = haze,
                            bottomInset = 56.dp,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onAllNodes(isRoot()).onFirst().captureRoboImage("ui/editor/highlight_$name.png")
    }

    private fun body(name: String, md: String, dark: Boolean, classic: Boolean, editable: Boolean = true) {
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    NoteBody(
                        markdown = md,
                        onMarkdownChange = {},
                        onActionsReady = {},
                        onFormatStateChanged = {},
                        editable = editable,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
                    )
                }
            }
        }
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        rule.onAllNodes(isRoot()).onFirst().captureRoboImage("ui/editor/highlight_$name.png")
    }

    private val pink = HighlightSelection.Single(HighlightColor.Pink)

    @Test fun cardLight() = card("card_light", dark = false, classic = false, selection = pink)
    @Test fun cardDark() = card("card_dark", dark = true, classic = false, selection = pink)
    @Test fun classicCardLight() = card("classic_card_light", dark = false, classic = true, selection = pink)
    @Test fun classicCardDark() = card("classic_card_dark", dark = true, classic = true, selection = pink)
    @Test fun cardNoneLight() = card("card_none_light", dark = false, classic = false, selection = HighlightSelection.None)
    @Test fun cardMixedDark() = card("card_mixed_dark", dark = true, classic = false, selection = HighlightSelection.Mixed)

    @Test fun paragraphsLight() = body("paragraphs_light", paragraphs, dark = false, classic = false)
    @Test fun paragraphsDark() = body("paragraphs_dark", paragraphs, dark = true, classic = false)
    @Test fun classicParagraphsLight() = body("classic_paragraphs_light", paragraphs, dark = false, classic = true)
    @Test fun classicParagraphsDark() = body("classic_paragraphs_dark", paragraphs, dark = true, classic = true)
    @Test fun readOnlyLight() = body("readonly_light", paragraphs, dark = false, classic = false, editable = false)
    @Test fun readOnlyDark() = body("readonly_dark", paragraphs, dark = true, classic = false, editable = false)

    @Test fun tableCellLight() = body("table_cell_light", cell, dark = false, classic = false)
    @Test fun tableCellDark() = body("table_cell_dark", cell, dark = true, classic = false)
    @Test fun classicTableCellLight() = body("classic_table_cell_light", cell, dark = false, classic = true)
}
