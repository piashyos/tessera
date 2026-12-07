package app.tessera.ui.editor.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class TableSelectionVisualTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun applied(change: () -> Unit) {
        change()
        Snapshot.sendApplyNotifications()
    }

    @Test fun the_highlight_of_a_selected_cell_is_between_the_two_colors_on_a_frame_in_the_middle() {
        var selected by mutableStateOf(false)
        var shown = Color.Unspecified
        var target = Color.Unspecified
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                target = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                val color by selectedCellColor(selected)
                shown = color
            }
        }
        rule.mainClock.advanceTimeBy(100)
        val before = shown
        applied { selected = true }
        rule.mainClock.advanceTimeBy(60)
        val middle = shown
        rule.mainClock.advanceTimeBy(3000)
        val after = shown
        assertEquals(0f, before.alpha, 0.001f)
        assertEquals(target, after)
        assertTrue("alpha of the middle frame ${middle.alpha}", middle.alpha > 0f && middle.alpha < target.alpha)
        assertTrue(middle != before && middle != after)
    }

    @Test fun the_exit_button_grows_and_fades_in_instead_of_jumping() {
        var selecting by mutableStateOf(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false) {
                Surface {
                    Row(Modifier.width(600.dp)) {
                        TableActionsBar(
                            canRemoveRow = true,
                            canRemoveColumn = true,
                            canMoveUp = true,
                            canMoveDown = true,
                            onAddRow = {},
                            onRemoveRow = {},
                            onAddColumn = {},
                            onRemoveColumn = {},
                            onMoveUp = {},
                            onMoveDown = {},
                            onDeleteTable = {},
                            selecting = selecting,
                        )
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithContentDescription("Done selecting").assertDoesNotExist()
        applied { selecting = true }
        rule.mainClock.advanceTimeBy(100)
        val partial = rule.onNodeWithContentDescription("Done selecting").fetchSemanticsNode().boundsInRoot.width
        rule.mainClock.advanceTimeBy(3000)
        val full = rule.onNodeWithContentDescription("Done selecting").fetchSemanticsNode().boundsInRoot.width
        assertTrue("$partial of $full", partial > 0f && partial < full)
        assertEquals(36f * rule.density.density, full, 1f)
        applied { selecting = false }
        rule.mainClock.advanceTimeBy(100)
        val leaving = rule.onNodeWithContentDescription("Done selecting").fetchSemanticsNode().boundsInRoot.width
        assertTrue("$leaving of $full", leaving > 0f && leaving < full)
        rule.mainClock.advanceTimeBy(3000)
        rule.onNodeWithContentDescription("Done selecting").assertDoesNotExist()
    }
}
