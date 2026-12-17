package app.tessera.ui.journal

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h812dp-port-xxhdpi")
class JournalDayLayerTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val content = journalContent(days = sampleDays())

    private fun frame(count: Int = 1) = repeat(count) { rule.mainClock.advanceTimeByFrame() }

    private fun container(): Rect =
        rule.onNodeWithTag(JournalTags.Container).fetchSemanticsNode().boundsInRoot

    private fun root(): Rect = rule.onRoot().fetchSemanticsNode().boundsInRoot

    @Test fun openDayIsRestoredOpenWithoutEnterAnimation() {
        rule.mainClock.autoAdvance = false
        val tester = StateRestorationTester(rule)
        lateinit var layer: JournalDayLayerState
        tester.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    layer = rememberJournalDayLayerState()
                    JournalScreen(state = content, onBack = {}, onToggleViewMode = {}, layer = layer)
                }
            }
        }
        frame(2)
        rule.onNodeWithTag(JournalScreenTags.card(dec(13))).performClick()
        frame(2)
        rule.mainClock.advanceTimeBy(3_000)
        assertEquals(dec(13), layer.openDay)

        rule.mainClock.autoAdvance = true
        tester.emulateSavedInstanceStateRestore()
        rule.mainClock.autoAdvance = false
        frame(2)

        assertEquals(dec(13), layer.openDay)
        assertEquals(1f, layer.progress, 0f)
        val bounds = container()
        assertEquals(root().width, bounds.width, 2f)
        assertEquals(root().height, bounds.height, 2f)
    }

    @Test fun predictiveBackShrinksTheScreenAndCancelRestoresIt() {
        rule.mainClock.autoAdvance = false
        lateinit var layer: JournalDayLayerState
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    layer = rememberJournalDayLayerState()
                    JournalScreen(state = content, onBack = {}, onToggleViewMode = {}, layer = layer)
                }
            }
        }
        frame(2)
        rule.onNodeWithTag(JournalScreenTags.card(dec(13))).performClick()
        frame(2)
        rule.mainClock.advanceTimeBy(3_000)
        val dispatcher = rule.activity.onBackPressedDispatcher

        rule.runOnUiThread { dispatcher.dispatchOnBackStarted(BackEventCompat(0.05f, 0.5f, 0f, BackEventCompat.EDGE_LEFT)) }
        frame(2)
        rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(BackEventCompat(0.2f, 0.5f, 0.5f, BackEventCompat.EDGE_LEFT)) }
        frame(3)
        val shrunk = container()
        assertTrue("screen must shrink along the gesture: $shrunk", shrunk.width < root().width - 20f && shrunk.height < root().height - 20f)
        assertNotNull(layer.openDay)

        rule.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        frame(2)
        rule.mainClock.advanceTimeBy(3_000)
        assertEquals(root().width, container().width, 2f)
        assertNotNull(layer.openDay)
    }

    @Test fun innerLayersDisablePredictiveBack() {
        rule.mainClock.autoAdvance = false
        lateinit var layer: JournalDayLayerState
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    layer = rememberJournalDayLayerState()
                    JournalScreen(state = content, onBack = {}, onToggleViewMode = {}, layer = layer)
                }
            }
        }
        frame(2)
        rule.onNodeWithTag(JournalScreenTags.card(dec(13))).performClick()
        frame(2)
        rule.mainClock.advanceTimeBy(3_000)
        rule.runOnUiThread {
            layer.hasInnerLayers = true
            Snapshot.sendApplyNotifications()
        }
        frame(2)
        val dispatcher = rule.activity.onBackPressedDispatcher
        rule.runOnUiThread { dispatcher.dispatchOnBackStarted(BackEventCompat(0.05f, 0.5f, 0f, BackEventCompat.EDGE_LEFT)) }
        rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(BackEventCompat(0.2f, 0.5f, 0.5f, BackEventCompat.EDGE_LEFT)) }
        frame(3)
        assertEquals(root().width, container().width, 2f)
        assertNotNull(layer.openDay)
    }
}
