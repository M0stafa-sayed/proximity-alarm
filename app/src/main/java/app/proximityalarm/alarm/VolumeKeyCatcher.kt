package app.proximityalarm.alarm

import android.content.Context
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Catches the hardware volume buttons while an alarm rings and the alarm screen is not in front (phone locked and
 * the full-screen alarm blocked, or another app on screen). It registers a short-lived media session that claims
 * the volume keys, which is the only way an app can see them in the background, and releases it as soon as the
 * alarm stops so the buttons behave normally again.
 *
 * Best effort: some phones route volume keys differently. The alarm screen has its own handling in
 * [AlarmRingingActivity], which is what normally applies when the screen turns on for the alarm.
 */
class VolumeKeyCatcher(private val context: Context, private val onDismiss: () -> Unit) {
    private var session: MediaSession? = null
    private val main = Handler(Looper.getMainLooper())

    fun start() {
        stop()
        try {
            val s = MediaSession(context, "ProximityAlarmVolumeKeys")
            s.setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0L, 1f).build())
            s.setPlaybackToRemote(
                object : VolumeProvider(VOLUME_CONTROL_RELATIVE, 100, 50) {
                    override fun onAdjustVolume(direction: Int) {
                        main.post { onDismiss() }
                    }
                },
            )
            s.isActive = true
            session = s
        } catch (e: Exception) {
            Log.w("VolumeKeyCatcher", "Could not claim the volume keys", e)
        }
    }

    fun stop() {
        session?.let {
            runCatching {
                it.isActive = false
                it.release()
            }
        }
        session = null
    }
}
