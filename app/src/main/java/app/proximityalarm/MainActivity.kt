package app.proximityalarm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.proximityalarm.tracking.LocationAlarmService
import app.proximityalarm.tracking.TrackingState
import app.proximityalarm.ui.AppNavHost
import app.proximityalarm.ui.BlockedScreen
import app.proximityalarm.ui.theme.ProximityAlarmTheme
import app.proximityalarm.util.Permissions
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ProximityAlarmTheme {
                val blocked by container.gate.state.collectAsStateWithLifecycle()
                val info = blocked
                if (info != null) BlockedScreen(info.message) else AppNavHost()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch {
            // Ask the developer's off-switch first; a switched-off version does nothing else.
            container.gate.refresh()
            if (container.gate.isBlocked) return@launch
            // Self-heal: if alarms are on but the service is gone (force-stop, an aggressive battery manager,
            // a reboot without "Allow all the time"), restart it now. Starting from a visible activity is always allowed.
            if (!TrackingState.snapshot.value.running &&
                Permissions.hasFineLocation(this@MainActivity) &&
                container.alarmDao.countMonitored() > 0
            ) {
                LocationAlarmService.sync(this@MainActivity)
            }
        }
    }
}
