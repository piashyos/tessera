package app.tessera.ui.journal

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.core.util.Clock
import app.tessera.domain.model.JournalEntryId
import app.tessera.test.fakes.FakeUserPreferences
import java.time.ZoneOffset
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowView

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h812dp-port-xxhdpi")
class JournalBackArrowPixelsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val clock = object : Clock {
        override fun nowMs() = JournalToday.atTime(14, 7).toInstant(ZoneOffset.UTC).toEpochMilli()
    }
    private val repository = FakeJournalRepository()
    private lateinit var layer: JournalDayLayerState
    private var primary = Color.Unspecified

    private fun button(openDay: Boolean): SemanticsNodeInteraction {
        val nodes = rule.onAllNodesWithContentDescription("Back")
        return if (openDay) nodes.onLast() else nodes.onFirst()
    }

    private fun showForPixels(classic: Boolean, openDay: Boolean) {
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                primary = MaterialTheme.colorScheme.primary
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    if (openDay) {
                        JournalDayScreen(date = JournalToday, today = JournalToday, byDate = emptyMap(), onDateChange = {}, onBack = {})
                    } else {
                        layer = rememberJournalDayLayerState()
                        JournalRoute(onBack = {}, viewModel = JournalViewModel(repository, FakeUserPreferences(), clock), layer = layer)
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun primaryPixels(node: SemanticsNodeInteraction): Int {
        val area = node.fetchSemanticsNode().boundsInRoot
        val decor = rule.activity.window.decorView
        var bitmap: Bitmap? = null
        rule.runOnUiThread {
            val full = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            decor.draw(Canvas(full))
            bitmap = Bitmap.createBitmap(full, area.left.toInt(), area.top.toInt(), area.width.toInt(), area.height.toInt())
        }
        val image = bitmap!!
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        val target = primary.toArgb()
        fun near(a: Int, b: Int) = kotlin.math.abs(a - b) <= 2
        return pixels.count { px ->
            near(px shr 16 and 0xFF, target shr 16 and 0xFF) &&
                near(px shr 8 and 0xFF, target shr 8 and 0xFF) &&
                near(px and 0xFF, target and 0xFF)
        }
    }

    @Test
    fun theJournalHeaderArrowIsPrimaryInTessera() {
        showForPixels(classic = false, openDay = false)
        assertTrue(primaryPixels(button(false)) > 0)
    }

    @Test
    fun theJournalHeaderArrowIsNotPrimaryInClassic() {
        showForPixels(classic = true, openDay = false)
        assertEquals(0, primaryPixels(button(false)))
    }

    @Test
    fun theDayHeaderArrowIsPrimaryInTessera() {
        showForPixels(classic = false, openDay = true)
        assertTrue(primaryPixels(button(true)) > 0)
    }

    @Test
    fun theDayHeaderArrowIsNotPrimaryInClassic() {
        showForPixels(classic = true, openDay = true)
        assertEquals(0, primaryPixels(button(true)))
    }

}
