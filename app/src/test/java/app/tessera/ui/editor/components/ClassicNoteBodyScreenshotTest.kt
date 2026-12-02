package app.tessera.ui.editor.components

import android.os.Looper
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.editor.engine.LinkCardContent
import app.tessera.ui.editor.engine.LinkCardSource
import com.github.takahirom.roborazzi.captureRoboImage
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
class ClassicNoteBodyScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val headings = """
        # Note title
        Body text in the platform font with a **bold**, an *italic* and a [link](https://example.com) word.
        ## Heading
        ### Subheading
        - [x] Checked item
        - [ ] Unchecked item
        - Bullet
        1. Numbered
        > A quote
    """.trimIndent()

    private val linkCard = "Text above.\n<https://www.example.com/articles/a-long-address>\nText below."

    private val table = "Text above.\n| Item | Qty |\n| --- | --- |\n| Apples | 3 |\n| Pears | 5 |\nText below."

    private val cardSource = object : LinkCardSource {
        override fun peek(url: String): LinkCardContent = LinkCardContent("How links work in notes", "Example", null)
        override fun load(url: String, onUpdate: (LinkCardContent) -> Unit): () -> Unit = {}
    }

    private fun capture(name: String, md: String, dark: Boolean) {
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = true) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    NoteBody(
                        markdown = md,
                        onMarkdownChange = {},
                        onActionsReady = {},
                        onFormatStateChanged = {},
                        editable = true,
                        linkCardSource = cardSource,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    )
                }
            }
        }
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        rule.onAllNodes(isRoot()).onFirst().captureRoboImage("ui/editor/$name.png")
    }

    @Test fun headingsLight() = capture("classic_note_body_headings_light", headings, dark = false)

    @Test fun headingsDark() = capture("classic_note_body_headings_dark", headings, dark = true)

    @Test fun linkCardLight() = capture("classic_note_body_link_card_light", linkCard, dark = false)

    @Test fun linkCardDark() = capture("classic_note_body_link_card_dark", linkCard, dark = true)

    @Test fun tableLight() = capture("classic_note_body_table_light", table, dark = false)

    @Test fun tableDark() = capture("classic_note_body_table_dark", table, dark = true)
}
