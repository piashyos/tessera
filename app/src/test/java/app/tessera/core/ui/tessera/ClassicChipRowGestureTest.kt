package app.tessera.core.ui.tessera

import android.view.ViewConfiguration
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.down
import androidx.compose.ui.test.up
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicChipRowGestureTest {
  @get:Rule val rule = createComposeRule()

  private var clicks = 0
  private var longClicks = 0

  private fun setContent() {
    rule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
        TesseraChipRow(
          chips = listOf(
            TesseraChip(key = "all", label = "All", selected = true),
            TesseraChip(key = "work", label = "#work", selected = false),
          ),
          onChipClick = { clicks++ },
          onChipLongClick = { longClicks++ },
        )
      }
    }
  }

  private val pastLongPress get() = (ViewConfiguration.getLongPressTimeout() + 1000).toLong()

  @Test fun clickAfterCancelledLongPressIsNotSwallowed() {
    setContent()
    rule.mainClock.autoAdvance = false
    rule.onNodeWithText("#work").performTouchInput { down(center) }
    rule.mainClock.advanceTimeBy(pastLongPress)
    assertEquals(1, longClicks)
    rule.onNodeWithText("#work").performTouchInput {
      moveBy(Offset(0f, 300f))
      up()
    }
    rule.mainClock.autoAdvance = true
    rule.waitForIdle()
    assertEquals(0, clicks)
    rule.mainClock.autoAdvance = false
    rule.onNodeWithText("#work").performTouchInput {
      down(center)
      up()
    }
    rule.mainClock.autoAdvance = true
    rule.waitForIdle()
    assertEquals(1, clicks)
    assertEquals(1, longClicks)
  }

  @Test fun longPressReleasedInPlaceDoesNotClick() {
    setContent()
    rule.mainClock.autoAdvance = false
    rule.onNodeWithText("#work").performTouchInput { down(center) }
    rule.mainClock.advanceTimeBy(pastLongPress)
    rule.onNodeWithText("#work").performTouchInput { up() }
    rule.mainClock.autoAdvance = true
    rule.waitForIdle()
    assertEquals(1, longClicks)
    assertEquals(0, clicks)
  }

  @Test fun tagChipExposesLongClickAction() {
    setContent()
    rule.onNodeWithText("#work").assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
    rule.onNodeWithText("#work").performSemanticsAction(SemanticsActions.OnLongClick)
    assertEquals(1, longClicks)
    assertEquals(0, clicks)
  }
}
