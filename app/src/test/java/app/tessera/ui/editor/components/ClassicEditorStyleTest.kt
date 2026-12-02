package app.tessera.ui.editor.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.editor.engine.EditorStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClassicEditorStyleTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun style(classic: Boolean): Pair<EditorStyle, Int> {
        lateinit var result: EditorStyle
        var expected = 0
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                result = rememberEditorStyle()
                expected = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
            }
        }
        composeRule.waitForIdle()
        return result to expected
    }

    @Test
    fun classicUncheckedCheckboxOutlineIsOnSurfaceVariant() {
        val (style, expected) = style(classic = true)
        assertEquals(expected, style.checkboxOutlineColor)
    }

    @Test
    fun regularKeepsTheAccentOutline() {
        assertNull(style(classic = false).first.checkboxOutlineColor)
    }
}
