package app.tessera.ui.editor.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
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

/**
 * The link card in `NoteBody` in each of its states (link spec §4.5), light and dark: loading / no data (the tile, the address without its scheme and
 * the host), loaded without a picture (title, site, the tile) and loaded with a picture (a local bitmap of the fake source). New, no goldens yet.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class NoteBodyLinkCardScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val md = "Текст над карточкой.\n<https://www.example.com/articles/a-long-address-that-has-to-be-cut-somewhere>\nТекст под карточкой."

    private fun picture(): BitmapDrawable {
        val bmp = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { density = Bitmap.DENSITY_NONE }
        val c = Canvas(bmp)
        val p = Paint()
        p.color = Color.rgb(70, 130, 180); c.drawRect(0f, 0f, 300f, 200f, p)
        p.color = Color.rgb(250, 200, 80); c.drawCircle(220f, 70f, 40f, p)
        p.color = Color.rgb(60, 110, 70); c.drawRect(0f, 150f, 300f, 200f, p)
        return BitmapDrawable(null, bmp)
    }

    private fun source(content: LinkCardContent?) = object : LinkCardSource {
        override fun peek(url: String): LinkCardContent? = content
        override fun load(url: String, onUpdate: (LinkCardContent) -> Unit): () -> Unit = {} // the answer never comes
    }

    private fun capture(name: String, content: LinkCardContent?, dark: Boolean) {
        val src = source(content)
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    NoteBody(
                        markdown = md,
                        onMarkdownChange = {},
                        onActionsReady = {},
                        onFormatStateChanged = {},
                        editable = true,
                        linkCardSource = src,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
                    )
                }
            }
        }
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("ui/editor/note_body_link_card_$name.png")
    }

    private val title = "Как устроены ссылки в заметках и почему карточка не прыгает"

    @Test fun loadingLight() = capture("loading_light", null, dark = false)
    @Test fun loadingDark() = capture("loading_dark", null, dark = true)
    @Test fun loadedLight() = capture("loaded_light", LinkCardContent(title, "Example", picture()), dark = false)
    @Test fun loadedDark() = capture("loaded_dark", LinkCardContent(title, "Example", picture()), dark = true)
    @Test fun noPictureLight() = capture("no_picture_light", LinkCardContent("Short title", "Example", null), dark = false)
    @Test fun noPictureDark() = capture("no_picture_dark", LinkCardContent("Short title", "Example", null), dark = true)
}
