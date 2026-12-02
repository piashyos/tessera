package app.tessera

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import app.tessera.core.preferences.UserPreferences

@Composable
internal fun rememberClassicMaterial(userPreferences: UserPreferences): Boolean {
    val current by produceState(initialValue = userPreferences.cachedClassicMaterial, userPreferences) {
        userPreferences.classicMaterial.collect { value = it }
    }
    return current
}
