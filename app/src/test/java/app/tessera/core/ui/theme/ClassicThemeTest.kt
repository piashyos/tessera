package app.tessera.core.ui.theme

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicThemeTest {
  @get:Rule
  val composeRule = createComposeRule()

  private class Snapshot(
    val typography: Typography,
    val shapes: Shapes,
    val primary: Color,
    val background: Color,
    val classic: Boolean,
  )

  private fun capture(
    darkTheme: Boolean,
    classic: Boolean,
    amoled: Boolean = false,
  ): Snapshot {
    lateinit var snapshot: Snapshot
    composeRule.setContent {
      TesseraTheme(darkTheme = darkTheme, dynamicColor = false, amoled = amoled, classic = classic) {
        snapshot = Snapshot(
          typography = MaterialTheme.typography,
          shapes = MaterialTheme.shapes,
          primary = MaterialTheme.colorScheme.primary,
          background = MaterialTheme.colorScheme.background,
          classic = LocalClassicMaterial.current,
        )
      }
    }
    composeRule.waitForIdle()
    return snapshot
  }

  @Test fun `classic light uses stock typography shapes and baseline scheme`() {
    val s = capture(darkTheme = false, classic = true)
    assertEquals(Typography(), s.typography)
    assertEquals(Shapes(), s.shapes)
    assertEquals(lightColorScheme().primary, s.primary)
    assertTrue(s.classic)
  }

  @Test fun `classic dark uses baseline dark scheme`() {
    val s = capture(darkTheme = true, classic = true)
    assertEquals(darkColorScheme().primary, s.primary)
    assertTrue(s.classic)
  }

  @Test fun `classic dark ignores amoled`() {
    val s = capture(darkTheme = true, classic = true, amoled = true)
    assertNotEquals(Color.Black, s.background)
    assertEquals(darkColorScheme().background, s.background)
  }

  @Test fun `non-classic keeps Tessera typography and flag off`() {
    val s = capture(darkTheme = false, classic = false)
    assertEquals(TesseraTypography, s.typography)
    assertFalse(s.classic)
  }

  @Test fun `content state survives classic switch`() {
    var classic by mutableStateOf(false)
    var flag = false
    composeRule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
        val counter = remember { mutableIntStateOf(0) }
        flag = LocalClassicMaterial.current
        Column {
          Button(onClick = { counter.intValue++ }) { Text("plus") }
          Text("count=${counter.intValue}")
        }
      }
    }
    composeRule.onNodeWithText("plus").performClick()
    composeRule.onNodeWithText("plus").performClick()
    composeRule.onNodeWithText("count=2").assertExists()
    composeRule.runOnIdle { classic = true }
    composeRule.onNodeWithText("count=2").assertExists()
    assertTrue(flag)
    composeRule.runOnIdle { classic = false }
    composeRule.onNodeWithText("count=2").assertExists()
    assertFalse(flag)
  }

  @Test fun `classic uses standard motion scheme`() {
    lateinit var classicMotion: MotionScheme
    composeRule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
        classicMotion = MaterialTheme.motionScheme
      }
    }
    composeRule.waitForIdle()
    assertEquals(MotionScheme.standard().defaultSpatialSpec<Float>(), classicMotion.defaultSpatialSpec<Float>())
    assertEquals(MotionScheme.standard().fastEffectsSpec<Float>(), classicMotion.fastEffectsSpec<Float>())
  }
}
