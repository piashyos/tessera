package app.tessera.ui.update

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import app.tessera.domain.model.releaseOrNull
import androidx.core.view.drawToBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.AppUpdateState
import app.tessera.domain.model.UpdateFailure
import app.tessera.test.fakes.ReleaseFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ReleaseNotesFadeTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val longBody = List(5) { ReleaseFixtures.V0_17_1_BODY }.joinToString("\n\n")
    private val probe = "Note covers from Unsplash"
    private var density = 1f

    private fun show(state: AppUpdateState) {
        rule.setContent {
            density = LocalDensity.current.density
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(Modifier.fillMaxWidth().height(520.dp)) {
                    Column {
                        val release = state.releaseOrNull()!!
                        ReleaseNotesSection(release, Modifier.weight(1f, fill = false))
                        SheetPhase(state, release, true, {}, {}, {}, {})
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun available() = AppUpdateState.Available(testRelease(notes = longBody))

    private fun networkError() = AppUpdateState.Failed(testRelease(notes = longBody), UpdateFailure.Network)

    private fun notes() = rule.onNodeWithTag(AppUpdateTags.Notes)

    private fun bounds(node: SemanticsNodeInteraction): Rect = node.fetchSemanticsNode().boundsInRoot

    private fun probeNode() = rule.onAllNodes(hasText(probe, substring = true))[2]

    private fun lineMid(line: Int): Float {
        val results = mutableListOf<TextLayoutResult>()
        probeNode().fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val layout = results.first()
        return probeNode().fetchSemanticsNode().positionInRoot.y + (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f
    }

    private fun scrollBy(delta: Float) {
        notes().performSemanticsAction(SemanticsActions.ScrollBy) { it.invoke(0f, delta) }
        rule.waitForIdle()
    }

    private fun cutBottomThroughLine(line: Int) {
        scrollBy(lineMid(line) - bounds(notes()).bottom)
        assertEquals(bounds(notes()).bottom, lineMid(line), 2f)
    }

    private fun cutTopThroughLine(line: Int) {
        scrollBy(lineMid(line) - bounds(notes()).top)
        assertEquals(bounds(notes()).top, lineMid(line), 2f)
    }

    private fun image(): Bitmap {
        val window = rule.activity.window.decorView.drawToBitmap()
        val box = notes().fetchSemanticsNode().boundsInWindow
        return Bitmap.createBitmap(window, box.left.toInt(), box.top.toInt(), box.width.toInt(), box.height.toInt())
    }

    private fun differs(a: Int, b: Int) =
        abs(Color.red(a) - Color.red(b)) > 3 || abs(Color.green(a) - Color.green(b)) > 3 || abs(Color.blue(a) - Color.blue(b)) > 3

    private fun hasInk(bitmap: Bitmap, fromRow: Int, toRow: Int): Boolean {
        val background = bitmap.getPixel(1, (fromRow + toRow) / 2)
        for (y in fromRow.coerceAtLeast(0)..toRow.coerceAtMost(bitmap.height - 1)) {
            for (x in 0 until bitmap.width) if (differs(bitmap.getPixel(x, y), background)) return true
        }
        return false
    }

    private fun darkest(bitmap: Bitmap, fromRow: Int, toRow: Int): Int {
        var darkest = 255
        for (y in fromRow.coerceAtLeast(0)..toRow.coerceAtMost(bitmap.height - 1)) {
            for (x in 0 until bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                darkest = minOf(darkest, minOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)))
            }
        }
        return darkest
    }

    private fun assertSameInkAsTheMiddle(bitmap: Bitmap, fromRow: Int, toRow: Int) {
        val middle = bitmap.height / 2
        val reference = darkest(bitmap, middle - (12 * density).toInt(), middle + (12 * density).toInt())
        val band = darkest(bitmap, fromRow, toRow)
        assertTrue("band=$band middle=$reference", abs(band - reference) <= 3)
    }

    private fun assertBottomFades() {
        cutBottomThroughLine(4)
        val bitmap = image()
        val last = bitmap.height - 1
        val edge = (24 * density).toInt()
        assertFalse("ink in the bottom row", hasInk(bitmap, last, last))
        assertTrue("no ink 24dp above the edge", hasInk(bitmap, last - edge - (12 * density).toInt(), last - edge + (12 * density).toInt()))
    }

    private fun assertEndIsWhole() {
        scrollBy(1_000_000f)
        val bitmap = image()
        assertSameInkAsTheMiddle(bitmap, bitmap.height - 1 - (20 * density).toInt(), bitmap.height - 1)
    }

    private fun assertMiddleFadesTopAndBottom() {
        cutTopThroughLine(4)
        val bitmap = image()
        assertFalse("ink in the top row", hasInk(bitmap, 0, 0))
        assertFalse("ink in the bottom row", hasInk(bitmap, bitmap.height - 1, bitmap.height - 1))
    }

    @Test
    fun availablePhaseFadesTheBottomEdgeThroughACutLine() {
        show(available())
        assertBottomFades()
    }

    @Test
    fun networkErrorPhaseFadesTheBottomEdgeThroughACutLine() {
        show(networkError())
        assertBottomFades()
    }

    @Test
    fun availablePhaseHasNoFadeAtTheEnd() {
        show(available())
        assertEndIsWhole()
    }

    @Test
    fun networkErrorPhaseHasNoFadeAtTheEnd() {
        show(networkError())
        assertEndIsWhole()
    }

    @Test
    fun availablePhaseFadesBothEdgesInTheMiddle() {
        show(available())
        assertMiddleFadesTopAndBottom()
    }

    @Test
    fun networkErrorPhaseFadesBothEdgesInTheMiddle() {
        show(networkError())
        assertMiddleFadesTopAndBottom()
    }

    @Test
    fun theTopEdgeIsWholeBeforeAnyScroll() {
        show(available())
        val bitmap = image()
        assertSameInkAsTheMiddle(bitmap, 0, (16 * density).toInt())
    }

    @Test
    fun aShortBodyHasNoFade() {
        show(AppUpdateState.Available(testRelease(notes = "- Mmmm\n- Nnnn\n- Oooo")))
        val bitmap = image()
        val first = bounds(rule.onNode(hasText("Mmmm")))
        val last = bounds(rule.onNode(hasText("Oooo")))
        val origin = bounds(notes()).top
        val firstDark = darkest(bitmap, (first.top - origin).toInt(), (first.bottom - origin).toInt())
        val lastDark = darkest(bitmap, (last.top - origin).toInt(), (last.bottom - origin).toInt())
        assertTrue("first=$firstDark last=$lastDark", abs(firstDark - lastDark) <= 3)
        assertEquals(true, firstDark < 120)
    }
}
