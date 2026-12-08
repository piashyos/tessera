package app.tessera.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.NoteCover
import app.tessera.ui.editor.engine.TesseraEditText
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class NoteCoverScreenshotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val cover = NoteCover("p", "https://images.unsplash.com/p", "#2E6F95", "Ann Lee", "https://unsplash.com/@ann")
    private val body = (1..40).joinToString("\n\n") { "Paragraph $it with some words that make a line of text" }

    private val bitmap: Bitmap = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).also {
        val paint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 300f, 200f,
                android.graphics.Color.parseColor("#2E6F95"), android.graphics.Color.parseColor("#9AD1D4"),
                Shader.TileMode.CLAMP,
            )
        }
        Canvas(it).drawRect(0f, 0f, 300f, 200f, paint)
    }

    private fun editor(): TesseraEditText {
        fun find(v: View): TesseraEditText? =
            if (v is TesseraEditText) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(rule.activity.window.decorView) ?: error("no editor")
    }

    private fun capture(name: String, dark: Boolean, classic: Boolean, tags: Boolean, scrollDp: Int = 0) {
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                NoteEditorScreen(
                    state = NoteEditorState(
                        content = body,
                        isLoading = false,
                        isOwner = true,
                        tags = if (tags) listOf("travel", "ideas", "2026") else emptyList(),
                        updatedAt = 1_700_000_000_000L,
                        cover = cover,
                    ),
                    onContentChange = {}, onAddTag = {}, onRemoveTag = {}, onTogglePin = {}, onBack = {}, onDelete = {},
                    coverImageModel = { bitmap },
                )
                }
            }
        }
        repeat(20) {
            rule.waitForIdle()
            Thread.sleep(50)
        }
        if (scrollDp > 0) {
            val px = (scrollDp * rule.activity.resources.displayMetrics.density).toInt()
            rule.runOnUiThread { editor().scrollTo(0, px) }
            repeat(5) {
                rule.waitForIdle()
                Thread.sleep(50)
            }
        }
        rule.waitForIdle()
        captureScreenRoboImage("ui/editor/cover/$name.png")
    }

    @Test fun tessera_light_tags() = capture("note_cover_tessera_light_tags", dark = false, classic = false, tags = true)
    @Test fun tessera_light_plain() = capture("note_cover_tessera_light_plain", dark = false, classic = false, tags = false)
    @Test fun tessera_dark_tags() = capture("note_cover_tessera_dark_tags", dark = true, classic = false, tags = true)
    @Test fun tessera_dark_plain() = capture("note_cover_tessera_dark_plain", dark = true, classic = false, tags = false)
    @Test fun classic_light_tags() = capture("note_cover_classic_light_tags", dark = false, classic = true, tags = true)
    @Test fun classic_light_plain() = capture("note_cover_classic_light_plain", dark = false, classic = true, tags = false)
    @Test fun classic_dark_tags() = capture("note_cover_classic_dark_tags", dark = true, classic = true, tags = true)
    @Test fun classic_dark_plain() = capture("note_cover_classic_dark_plain", dark = true, classic = true, tags = false)
    @Test fun tessera_light_scrolled() = capture("note_cover_tessera_light_scrolled", dark = false, classic = false, tags = true, scrollDp = 150)
    @Test fun tessera_dark_scrolled() = capture("note_cover_tessera_dark_scrolled", dark = true, classic = false, tags = true, scrollDp = 150)
    @Test fun classic_light_scrolled() = capture("note_cover_classic_light_scrolled", dark = false, classic = true, tags = true, scrollDp = 150)
    @Test fun classic_dark_scrolled() = capture("note_cover_classic_dark_scrolled", dark = true, classic = true, tags = true, scrollDp = 150)
}
