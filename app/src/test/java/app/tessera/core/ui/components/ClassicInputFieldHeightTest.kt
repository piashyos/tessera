package app.tessera.core.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import app.tessera.core.ui.theme.TesseraTheme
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
class ClassicInputFieldHeightTest {
  @get:Rule val rule = createComposeRule()

  @Test fun minHeightIsHonouredAndTheDefaultKeepsTheStockHeight() {
    rule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
        Column {
          TesseraInputField(
            value = "",
            onValueChange = {},
            placeholder = "Tall",
            singleLine = false,
            minHeight = 120.dp,
            fieldModifier = Modifier.testTag("tall"),
          )
          TesseraInputField(
            value = "",
            onValueChange = {},
            placeholder = "Stock",
            fieldModifier = Modifier.testTag("stock"),
          )
          OutlinedTextField(
            value = "",
            onValueChange = {},
            label = { Text("Reference") },
            singleLine = true,
            modifier = Modifier.testTag("reference"),
          )
        }
      }
    }
    rule.waitForIdle()
    val tall = rule.onNodeWithTag("tall").getBoundsInRoot().height
    val stock = rule.onNodeWithTag("stock").getBoundsInRoot().height
    assertTrue("tall field is $tall", tall >= 120.dp)
    assertEquals(rule.onNodeWithTag("reference").getBoundsInRoot().height, stock)
  }
}
