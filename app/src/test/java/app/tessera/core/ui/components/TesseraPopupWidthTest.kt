package app.tessera.core.ui.components

import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import app.tessera.core.ui.UiTestTags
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
@Config(sdk = [34], qualifiers = "w900dp-h411dp-land")
class TesseraPopupWidthTest {
  @get:Rule val rule = createComposeRule()

  private fun cardWidth(classic: Boolean): Dp {
    rule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
        Surface {
          TesseraPopup(visible = true, onDismiss = {}, hazeState = HazeState()) { Text("Body") }
        }
      }
    }
    rule.waitForIdle()
    return rule.onNodeWithTag(UiTestTags.PopupCard).getBoundsInRoot().width
  }

  @Test fun classicCardStopsAtSheetMaxWidthOnAWideWindow() {
    val width = cardWidth(classic = true)
    assertTrue("card is $width", width <= 640.dp)
  }

  @Test fun nonClassicCardKeepsTheSideMargins() {
    val width = cardWidth(classic = false)
    assertEquals(900.dp - 24.dp, width)
  }
}
