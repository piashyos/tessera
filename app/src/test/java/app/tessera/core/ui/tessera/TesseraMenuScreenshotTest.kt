package app.tessera.core.ui.tessera

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.theme.TesseraTheme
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
class TesseraMenuScreenshotTest {
  @get:Rule val composeRule = createComposeRule()

  private fun capture(name: String, darkTheme: Boolean, classic: Boolean) {
    composeRule.setContent {
      TesseraTheme(darkTheme = darkTheme, dynamicColor = false, classic = classic) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
          Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopEnd) {
            Box {
              Icon(TesseraIcons.MoreHorizontal, contentDescription = null, modifier = Modifier.size(24.dp))
              TesseraMenu(
                expanded = true,
                onDismissRequest = {},
                groups = listOf(
                  listOf(
                    TesseraMenuItem("Change cover", {}, icon = TesseraIcons.Image),
                    TesseraMenuItem("Remove cover", {}, icon = TesseraIcons.ImageOff),
                  ),
                  listOf(
                    TesseraMenuItem("Share", {}, icon = TesseraIcons.Users),
                    TesseraMenuItem("Make private", {}, icon = TesseraIcons.Lock),
                  ),
                  listOf(TesseraMenuItem("Delete", {}, icon = TesseraIcons.Trash, destructive = true)),
                ),
              )
            }
          }
        }
      }
    }
    composeRule.waitForIdle()
    captureScreenRoboImage("ui/menu/$name.png")
  }

  @Test fun tesseraLight() = capture("tessera_menu_tessera_light", darkTheme = false, classic = false)

  @Test fun tesseraDark() = capture("tessera_menu_tessera_dark", darkTheme = true, classic = false)

  @Test fun classicLight() = capture("tessera_menu_classic_light", darkTheme = false, classic = true)

  @Test fun classicDark() = capture("tessera_menu_classic_dark", darkTheme = true, classic = true)
}
