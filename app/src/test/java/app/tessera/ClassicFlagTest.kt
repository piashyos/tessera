package app.tessera

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.tessera.core.preferences.UserPreferences
import app.tessera.test.fakes.FakeUserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class CachedAndSilent(
    base: UserPreferences,
    override val cachedClassicMaterial: Boolean,
    override val classicMaterial: Flow<Boolean>,
) : UserPreferences by base

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClassicFlagTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun theFirstFrameUsesTheCachedValueWithoutWaitingForTheStore() {
        val prefs = CachedAndSilent(FakeUserPreferences(), cachedClassicMaterial = true, classicMaterial = MutableSharedFlow())
        composeRule.setContent { Text("content ${rememberClassicMaterial(prefs)}") }

        composeRule.onNodeWithText("content true").assertExists()
    }

    @Test
    fun theStoreValueReplacesTheCachedOneWhenItArrives() {
        val source = MutableSharedFlow<Boolean>()
        val prefs = CachedAndSilent(FakeUserPreferences(), cachedClassicMaterial = false, classicMaterial = source)
        composeRule.setContent { Text("content ${rememberClassicMaterial(prefs)}") }
        composeRule.onNodeWithText("content false").assertExists()

        composeRule.runOnUiThread { kotlinx.coroutines.runBlocking { source.emit(true) } }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("content true").assertExists()
    }
}
