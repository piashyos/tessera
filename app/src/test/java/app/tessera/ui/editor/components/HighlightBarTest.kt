package app.tessera.ui.editor.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.tessera.core.text.notedoc.HighlightColor
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.editor.engine.FormatState
import app.tessera.ui.editor.engine.HighlightSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h800dp")
class HighlightBarTest {
    @get:Rule val rule = createComposeRule()

    private var clicks = 0

    private fun bar(fs: FormatState, classic: Boolean) = rule.setContent {
        TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
            Box(Modifier.width(411.dp)) {
                EditorFormatBar(actions = null, formatState = fs, onHighlightClick = { clicks++ })
            }
        }
    }

    private fun left(d: String) = rule.onNodeWithContentDescription(d).fetchSemanticsNode().positionInRoot.x

    private fun order(classic: Boolean) {
        bar(FormatState.Empty, classic)
        val chain = listOf("Strikethrough", "Link", "Highlight", "Heading 1")
        assertEquals(chain, chain.sortedBy { left(it) })
        assertTrue(left("Link") < left("Highlight"))
        assertTrue(left("Highlight") < left("Heading 1"))
    }

    @Test fun theHighlightButtonFollowsTheLinkButtonInTessera() = order(classic = false)

    @Test fun theHighlightButtonFollowsTheLinkButtonInClassic() = order(classic = true)

    private fun callsItsHandler(classic: Boolean) {
        bar(FormatState(), classic)
        rule.onNodeWithContentDescription("Highlight").performScrollTo().performClick()
        assertEquals(1, clicks)
    }

    @Test fun theButtonCallsItsHandlerInTessera() = callsItsHandler(classic = false)

    @Test fun theButtonCallsItsHandlerInClassic() = callsItsHandler(classic = true)

    @Test fun theButtonIsSelectedInTesseraWhenTheTextIsHighlighted() {
        bar(FormatState(highlight = HighlightSelection.Single(HighlightColor.Pink), highlightActive = true), classic = false)
        rule.onNodeWithContentDescription("Highlight").assertIsSelected()
    }

    @Test fun theButtonIsNotSelectedInTesseraWithoutHighlight() {
        bar(FormatState(), classic = false)
        rule.onNodeWithContentDescription("Highlight").assertIsNotSelected()
    }

    @Test fun theButtonIsOnInClassicWhenTheTextIsHighlighted() {
        bar(FormatState(highlight = HighlightSelection.Mixed, highlightActive = true), classic = true)
        rule.onNodeWithContentDescription("Highlight").assertIsOn()
    }

    @Test fun theButtonIsOffInClassicWithoutHighlight() {
        bar(FormatState(), classic = true)
        rule.onNodeWithContentDescription("Highlight").assertIsOff()
    }

    @Test fun theButtonIsDisabledWhereNothingCanBeHighlightedInTessera() {
        bar(FormatState(canHighlight = false), classic = false)
        rule.onNodeWithContentDescription("Highlight").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Link").assertIsEnabled()
    }

    @Test fun theButtonIsDisabledWhereNothingCanBeHighlightedInClassic() {
        bar(FormatState(canHighlight = false), classic = true)
        rule.onNodeWithContentDescription("Highlight").assertIsNotEnabled()
    }

    @Test fun theButtonIsEnabledByDefault() {
        bar(FormatState(), classic = false)
        rule.onNodeWithContentDescription("Highlight").assertIsEnabled()
        assertTrue(
            rule.onNodeWithContentDescription("Highlight").fetchSemanticsNode().config.contains(SemanticsProperties.Selected),
        )
    }
}
