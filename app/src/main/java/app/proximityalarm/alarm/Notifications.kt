package app.proximityalarm.alarm

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.proximityalarm.MainActivity
import app.proximityalarm.R
import app.proximityalarm.tracking.LocationAlarmService
import app.proximityalarm.util.Permissions

object Notifications {
    private const val CHANNEL_TRACKING = "tracking"
    private const val CHANNEL_ALARM = "arrival_alarm"
    private const val CHANNEL_ALERTS = "alerts"

    const val ID_TRACKING = 1
    const val ID_RINGING = 2
    const val ID_ALERT = 3

    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_TRACKING, "Location tracking", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while an alarm is watching your location"
                    setShowBadge(false)
                },
                NotificationChannel(CHANNEL_ALARM, "Arrival alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Rings when you reach a destination"
                    // The service plays the looping sound and vibration itself, on the alarm stream.
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(CHANNEL_ALERTS, "Problems", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Things that stop an alarm from working, such as location being off"
                },
            ),
        )
    }

    fun tracking(context: Context, title: String, text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_TRACKING)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(context))
            .addAction(0, "Turn off all", serviceAction(context, LocationAlarmService.ACTION_STOP_ALL, 10))
            .build()

    fun showRinging(context: Context, alarmId: Long, name: String, distanceText: String?) {
        val fullScreen = PendingIntent.getActivity(context, 1, AlarmRingingActivity.intent(context, alarmId, name), FLAGS)
        val notification = NotificationCompat.Builder(context, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("Almost there: $name")
            .setContentText(distanceText?.let { "$it from your destination" } ?: "Your destination is close")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .addAction(0, "Snooze", serviceAction(context, LocationAlarmService.ACTION_SNOOZE, 11))
            .addAction(0, "Dismiss", serviceAction(context, LocationAlarmService.ACTION_DISMISS, 12))
            .build()
        notify(context, ID_RINGING, notification)
    }

    fun cancelRinging(context: Context) = NotificationManagerCompat.from(context).cancel(ID_RINGING)

    fun showResumePrompt(context: Context) =
        showProblem(context, "Location alarms are paused. Tap to turn monitoring back on.", title = "Alarms paused")

    fun showProblem(context: Context, text: String, title: String = "Location alarm needs attention") {
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        notify(context, ID_ALERT, notification)
    }

    @SuppressLint("MissingPermission") // guarded by hasNotifications()
    fun notify(context: Context, id: Int, notification: Notification) {
        if (Permissions.hasNotifications(context)) NotificationManagerCompat.from(context).notify(id, notification)
    }

    private fun openApp(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            FLAGS,
        )

    private fun serviceAction(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getForegroundService(context, requestCode, LocationAlarmService.intent(context, action), FLAGS)
}
