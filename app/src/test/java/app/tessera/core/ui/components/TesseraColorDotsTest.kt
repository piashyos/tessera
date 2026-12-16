package app.tessera.core.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.core.view.drawToBitmap
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.tessera.chipColors
import app.tessera.core.ui.theme.AccentColor
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.ui.theme.accentRoles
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
class TesseraColorDotsTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val customFill = Color(0xFF123456)
  private val customContent = Color(0xFF654321)

  private fun setDots(classic: Boolean, dots: @Composable () -> Unit) {
    rule.setContent {
      TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
        Row { dots() }
      }
    }
  }

  private fun SemanticsNodeInteraction.pixel(x: Int, y: Int): Color {
    rule.waitForIdle()
    val bounds = fetchSemanticsNode().boundsInRoot
    return Color(rule.activity.window.decorView.drawToBitmap().getPixel(bounds.left.toInt() + x, bounds.top.toInt() + y))
  }

  private fun assertClose(expected: Color, actual: Color) {
    assertEquals("r", expected.red, actual.red, 0.01f)
    assertEquals("g", expected.green, actual.green, 0.01f)
    assertEquals("b", expected.blue, actual.blue, 0.01f)
  }

  @Test fun tesseraSlotIs40dp() {
    setDots(classic = false) {
      NoColorDot(selected = false, label = "none", onClick = {})
      ColorDot(accent = AccentColor.Purple, selected = false, onClick = {})
    }
    for (label in listOf("none", "Purple")) {
      rule.onNodeWithContentDescription(label).assertWidthIsEqualTo(40.dp).assertHeightIsEqualTo(40.dp)
    }
  }

  @Test fun classicSlotIs48dp() {
    setDots(classic = true) {
      NoColorDot(selected = false, label = "none", onClick = {})
      ColorDot(accent = AccentColor.Purple, selected = false, onClick = {})
    }
    for (label in listOf("none", "Purple")) {
      rule.onNodeWithContentDescription(label).assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
    }
  }

  @Test fun slotKeepsRadioSelectionAndClick() {
    var clicks = 0
    setDots(classic = false) {
      ColorDot(accent = AccentColor.Pink, selected = true, onClick = { clicks++ })
    }
    rule.onNodeWithContentDescription("Pink").assertIsSelected().performClick()
    assertEquals(1, clicks)
  }

  @Test fun tesseraDotDefaultsAreChipContainerAndContentOutline() {
    var container = Color.Unspecified
    var content = Color.Unspecified
    setDots(classic = false) {
      val colors = AccentColor.Purple.chipColors()
      container = colors.container
      content = colors.content
      ColorDot(accent = AccentColor.Purple, selected = false, onClick = {})
    }
    val slot = rule.onNodeWithContentDescription("Purple")
    assertClose(container, slot.pixel(60, 60))
    assertClose(content, slot.pixel(14, 60))
  }

  @Test fun tesseraDotTakesFillAndContentWhenGiven() {
    setDots(classic = false) {
      ColorDot(accent = AccentColor.Purple, selected = false, onClick = {}, fill = customFill, content = customContent)
    }
    val slot = rule.onNodeWithContentDescription("Purple")
    assertClose(customFill, slot.pixel(60, 60))
    assertClose(customContent, slot.pixel(14, 60))
  }

  @Test fun classicDotDefaultIsAccentRole() {
    var accent = Color.Unspecified
    setDots(classic = true) {
      accent = accentRoles(AccentColor.Purple).accent
      ColorDot(accent = AccentColor.Purple, selected = false, onClick = {})
    }
    assertClose(accent, rule.onNodeWithContentDescription("Purple").pixel(72, 72))
  }

  @Test fun classicDotTakesFillAndContentWhenGiven() {
    setDots(classic = true) {
      ColorDot(accent = AccentColor.Purple, selected = true, onClick = {}, fill = customFill, content = customContent)
    }
    val slot = rule.onNodeWithContentDescription("Purple")
    assertClose(customFill, slot.pixel(40, 72))
    assertClose(customContent, slot.pixel(14, 72))
  }

  private var checked by mutableStateOf(false)

  private fun setAnimatedDot(classic: Boolean, initial: Boolean, animate: Boolean) {
    checked = initial
    rule.mainClock.autoAdvance = false
    setDots(classic) {
      ColorDot(accent = AccentColor.Purple, selected = checked, onClick = {}, fill = customFill, content = customContent, animateCheck = animate)
    }
  }

  private fun checkSquare(): List<Color> {
    rule.waitForIdle()
    val slot = rule.onNodeWithContentDescription("Purple")
    val bounds = slot.fetchSemanticsNode().boundsInRoot
    val bitmap = rule.activity.window.decorView.drawToBitmap()
    val half = (9 * rule.activity.resources.displayMetrics.density).toInt()
    val cx = ((bounds.left + bounds.right) / 2).toInt()
    val cy = ((bounds.top + bounds.bottom) / 2).toInt()
    return (cy - half until cy + half).flatMap { y -> (cx - half until cx + half).map { x -> Color(bitmap.getPixel(x, y)) } }
  }

  private fun Color.near(other: Color) = maxOf(kotlin.math.abs(red - other.red), kotlin.math.abs(green - other.green), kotlin.math.abs(blue - other.blue)) * 255 <= 8

  private fun List<Color>.solidTick() = count { it.near(customContent) }

  private fun List<Color>.midTone() = count { !it.near(customContent) && !it.near(customFill) }

  private fun advance(ms: Long) {
    rule.mainClock.advanceTimeBy(ms)
    rule.waitForIdle()
  }

  private fun animatedEntry(classic: Boolean) {
    setAnimatedDot(classic, initial = false, animate = true)
    val before = checkSquare()
    assertEquals(0, before.solidTick())
    checked = true
    advance(32)
    advance(80)
    val mid = checkSquare()
    assertTrue("mid-frame has blended pixels", mid.midTone() > 0)
    advance(2000)
    val after = checkSquare()
    assertTrue("mid ${mid.solidTick()} < final ${after.solidTick()}", mid.solidTick() < after.solidTick())
    assertTrue(after.solidTick() > 0)
  }

  private fun animatedExit(classic: Boolean) {
    setAnimatedDot(classic, initial = true, animate = true)
    val before = checkSquare()
    assertTrue(before.solidTick() > 0)
    checked = false
    advance(32)
    advance(80)
    val mid = checkSquare()
    assertTrue("mid-frame has blended pixels", mid.midTone() > 0)
    assertTrue("mid ${mid.solidTick()} < start ${before.solidTick()}", mid.solidTick() < before.solidTick())
    advance(2000)
    assertEquals(0, checkSquare().solidTick())
  }

  private fun animatedFirstComposition(classic: Boolean) {
    setAnimatedDot(classic, initial = true, animate = true)
    val first = checkSquare()
    advance(2000)
    val settled = checkSquare()
    assertEquals(settled.solidTick(), first.solidTick())
    assertEquals(settled.midTone(), first.midTone())
    assertTrue(first.solidTick() > 0)
  }

  private fun plainSwitch(classic: Boolean) {
    setAnimatedDot(classic, initial = true, animate = false)
    val full = checkSquare()
    assertTrue(full.solidTick() > 0)
    checked = false
    val leaving = (1..20).map { advance(16); checkSquare() }
    assertTrue("leaving frames are all-or-nothing", leaving.all { it.solidTick() == 0 || it.solidTick() == full.solidTick() })
    assertEquals(0, leaving.last().solidTick())
    checked = true
    val entering = (1..20).map { advance(16); checkSquare() }
    assertTrue("entering frames are all-or-nothing", entering.all { it.solidTick() == 0 || it.solidTick() == full.solidTick() })
    assertEquals(full.solidTick(), entering.last().solidTick())
    assertEquals(full.midTone(), entering.last().midTone())
  }

  @Test fun animatedCheckEntersGradually_tessera() = animatedEntry(classic = false)
  @Test fun animatedCheckEntersGradually_classic() = animatedEntry(classic = true)
  @Test fun animatedCheckLeavesGradually_tessera() = animatedExit(classic = false)
  @Test fun animatedCheckLeavesGradually_classic() = animatedExit(classic = true)
  @Test fun animatedCheckIsInPlaceOnFirstComposition_tessera() = animatedFirstComposition(classic = false)
  @Test fun animatedCheckIsInPlaceOnFirstComposition_classic() = animatedFirstComposition(classic = true)
  @Test fun plainCheckSwitchesWithoutIntermediateFrame_tessera() = plainSwitch(classic = false)
  @Test fun plainCheckSwitchesWithoutIntermediateFrame_classic() = plainSwitch(classic = true)

  private fun ringPixel(): Color = rule.onNodeWithContentDescription("Purple").pixel(14, 72)

  private fun isRingOrFill(c: Color) = c.near(customContent) || c.near(customFill)

  @Test fun classicRingFadesInWithAnimatedCheck() {
    setAnimatedDot(classic = true, initial = false, animate = true)
    assertTrue(ringPixel().near(customFill))
    checked = true
    advance(32)
    advance(80)
    val mid = ringPixel()
    assertTrue("mid-frame ring pixel $mid is blended", !isRingOrFill(mid))
    advance(2000)
    assertTrue(ringPixel().near(customContent))
  }

  @Test fun classicRingFadesOutWithAnimatedCheck() {
    setAnimatedDot(classic = true, initial = true, animate = true)
    assertTrue(ringPixel().near(customContent))
    checked = false
    advance(32)
    advance(80)
    val mid = ringPixel()
    assertTrue("mid-frame ring pixel $mid is blended", !isRingOrFill(mid))
    advance(2000)
    assertTrue(ringPixel().near(customFill))
  }

  @Test fun classicRingIsInPlaceOnFirstCompositionWithAnimatedCheck() {
    setAnimatedDot(classic = true, initial = true, animate = true)
    assertTrue(ringPixel().near(customContent))
  }

  @Test fun classicRingSwitchesWithoutIntermediateFrameByDefault() {
    setAnimatedDot(classic = true, initial = false, animate = false)
    checked = true
    val entering = (1..20).map { advance(16); ringPixel() }
    assertTrue("entering ring frames are all-or-nothing", entering.all { isRingOrFill(it) })
    assertTrue(entering.last().near(customContent))
    checked = false
    val leaving = (1..20).map { advance(16); ringPixel() }
    assertTrue("leaving ring frames are all-or-nothing", leaving.all { isRingOrFill(it) })
    assertTrue(leaving.last().near(customFill))
  }
}
