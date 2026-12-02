package app.tessera.ui.editor.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ClassicTableActionsBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show() {
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
                Box(Modifier.width(360.dp)) {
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
                    )
                }
            }
        }
    }

    @Test
    fun theLabelStartsTwelveDpFromTheEdge() {
        show()

        val left = composeRule.onNodeWithText("Row").getUnclippedBoundsInRoot().left
        assertTrue("label at $left", left >= 12.dp)
    }

    @Test
    fun theLastButtonIsNotCutByTheEdgeWhenScrolledToTheEnd() {
        show()

        composeRule.onRoot().performTouchInput { swipeLeft() }
        composeRule.onRoot().performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        val right = composeRule.onNodeWithContentDescription("Delete table").getUnclippedBoundsInRoot().right
        assertTrue("delete button right edge at $right", right <= 360.dp - 12.dp + 0.5.dp)
    }
}
