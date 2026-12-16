package app.tessera.ui.editor.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.theme.AccentColor
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.ui.theme.accentRoles
import app.tessera.ui.editor.engine.HighlightSelection
import dev.chrisbanes.haze.HazeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class HighlightMenuTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var selection by mutableStateOf<HighlightSelection>(HighlightSelection.None)
    private var expanded by mutableStateOf(true)
    private val picked = mutableListOf<HighlightColor?>()
    private var dismissed = 0
    private val fills = mutableMapOf<HighlightColor, Color>()
    private val contents = mutableMapOf<HighlightColor, Color>()
    private var onSurfaceVariant = Color.Unspecified
    private var outlineColor = Color.Unspecified

    private val labels = listOf("None", "Purple", "Pink", "Orange", "Teal", "Blue")

    private fun show(classic: Boolean, dark: Boolean = false, fontScale: Float = 1f) {
        rule.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, classic = classic) {
                outlineColor = androidx.compose.material3.MaterialTheme.colorScheme.outline
                HighlightColor.entries.forEach {
                    fills[it] = highlightFill(it)
                    contents[it] = accentRoles(it.accent()).content
                }
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box {
                        HighlightMenu(
                            expanded = expanded,
                            selection = selection,
                            onSelect = { picked += it },
                            onDismiss = { dismissed++ },
                            hazeState = HazeState(),
                            bottomInset = 80.dp,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun left(label: String) = rule.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot.left

    private fun pixelAt(label: String, dx: Float = 0f, dy: Float = 0f): Color {
        rule.waitForIdle()
        val b = rule.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot
        val bmp = rule.activity.window.decorView.drawToBitmap()
        return Color(bmp.getPixel(((b.left + b.right) / 2 + dx).toInt(), ((b.top + b.bottom) / 2 + dy).toInt()))
    }

    private fun square(label: String, dx: Float = 0f): List<Color> {
        rule.waitForIdle()
        val b = rule.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot
        val bmp = rule.activity.window.decorView.drawToBitmap()
        val half = (9 * rule.activity.resources.displayMetrics.density).toInt()
        val cx = ((b.left + b.right) / 2 + dx).toInt()
        val cy = ((b.top + b.bottom) / 2).toInt()
        return (cy - half until cy + half).flatMap { y -> (cx - half until cx + half).map { x -> Color(bmp.getPixel(x, y)) } }
    }

    private fun Color.dist(o: Color) = maxOf(kotlin.math.abs(red - o.red), kotlin.math.abs(green - o.green), kotlin.math.abs(blue - o.blue)) * 255
    private fun Color.near(o: Color) = dist(o) <= 8

    @Test fun theTitleAndSixDotsInOrderInTessera() = titleAndOrder(classic = false)

    @Test fun theTitleAndSixDotsInOrderInClassic() = titleAndOrder(classic = true)

    private fun titleAndOrder(classic: Boolean) {
        show(classic)
        rule.onNodeWithText("Highlight").assertExists()
        assertEquals(labels, labels.sortedBy { left(it) })
    }

    @Test fun theDotsAreRadioButtons() {
        show(classic = false)
        labels.forEach { rule.onNodeWithContentDescription(it).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)) }
    }

    private fun onlySelected(expected: String?) {
        labels.forEach {
            if (it == expected) rule.onNodeWithContentDescription(it).assertIsSelected() else rule.onNodeWithContentDescription(it).assertIsNotSelected()
        }
    }

    @Test fun noneIsMarkedWithoutHighlight() {
        selection = HighlightSelection.None
        show(classic = false)
        onlySelected("None")
    }

    @Test fun theColorOfTheSelectionIsTheOnlyMarkedDot() {
        selection = HighlightSelection.Single(HighlightColor.Pink)
        show(classic = false)
        onlySelected("Pink")
        selection = HighlightSelection.Single(HighlightColor.Mint)
        rule.waitForIdle()
        onlySelected("Teal")
    }

    @Test fun nothingIsMarkedWhenTheColorsAreMixed() {
        selection = HighlightSelection.Mixed
        show(classic = true)
        onlySelected(null)
    }

    @Test fun theTouchTargetIs40dpInTessera() {
        show(classic = false)
        labels.forEach { rule.onNodeWithContentDescription(it).assertWidthIsAtLeast(40.dp).assertHeightIsAtLeast(40.dp) }
    }

    @Test fun theTouchTargetIs48dpInClassic() {
        show(classic = true)
        labels.forEach { rule.onNodeWithContentDescription(it).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp) }
    }

    @Test fun aTapOnADotPicksItsColorAndNoneTapsNull() {
        show(classic = false)
        rule.onNodeWithContentDescription("Orange").performClick()
        rule.onNodeWithContentDescription("None").performClick()
        assertEquals(listOf<HighlightColor?>(HighlightColor.Orange, null), picked)
    }

    private fun insideAt360(classic: Boolean) {
        show(classic, fontScale = 1.3f)
        val card = rule.onNodeWithTag(UiTestTags.PopupCard).fetchSemanticsNode().boundsInRoot
        val root = rule.activity.window.decorView.width.toFloat()
        labels.forEach {
            val b = rule.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot
            assertTrue("$it $b in card $card", b.left >= card.left && b.right <= card.right)
            assertTrue("$it $b in screen $root", b.left >= 0f && b.right <= root)
        }
    }

    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    @Test fun allDotsAreInsideTheCardAndTheScreenAt360dpAndFontScale13InTessera() = insideAt360(classic = false)

    @Config(qualifiers = "w360dp-h800dp-port-xxhdpi")
    @Test fun allDotsAreInsideTheCardAndTheScreenAt360dpAndFontScale13InClassic() = insideAt360(classic = true)

    @Test fun theMappingFollowsTheAccentPalette() {
        assertEquals(AccentColor.Purple, HighlightColor.Purple.accent())
        assertEquals(AccentColor.Pink, HighlightColor.Pink.accent())
        assertEquals(AccentColor.Orange, HighlightColor.Orange.accent())
        assertEquals(AccentColor.Teal, HighlightColor.Mint.accent())
        assertEquals(AccentColor.Blue, HighlightColor.Blue.accent())
    }

    private fun fillIsTheContainer(classic: Boolean, dark: Boolean) {
        show(classic, dark)
        val expected = fills.toMap()
        HighlightColor.entries.forEach { assertTrue(it.name, expected.getValue(it).alpha == 1f) }
        assertEquals(HighlightColor.entries.size, expected.values.toSet().size)
    }

    @Test fun fillsAreDistinctAndOpaqueInTesseraLight() = fillIsTheContainer(classic = false, dark = false)

    @Test fun fillsAreDistinctAndOpaqueInTesseraDark() = fillIsTheContainer(classic = false, dark = true)

    @Test fun fillsAreDistinctAndOpaqueInClassicLight() = fillIsTheContainer(classic = true, dark = false)

    @Test fun fillsAreDistinctAndOpaqueInClassicDark() = fillIsTheContainer(classic = true, dark = true)

    private fun dotCenterIsTheFill(classic: Boolean, dark: Boolean) {
        show(classic, dark)
        HighlightColor.entries.forEach { c ->
            val label = labels[c.ordinal + 1]
            val actual = pixelAt(label)
            val expected = fills.getValue(c)
            assertTrue("$c ${classic}/${dark}: $actual vs $expected", actual.near(expected))
        }
    }

    @Test fun theCenterOfEveryDotIsTheMarkerColorInTesseraLight() = dotCenterIsTheFill(classic = false, dark = false)

    @Test fun theCenterOfEveryDotIsTheMarkerColorInTesseraDark() = dotCenterIsTheFill(classic = false, dark = true)

    @Test fun theCenterOfEveryDotIsTheMarkerColorInClassicLight() = dotCenterIsTheFill(classic = true, dark = false)

    @Test fun theCenterOfEveryDotIsTheMarkerColorInClassicDark() = dotCenterIsTheFill(classic = true, dark = true)

    private fun classicDotHasTheSchemeOutline(dark: Boolean) {
        selection = HighlightSelection.None
        show(classic = true, dark = dark)
        val edge = with(rule.density) { (20f - 0.75f).dp.toPx() }
        HighlightColor.entries.forEach { c ->
            val label = labels[c.ordinal + 1]
            assertTrue("$c on the outline: ${pixelAt(label, dx = -edge)} vs $outlineColor", pixelAt(label, dx = -edge).near(outlineColor))
            assertTrue("$c centre", pixelAt(label).near(fills.getValue(c)))
        }
    }

    @Test fun aClassicMarkerDotHasTheOutlineOfTheSchemeInLight() = classicDotHasTheSchemeOutline(dark = false)

    @Test fun aClassicMarkerDotHasTheOutlineOfTheSchemeInDark() = classicDotHasTheSchemeOutline(dark = true)

    private fun markedClassicDotHasTheRingOverTheOutline(dark: Boolean) {
        selection = HighlightSelection.Single(HighlightColor.Pink)
        show(classic = true, dark = dark)
        val edge = with(rule.density) { (20f - 0.75f).dp.toPx() }
        val ring = contents.getValue(HighlightColor.Pink)
        val actual = pixelAt("Pink", dx = -edge)
        assertTrue("the ring of the marked dot: $actual vs $ring (outline $outlineColor)", actual.near(ring))
        assertFalse("the outline is not over the ring: $actual", actual.near(outlineColor))
    }

    @Test fun aMarkedClassicMarkerDotHasTheRingOverTheOutlineInLight() = markedClassicDotHasTheRingOverTheOutline(dark = false)

    @Test fun aMarkedClassicMarkerDotHasTheRingOverTheOutlineInDark() = markedClassicDotHasTheRingOverTheOutline(dark = true)

    @Test fun aTesseraMarkerDotKeepsItsOwnStrokeAndNotTheSchemeOutline() {
        selection = HighlightSelection.None
        show(classic = false)
        val edge = with(rule.density) { (16f - 0.75f).dp.toPx() }
        val stroke = contents.getValue(HighlightColor.Pink)
        assertTrue(pixelAt("Pink", dx = -edge).near(stroke))
    }

    private fun tickIsTheAccentContent(classic: Boolean, dark: Boolean) {
        selection = HighlightSelection.Single(HighlightColor.Pink)
        show(classic, dark)
        val content = contents.getValue(HighlightColor.Pink)
        assertTrue("the tick of the marked dot", square("Pink").any { it.near(content) })
        assertTrue("no tick on a dot that is not marked", square("Blue").none { it.near(contents.getValue(HighlightColor.Blue)) })
    }

    @Test fun theTickOfTheMarkedDotHasTheContentColorInTesseraLight() = tickIsTheAccentContent(classic = false, dark = false)

    @Test fun theTickOfTheMarkedDotHasTheContentColorInTesseraDark() = tickIsTheAccentContent(classic = false, dark = true)

    @Test fun theTickOfTheMarkedDotHasTheContentColorInClassicLight() = tickIsTheAccentContent(classic = true, dark = false)

    @Test fun theTickOfTheMarkedDotHasTheContentColorInClassicDark() = tickIsTheAccentContent(classic = true, dark = true)

    private fun write(block: () -> Unit) {
        rule.runOnUiThread { block() }
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    }

    private fun cardMovesWithAnimation(classic: Boolean) {
        write { expanded = false }
        rule.mainClock.autoAdvance = false
        show(classic)
        rule.onNodeWithTag(UiTestTags.PopupCard).assertDoesNotExist()
        write { expanded = true }
        rule.mainClock.advanceTimeBy(48)
        val atOpenFrame = rule.onNodeWithTag(UiTestTags.PopupCard).fetchSemanticsNode().boundsInRoot.top
        rule.mainClock.advanceTimeBy(3000)
        val settled = rule.onNodeWithTag(UiTestTags.PopupCard).fetchSemanticsNode().boundsInRoot.top
        assertTrue("the card is still on its way at the first frames: $atOpenFrame vs $settled", atOpenFrame > settled)
        write { expanded = false }
        rule.mainClock.advanceTimeBy(48)
        val leaving = rule.onNodeWithTag(UiTestTags.PopupCard).fetchSemanticsNode().boundsInRoot.top
        assertTrue("the card moves down while it leaves: $leaving vs $settled", leaving > settled)
        rule.mainClock.advanceTimeBy(3000)
        rule.onNodeWithTag(UiTestTags.PopupCard).assertDoesNotExist()
    }

    @Test fun theCardEntersAndLeavesWithAnimationInTessera() = cardMovesWithAnimation(classic = false)

    @Test fun theCardEntersAndLeavesWithAnimationInClassic() = cardMovesWithAnimation(classic = true)

    private fun tickChangesSmoothly(classic: Boolean) {
        write { selection = HighlightSelection.None }
        rule.mainClock.autoAdvance = false
        show(classic)
        rule.mainClock.advanceTimeBy(3000)
        val noneBefore = square("None")
        val pinkBefore = square("Pink")
        write { selection = HighlightSelection.Single(HighlightColor.Pink) }
        rule.mainClock.advanceTimeBy(32)
        rule.mainClock.advanceTimeBy(80)
        val noneMid = square("None")
        val pinkMid = square("Pink")
        rule.mainClock.advanceTimeBy(3000)
        val noneAfter = square("None")
        val pinkAfter = square("Pink")
        fun halfway(before: List<Color>, mid: List<Color>, after: List<Color>) =
            before.indices.any { mid[it].dist(before[it]) > 8 && mid[it].dist(after[it]) > 8 }
        assertTrue("the tick that comes is half way on the mid frame", halfway(pinkBefore, pinkMid, pinkAfter))
        assertTrue("the tick that goes is half way on the mid frame", halfway(noneBefore, noneMid, noneAfter))
    }

    @Test fun theTickThatComesAndTheOneThatGoesAreSmoothInTessera() = tickChangesSmoothly(classic = false)

    @Test fun theTickThatComesAndTheOneThatGoesAreSmoothInClassic() = tickChangesSmoothly(classic = true)

    private fun tickIsInPlaceWithTheCard(classic: Boolean) {
        write { selection = HighlightSelection.Single(HighlightColor.Pink) }
        write { expanded = false }
        rule.mainClock.autoAdvance = false
        show(classic)
        write { expanded = true }
        val screenHeight = rule.activity.resources.displayMetrics.heightPixels
        var frames = 0
        do {
            rule.mainClock.advanceTimeBy(16)
            frames++
        } while (frames < 60 && rule.onNodeWithContentDescription("Pink").fetchSemanticsNode().boundsInRoot.bottom > screenHeight)
        val topWhileMoving = rule.onNodeWithTag(UiTestTags.PopupCard).fetchSemanticsNode().boundsInRoot.top
        val tick = square("Pink")
        val outsideDx = with(rule.density) { (if (classic) 17.dp else 13.dp).toPx() }
        val bmp = rule.activity.window.decorView.drawToBitmap()
        val b = rule.onNodeWithContentDescription("Pink").fetchSemanticsNode().boundsInRoot
        val ref = Color(bmp.getPixel(((b.left + b.right) / 2 + outsideDx).toInt(), ((b.top + b.bottom) / 2).toInt()))
        assertTrue("the tick is already on the first frame of the card", tick.any { it.dist(ref) > 8 })
        rule.mainClock.advanceTimeBy(3000)
        val settledTop = rule.onNodeWithTag(UiTestTags.PopupCard).fetchSemanticsNode().boundsInRoot.top
        assertTrue("the card was still moving when the tick was sampled", topWhileMoving > settledTop)
    }

    @Test fun theTickIsAlreadyInPlaceOnTheFirstFramesOfTheCardInTessera() = tickIsInPlaceWithTheCard(classic = false)

    @Test fun theTickIsAlreadyInPlaceOnTheFirstFramesOfTheCardInClassic() = tickIsInPlaceWithTheCard(classic = true)
}
