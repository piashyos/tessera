package app.tessera.ui.editor.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.activity.ComponentActivity
import androidx.core.view.drawToBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.NoteCover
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
class CoverBackdropAlphaTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var surface = Color.Unspecified
    private var primary = Color.Unspecified
    private val cover = NoteCover("a", "https://images.unsplash.com/a", "#336699", "Ann", "https://unsplash.com/@ann")

    private fun show(classic: Boolean, content: @Composable () -> Unit) {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                surface = MaterialTheme.colorScheme.surface
                primary = MaterialTheme.colorScheme.primary
                Column(Modifier.fillMaxSize().background(Color.Black).padding(16.dp)) { content() }
            }
        }
        rule.waitForIdle()
    }

    private fun channel(argb: Int, shift: Int) = (argb shr shift) and 0xFF

    private fun assertPixel(expected: Color, x: Float, y: Float, what: String) {
        val pixel = rule.activity.window.decorView.drawToBitmap().getPixel(x.toInt(), y.toInt())
        val want = expected.toArgb()
        listOf(16 to "red", 8 to "green", 0 to "blue").forEach { (shift, name) ->
            assertEquals("$what, $name", channel(want, shift).toFloat(), channel(pixel, shift).toFloat(), 4f)
        }
    }

    private fun over(top: Color, bottom: Color, alpha: Float) = Color(
        red = top.red * alpha + bottom.red * (1f - alpha),
        green = top.green * alpha + bottom.green * (1f - alpha),
        blue = top.blue * alpha + bottom.blue * (1f - alpha),
    )

    private fun density() = rule.density.density

    @Test fun the_date_pill_is_surface_at_72_percent() {
        show(classic = true) { EditorDateLine("Today", overCover = true, coverAnimated = false) }
        val pill = rule.onNodeWithTag(UiTestTags.EditorDate).fetchSemanticsNode().boundsInRoot
        assertPixel(over(surface, Color.Black, 0.72f), pill.left + 3 * density(), pill.center.y, "the date pill")
    }

    @Test fun the_attribution_pill_is_surface_at_40_percent() {
        show(classic = false) { CoverAttribution(cover) }
        val text = rule.onNodeWithText("Photo: Ann · Unsplash", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertPixel(over(surface, Color.Black, 0.4f), text.left - 5 * density(), text.center.y, "the attribution pill")
    }

    @Test fun the_add_tag_button_of_tessera_is_opaque_surface_under_its_tint() {
        show(classic = false) { TagChipsExpandable(expanded = true, tags = emptyList(), onRemoveTag = {}, onAddTagClick = {}, overCover = true, coverAnimated = false) }
        val add = rule.onNodeWithContentDescription("Add tag").fetchSemanticsNode().boundsInRoot
        assertPixel(over(primary, surface, 0.18f), add.center.x - 10 * density(), add.center.y, "the + of Tessera")
    }

    @Test fun the_add_tag_button_of_classic_is_opaque_surface() {
        show(classic = true) { TagChipsExpandable(expanded = true, tags = emptyList(), onRemoveTag = {}, onAddTagClick = {}, overCover = true, coverAnimated = false) }
        val add = rule.onNodeWithContentDescription("Add tag").fetchSemanticsNode().boundsInRoot
        assertPixel(surface, add.center.x - 14 * density(), add.center.y, "the + of classic")
    }

    @Test fun a_tag_chip_of_classic_stays_surface_at_72_percent() {
        show(classic = true) { TagChipsExpandable(expanded = true, tags = listOf("work"), onRemoveTag = {}, onAddTagClick = {}, overCover = true, coverAnimated = false) }
        val chip = rule.onNodeWithText("#work", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertPixel(over(surface, Color.Black, 0.72f), chip.center.x, chip.top + 2 * density(), "the chip")
    }
}
