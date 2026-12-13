package app.proximityalarm.tracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.proximityalarm.alarm.Notifications
import app.proximityalarm.container
import app.proximityalarm.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * After a reboot or an app update Android has stopped the service. If alarms were on, restart monitoring.
 * Android only lets a location service start from here when the user chose "Allow all the time";
 * otherwise we post a notification so a single tap brings monitoring back.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (!context.container.gate.isBlocked && context.container.alarmDao.countMonitored() > 0) {
                    val started = Permissions.hasBackgroundLocation(context) && LocationAlarmService.sync(context)
                    if (!started) Notifications.showResumePrompt(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
