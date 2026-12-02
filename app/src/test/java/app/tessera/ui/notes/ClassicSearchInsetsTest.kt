package app.tessera.ui.notes

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.graphics.Insets
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.notes.components.SearchScreen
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
class ClassicSearchInsetsTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theContentBelowTheInputFieldIsNotPushedDownByTheKeyboard() {
        composeRule.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(composeRule.activity.window, false) }
        var imeBottom by mutableIntStateOf(0)
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = true) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val density = LocalDensity.current
                    val ime = WindowInsets.ime.getBottom(density)
                    SideEffect { imeBottom = ime }
                    SearchScreen(
                        query = "",
                        onQueryChange = {},
                        onSubmitQuery = {},
                        onCollapse = {},
                        showResults = false,
                        folderValue = "All",
                        tagValue = "-",
                        periodValue = "All time",
                        recentSearches = listOf("compose"),
                        popularTags = emptyList(),
                        onPickFolder = {},
                        onPickTag = {},
                        onPickPeriod = {},
                        onRecentClick = {},
                        onRecentRemove = {},
                        onClearHistory = {},
                        onPopularTagClick = {},
                        resultsContent = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val before = composeRule.onNodeWithText("Filters").getUnclippedBoundsInRoot().top

        composeRule.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 700))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build()
            val content = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), insets)
        }
        composeRule.waitForIdle()
        val after = composeRule.onNodeWithText("Filters").getUnclippedBoundsInRoot().top

        assertTrue("the keyboard inset reached Compose: $imeBottom", imeBottom > 0)
        assertEquals(before, after)
    }
}
