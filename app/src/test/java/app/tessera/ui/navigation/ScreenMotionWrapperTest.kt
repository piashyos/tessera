package app.tessera.ui.navigation

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.tessera.core.ui.theme.TesseraTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ScreenMotionWrapperTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun theScrollPositionSurvivesSwitchingClassicOn() {
        var classic by mutableStateOf(false)
        var listState: LazyListState? = null
        composeRule.setContent {
            TesseraTheme(darkTheme = false, dynamicColor = false, classic = classic) {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "a") {
                    composable("a") { entry ->
                        ScreenMotionWrapper(navController = nav, entry = entry, animatedVisibilityScope = this) {
                            val state = rememberLazyListState()
                            listState = state
                            LazyColumn(state = state, modifier = Modifier.testTag("list")) {
                                items((0 until 100).toList()) { Text("row $it") }
                            }
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("list").performScrollToIndex(40)
        composeRule.waitForIdle()
        assertEquals(40, listState!!.firstVisibleItemIndex)

        classic = true
        composeRule.waitForIdle()

        assertEquals(40, listState!!.firstVisibleItemIndex)
    }
}
