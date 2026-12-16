package app.proximityalarm.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import app.proximityalarm.container
import app.proximityalarm.tracking.LocationAlarmService

/**
 * Loops the alarm sound on the ALARM audio stream (follows the phone's alarm volume and is allowed through
 * Do Not Disturb by default) and vibrates until stopped. Lives in the service, so it works with the screen
 * off and even if the full-screen activity is blocked.
 */
class AlarmRinger(private val context: Context) {
    private var player: MediaPlayer? = null

    /** Lets the volume buttons dismiss the alarm even when the alarm screen is not showing (best effort). */
    private val volumeKeys = VolumeKeyCatcher(context) {
        LocationAlarmService.send(context, LocationAlarmService.ACTION_DISMISS)
    }

    private val vibrator: Vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    fun start(customSoundUri: String?, vibrate: Boolean) {
        stop()
        val candidates = listOfNotNull(
            customSoundUri?.let(Uri::parse),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
        )
        // Falls back through the list if a chosen sound was deleted or cannot be read.
        player = candidates.firstNotNullOfOrNull(::createPlayer)?.also { it.start() }
        if (vibrate) startVibration()
        if (context.container.settings.current.volumeDismiss) volumeKeys.start()
    }

    fun stop() {
        player?.let {
            runCatching { it.stop() }
            it.release()
        }
        player = null
        vibrator.cancel()
        volumeKeys.stop()
    }

    private fun createPlayer(uri: Uri): MediaPlayer? {
        val mp = MediaPlayer()
        return try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            mp.setDataSource(context, uri)
            mp.isLooping = true
            mp.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK) // keeps playing with the screen off
            mp.prepare()
            mp
        } catch (e: Exception) {
            Log.w("AlarmRinger", "Cannot play $uri", e)
            mp.release()
            null
        }
    }

    private fun startVibration() {
        if (!vibrator.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }
}
