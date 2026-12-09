package app.tessera.core.ui.tessera.icons

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tessera.core.ui.theme.TesseraTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h2400dp-port-xhdpi")
class TesseraIconsSheetScreenshotTest {
  @get:Rule
  val composeRule = createComposeRule()

  private val columns = 6

  @Composable
  private fun Sheet() {
    Surface(color = MaterialTheme.colorScheme.surface) {
      Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        allTesseraIcons().entries.chunked(columns).forEach { row ->
          Row(modifier = Modifier.fillMaxWidth()) {
            row.forEach { (name, vector) ->
              Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(vector, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(32.dp))
                Text(
                  name,
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp, lineHeight = 9.sp),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                  maxLines = 1,
                  overflow = TextOverflow.Clip,
                )
              }
            }
            repeat(columns - row.size) { Box(modifier = Modifier.weight(1f)) }
          }
        }
      }
    }
  }

  private fun capture(name: String, darkTheme: Boolean) {
    composeRule.setContent { TesseraTheme(darkTheme = darkTheme, dynamicColor = false) { Sheet() } }
    composeRule.onRoot().captureRoboImage("ui/icons/$name.png")
  }

  @Test fun sheetLight() = capture("tessera_icons_sheet_light", darkTheme = false)

  @Test fun sheetDark() = capture("tessera_icons_sheet_dark", darkTheme = true)
}
