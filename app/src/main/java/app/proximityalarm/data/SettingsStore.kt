package app.proximityalarm.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the volume buttons do while an alarm is ringing. HOLD guards against accidental presses in a pocket. */
enum class VolumeDismiss { OFF, HOLD, PRESS }

data class AppSettings(
    /** null = the phone's default alarm sound. */
    val alarmSoundUri: String? = null,
    val vibrate: Boolean = true,
    val imperialUnits: Boolean = false,
    /** Use GPS even when far away. Off = cell/Wi-Fi positioning until close (GPS is always used near the zone). */
    val highAccuracy: Boolean = true,
    val snoozeMinutes: Int = 5,
    val volumeDismiss: VolumeDismiss = VolumeDismiss.HOLD,
)

/** Settings in SharedPreferences: tiny, synchronous to read, and readable from the service at alarm time. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state.asStateFlow()
    val current: AppSettings get() = _state.value

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value)
        prefs.edit()
            .putString(KEY_SOUND, next.alarmSoundUri)
            .putBoolean(KEY_VIBRATE, next.vibrate)
            .putBoolean(KEY_IMPERIAL, next.imperialUnits)
            .putBoolean(KEY_HIGH_ACCURACY, next.highAccuracy)
            .putInt(KEY_SNOOZE, next.snoozeMinutes)
            .putString(KEY_VOLUME_DISMISS, next.volumeDismiss.name)
            .apply()
        _state.value = next
    }

    private fun load() = AppSettings(
        alarmSoundUri = prefs.getString(KEY_SOUND, null),
        vibrate = prefs.getBoolean(KEY_VIBRATE, true),
        imperialUnits = prefs.getBoolean(KEY_IMPERIAL, false),
        highAccuracy = prefs.getBoolean(KEY_HIGH_ACCURACY, true),
        snoozeMinutes = prefs.getInt(KEY_SNOOZE, 5),
        volumeDismiss = prefs.getString(KEY_VOLUME_DISMISS, null)
            ?.let { name -> runCatching { VolumeDismiss.valueOf(name) }.getOrNull() }
            ?: VolumeDismiss.HOLD,
    )

    private companion object {
        const val KEY_SOUND = "alarm_sound"
        const val KEY_VIBRATE = "vibrate"
        const val KEY_IMPERIAL = "imperial"
        const val KEY_HIGH_ACCURACY = "high_accuracy"
        const val KEY_SNOOZE = "snooze_minutes"
        const val KEY_VOLUME_DISMISS = "volume_dismiss"
    }
}
