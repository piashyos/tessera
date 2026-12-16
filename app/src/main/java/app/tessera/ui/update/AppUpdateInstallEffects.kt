package app.tessera.ui.update

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.tessera.R
import app.tessera.domain.model.AppUpdateState
import kotlinx.coroutines.flow.StateFlow

class InstallController internal constructor(
    val canInstall: Boolean,
    val install: () -> Unit,
    val requestPermission: () -> Unit,
)

@Composable
fun rememberInstallController(
    stateFlow: StateFlow<AppUpdateState>,
    sheetOpenFlow: StateFlow<Boolean>,
): InstallController {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var canInstall by remember { mutableStateOf(canInstallApks(context)) }
    var awaitingPermission by rememberSaveable { mutableStateOf(false) }

    fun installReady() {
        val ready = stateFlow.value as? AppUpdateState.Ready ?: return
        if (!launchInstaller(context, ready.apkPath)) showToast(context, R.string.update_installer_failed)
    }

    LaunchedEffect(stateFlow) {
        var previous = stateFlow.value
        stateFlow.collect { now ->
            val finished = previous is AppUpdateState.Downloading && now is AppUpdateState.Ready
            previous = now
            if (finished && sheetOpenFlow.value && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                canInstall = canInstallApks(context)
                if (canInstall) installReady()
            }
        }
    }

    DisposableEffect(owner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
                canInstall = canInstallApks(context)
                if (awaitingPermission) {
                    awaitingPermission = false
                    if (canInstall && sheetOpenFlow.value) installReady()
                }
            }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    return InstallController(
        canInstall = canInstall,
        install = { installReady() },
        requestPermission = {
            awaitingPermission = true
            if (!launchInstallPermissionSettings(context)) {
                awaitingPermission = false
                showToast(context, R.string.update_permission_settings_failed)
            }
        },
    )
}

private fun showToast(context: Context, message: Int) {
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
}
