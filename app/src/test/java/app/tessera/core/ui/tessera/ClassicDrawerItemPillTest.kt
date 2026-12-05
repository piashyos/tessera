package app.tessera.core.ui.tessera

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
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
class ClassicDrawerItemPillTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val marker = Color(0xFFFF00FF)
  private val tag = "outer"

  private fun item(classic: Boolean, containerColor: Color?, onPill: (IntSize) -> Unit = {}) {
    rule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
        Box(modifier = Modifier.width(300.dp).testTag(tag)) {
          TesseraDrawerItem(
            label = "Folder",
            selected = false,
            onClick = {},
            containerColor = containerColor,
            pillModifier = Modifier.onSizeChanged(onPill),
          )
        }
      }
    }
    rule.waitForIdle()
  }

  private fun pixelAt(xFraction: Float): Int {
    val bounds = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    val bitmap = rule.activity.window.decorView.drawToBitmap()
    return bitmap.getPixel((bounds.left + bounds.width * xFraction).toInt(), bounds.center.y.toInt())
  }

  @Test fun classic_container_color_paints_pill_not_item_padding() {
    item(classic = true, containerColor = marker)
    assertEquals(marker.toArgb(), pixelAt(0.7f))
    assertNotEquals(marker.toArgb(), pixelAt(0.01f))
    assertNotEquals(marker.toArgb(), pixelAt(0.99f))
  }

  @Test fun classic_pill_modifier_gets_pill_size_not_row_size() {
    var pill = IntSize.Zero
    item(classic = true, containerColor = null) { pill = it }
    val row = rule.onNodeWithTag(tag).fetchSemanticsNode().size
    assertTrue("pill $pill row $row", pill.width in 1 until row.width && pill.height == row.height)
  }

  @Test fun tessera_container_color_paints_row() {
    item(classic = false, containerColor = marker)
    assertEquals(marker.toArgb(), pixelAt(0.7f))
  }
}
