package app.proximityalarm.util

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

/** Every check the app needs to know whether an alarm can actually ring, plus the screens that fix each one. */
object Permissions {
    private fun has(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasFineLocation(context: Context) = has(context, Manifest.permission.ACCESS_FINE_LOCATION)

    /** "Allow all the time". Needed only to restart monitoring by itself after a reboot or app update. */
    fun hasBackgroundLocation(context: Context) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) has(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        else hasFineLocation(context)

    fun needsNotificationPermission(context: Context) =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !has(context, Manifest.permission.POST_NOTIFICATIONS)

    fun hasNotifications(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Android 14+ lets users (and Play) block full-screen alarms. Without it the alarm is a heads-up notification. */
    fun canUseFullScreenIntent(context: Context) =
        if (Build.VERSION.SDK_INT >= 34) context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        else true

    fun isIgnoringBatteryOptimizations(context: Context) =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    fun isLocationEnabled(context: Context) =
        LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java))

    fun isAlarmVolumeZero(context: Context) =
        context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) == 0

    /** Battery Saver on some phones switches GPS off while the screen is off. Detectable from Android 9. */
    fun batterySaverMayStopGps(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val pm = context.getSystemService(PowerManager::class.java)
        return pm.isPowerSaveMode &&
            pm.locationPowerSaveMode != PowerManager.LOCATION_MODE_NO_CHANGE &&
            pm.locationPowerSaveMode != PowerManager.LOCATION_MODE_FOREGROUND_ONLY
    }

    fun appSettingsIntent(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    fun fullScreenIntentSettings(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= 34) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", context.packageName, null))
        } else appSettingsIntent(context)

    fun notificationSettings(context: Context) =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    fun batteryOptimizationSettings() = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    fun batterySaverSettings() = Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
    fun locationSettings() = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
    fun soundSettings() = Intent(Settings.ACTION_SOUND_SETTINGS)
}

/** Opens a settings screen; falls back to the app's info page on phones that lack the exact screen. */
fun Context.openSettings(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        startActivity(Permissions.appSettingsIntent(this))
    }
}
