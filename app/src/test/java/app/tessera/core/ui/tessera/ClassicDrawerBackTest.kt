package app.tessera.core.ui.tessera

import androidx.activity.ComponentActivity
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClassicDrawerBackTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun setContent(initial: DrawerValue, classic: Boolean = true): () -> DrawerState {
    lateinit var state: DrawerState
    rule.setContent {
      state = rememberDrawerState(initialValue = initial)
      TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
        TesseraDrawerShell(
          drawerState = state,
          header = { Text("Tessera") },
          content = { TesseraDrawerItem(label = "All notes", selected = true, onClick = {}) },
        ) { Text("Screen") }
      }
    }
    return { state }
  }

  @Test fun backClosesAnOpenDrawer() {
    val state = setContent(DrawerValue.Open)
    rule.waitForIdle()
    rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()
    assertEquals(DrawerValue.Closed, state().currentValue)
  }

  @Test fun inTheTesseraDesignBackClosesAnOpenDrawerToo() {
    val state = setContent(DrawerValue.Open, classic = false)
    rule.waitForIdle()
    rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()
    assertEquals(DrawerValue.Closed, state().currentValue)
  }

  @Test fun backIsHandledOnlyWhileTheDrawerIsOpen() {
    setContent(DrawerValue.Open)
    rule.waitForIdle()
    assertTrue(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
    rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()
    assertFalse(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
  }
}
