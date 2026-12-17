package app.tessera.core.ui.tessera

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalMaterial3Api::class)
class SheetHideSignalTest {

  private fun signals(vararg values: SheetValue): Int =
    runBlocking { flowOf(*values).hideStarts().toList().size }

  @Test
  fun openThenHideGivesOneSignal() {
    assertEquals(1, signals(SheetValue.Hidden, SheetValue.Expanded, SheetValue.Hidden))
  }

  @Test
  fun onlyHiddenGivesNoSignal() {
    assertEquals(0, signals(SheetValue.Hidden))
  }

  @Test
  fun hiddenBeforeShowGivesNoSignal() {
    assertEquals(0, signals(SheetValue.Hidden, SheetValue.Expanded))
  }

  @Test
  fun everyHideAfterOpeningGivesSignal() {
    assertEquals(
      2,
      signals(SheetValue.Expanded, SheetValue.Hidden, SheetValue.Expanded, SheetValue.Hidden),
    )
  }
}
