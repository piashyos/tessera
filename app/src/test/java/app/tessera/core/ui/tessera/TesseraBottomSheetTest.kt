package app.tessera.core.ui.tessera

import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TesseraBottomSheetTest {
  @get:Rule val rule = createComposeRule()

  // Note: ModalBottomSheet rendering in Robolectric JVM tests is flaky due to
  // animation/measurement quirks. We test TesseraSheetItem standalone — the sheet
  // shell is a thin ModalBottomSheet wrapper covered by androidTest later.

  @Test fun sheet_item_renders_and_emits_click() {
    var clicks = 0
    rule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false) {
        TesseraSheetItem(
          label = "Delete",
          leadingIcon = { Icon(TesseraIcons.Trash, contentDescription = null) },
          onClick = { clicks += 1 },
          destructive = true,
        )
      }
    }
    rule.onNodeWithText("Delete").assertIsDisplayed().performClick()
    rule.waitForIdle()
    assert(clicks == 1) { "Expected 1 click, got $clicks" }
  }

  @Test fun non_destructive_item_renders() {
    rule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false) {
        TesseraSheetItem(
          label = "Archive",
          leadingIcon = { Icon(TesseraIcons.Trash, contentDescription = null) },
          onClick = {},
        )
      }
    }
    rule.onNodeWithText("Archive").assertIsDisplayed()
  }

  private var hideRequested by mutableStateOf(false)
  private var dismissCalls = 0

  private fun showSheet(passFlag: Boolean) {
    rule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false) {
        val dismiss: () -> Unit = { dismissCalls++ }
        if (passFlag) {
          TesseraBottomSheet(onDismissRequest = dismiss, hideRequested = hideRequested) { SheetBody() }
        } else {
          TesseraBottomSheet(onDismissRequest = dismiss) { SheetBody() }
        }
      }
    }
    rule.waitForIdle()
    rule.mainClock.autoAdvance = false
  }

  @androidx.compose.runtime.Composable
  private fun SheetBody() {
    Text("body", Modifier.testTag("body").height(200.dp))
  }

  private fun bodyTop() = rule.onNodeWithTag("body").getBoundsInRoot().top.value

  @Test fun a_requested_hide_slides_the_sheet_down_and_dismisses_exactly_once() {
    showSheet(passFlag = true)
    val shownTop = bodyTop()
    assertEquals(0, dismissCalls)

    hideRequested = true
    rule.waitForIdle()
    repeat(4) { rule.mainClock.advanceTimeBy(16) }
    val midTop = bodyTop()
    rule.mainClock.advanceTimeBy(16)

    assertTrue("the sheet is on its way down: $midTop > $shownTop", midTop > shownTop)
    assertTrue("and still moving: ${bodyTop()} > $midTop", bodyTop() > midTop)
    assertEquals("not dismissed while it is still on the screen", 0, dismissCalls)

    rule.mainClock.advanceTimeBy(5_000)
    assertEquals(1, dismissCalls)
    rule.mainClock.advanceTimeBy(5_000)
    assertEquals(1, dismissCalls)
  }

  @Test fun without_the_flag_the_sheet_stays_and_nothing_is_dismissed() {
    showSheet(passFlag = false)
    val shownTop = bodyTop()

    rule.mainClock.advanceTimeBy(5_000)

    assertEquals(shownTop, bodyTop(), 0.01f)
    assertEquals(0, dismissCalls)
  }

  @Test fun a_flag_that_stays_false_changes_nothing() {
    showSheet(passFlag = true)
    val shownTop = bodyTop()

    rule.mainClock.advanceTimeBy(5_000)

    assertEquals(shownTop, bodyTop(), 0.01f)
    assertEquals(0, dismissCalls)
  }

  private val events = mutableListOf<String>()

  private fun showSheetWithEvents(withHideStarted: Boolean) {
    rule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false) {
        TesseraBottomSheet(
          onDismissRequest = { events += "dismiss" },
          hideRequested = hideRequested,
          onHideStarted = if (withHideStarted) ({ events += "hideStarted" }) else null,
        ) { SheetBody() }
      }
    }
    rule.waitForIdle()
    rule.mainClock.autoAdvance = false
  }

  @Test fun hide_started_fires_once_and_before_the_dismiss() {
    showSheetWithEvents(withHideStarted = true)
    assertEquals(emptyList<String>(), events)

    hideRequested = true
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(5_000)
    rule.mainClock.advanceTimeBy(5_000)

    assertEquals(listOf("hideStarted", "dismiss"), events)
  }

  @Test fun without_hide_started_a_requested_hide_dismisses_exactly_once() {
    showSheetWithEvents(withHideStarted = false)

    hideRequested = true
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(5_000)
    rule.mainClock.advanceTimeBy(5_000)

    assertEquals(listOf("dismiss"), events)
  }

  @Test fun an_open_sheet_that_is_not_hiding_gives_no_hide_started() {
    showSheetWithEvents(withHideStarted = true)

    rule.mainClock.advanceTimeBy(5_000)

    assertEquals(emptyList<String>(), events)
    bodyTop()
  }

  private var hideStartedFrame = -1
  private var frameIndex = 0

  private fun showMeasuredSheet() {
    hideStartedFrame = -1
    frameIndex = 0
    rule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false) {
        TesseraBottomSheet(
          onDismissRequest = { events += "dismiss" },
          hideRequested = hideRequested,
          onHideStarted = { if (hideStartedFrame < 0) hideStartedFrame = frameIndex },
        ) { SheetBody() }
      }
    }
    rule.waitForIdle()
    rule.mainClock.autoAdvance = false
  }

  private fun measureHide(trigger: () -> Unit) {
    showMeasuredSheet()
    val shownTop = bodyTop()
    trigger()
    val tops = mutableListOf<Float>()
    repeat(60) {
      frameIndex = it + 1
      rule.mainClock.advanceTimeByFrame()
      tops += bodyTop()
    }
    val full = tops.last() - shownTop
    val rows = tops.mapIndexed { index, top ->
      val shift = top - shownTop
      "frame=${index + 1} ms=${(index + 1) * 16} shift=$shift pct=${"%.1f".format(shift / full * 100)} hideStarted=${hideStartedFrame in 0..(index + 1)}"
    }
    println("MEASURE full=$full hideStartedFrame=$hideStartedFrame events=$events\n" + rows.joinToString("\n"))
    assertTrue("the sheet went down: $full", full > 0f)
    assertTrue("hide started: $hideStartedFrame", hideStartedFrame >= 0)
    val shiftAtSignal = if (hideStartedFrame == 0) 0f else tops[hideStartedFrame - 1] - shownTop
    assertTrue(
      "hide started on frame $hideStartedFrame at shift $shiftAtSignal of $full, not before half",
      shiftAtSignal < full / 2,
    )
    assertEquals(listOf("dismiss"), events)
  }

  @Test fun hide_started_before_half_way_for_a_requested_hide() {
    measureHide {
      hideRequested = true
      rule.waitForIdle()
    }
  }

  @Test fun hide_started_before_half_way_for_a_scrim_tap() {
    measureHide {
      rule.onNodeWithContentDescription("Close sheet").performClick()
    }
  }
}
