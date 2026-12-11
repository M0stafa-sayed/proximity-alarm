package app.proximityalarm.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.proximityalarm.util.Permissions

/** Runs an action only once the permissions an alarm needs are in place. */
class PermissionGate internal constructor(private val start: (() -> Unit) -> Unit) {
    fun run(action: () -> Unit) = start(action)
}

/**
 * Explains, then asks, in the order Android requires:
 *  1. Precise location (required; approximate location can be ~2 km off, useless for a 500 m alarm).
 *  2. Notifications on Android 13+ (requested but not required: the sound still plays without them,
 *     only the lock-screen alarm screen and the status notification are lost).
 * "Allow all the time" is never forced here; it is offered separately because it is only needed to
 * resume after a reboot, and Android sends the user to Settings for it.
 */
@Composable
fun rememberPermissionGate(onMessage: (String) -> Unit): PermissionGate {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showRationale by remember { mutableStateOf(false) }

    fun proceed() {
        val action = pending
        pending = null
        action?.invoke()
    }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) onMessage("Notifications are off. The alarm will still sound, but no lock-screen alarm will appear.")
        proceed()
    }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        when {
            result[Manifest.permission.ACCESS_FINE_LOCATION] == true ->
                if (Permissions.needsNotificationPermission(context)) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    proceed()
                }
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true -> {
                pending = null
                onMessage("Approximate location is not enough. In Settings, turn on \"Use precise location\" for this app.")
            }
            else -> {
                pending = null
                onMessage("Location permission is needed for alarms. You can allow it in Settings under Permissions.")
            }
        }
    }

    if (showRationale) {
        AlertDialog(
            onDismissRequest = { showRationale = false; pending = null },
            icon = { Icon(Icons.Filled.LocationOn, contentDescription = null) },
            title = { Text("Allow precise location") },
            text = {
                Text(
                    "The alarm compares your GPS position with your destination, including while the phone is " +
                        "locked in your pocket. There is no account and no server: tracking happens on this phone.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showRationale = false
                    locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { showRationale = false; pending = null }) { Text("Not now") } },
        )
    }

    return remember(locationLauncher, notificationLauncher) {
        PermissionGate { action ->
            pending = action
            when {
                !Permissions.hasFineLocation(context) -> showRationale = true
                Permissions.needsNotificationPermission(context) -> notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> proceed()
            }
        }
    }
}
