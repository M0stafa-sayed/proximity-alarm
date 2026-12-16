package app.proximityalarm.alarm

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.proximityalarm.container
import app.proximityalarm.domain.DistanceFormat
import app.proximityalarm.tracking.LocationAlarmService
import app.proximityalarm.tracking.TrackingState
import app.proximityalarm.ui.theme.AlarmPalette
import app.proximityalarm.ui.theme.ProximityAlarmTheme

/**
 * Full-screen alarm over the lock screen. It only shows state and sends Dismiss/Snooze to the service;
 * the service owns the sound, so closing this screen never silences an alarm by accident.
 */
class AlarmRingingActivity : ComponentActivity() {
    private var dismissedByKey = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        val alarmId = intent.getLongExtra(EXTRA_ID, 0L)
        val name = intent.getStringExtra(EXTRA_NAME) ?: "your destination"

        setContent {
            ProximityAlarmTheme {
                val tracking by TrackingState.snapshot.collectAsStateWithLifecycle()
                val settings by container.settings.state.collectAsStateWithLifecycle()
                // Close when the alarm is dismissed or snoozed from the notification instead.
                LaunchedEffect(tracking.ringingAlarmId) {
                    if (tracking.ringingAlarmId != alarmId) finish()
                }
                RingingScreen(
                    name = name,
                    distance = tracking.distancesM[alarmId]?.let { DistanceFormat.format(it, settings.imperialUnits) },
                    snoozeMinutes = settings.snoozeMinutes,
                    hint = if (settings.volumeDismiss) "Press a volume button to dismiss" else null,
                    onDismiss = {
                        LocationAlarmService.send(this, LocationAlarmService.ACTION_DISMISS)
                        finish()
                    },
                    onSnooze = {
                        LocationAlarmService.send(this, LocationAlarmService.ACTION_SNOOZE)
                        finish()
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }

    /** Either volume button dismisses the alarm (unless switched off in Settings). The press is consumed. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (isVolumeKey(keyCode) && container.settings.current.volumeDismiss) {
            dismissFromVolumeKey()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (isVolumeKey(keyCode) && container.settings.current.volumeDismiss) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun isVolumeKey(keyCode: Int) = keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN

    private fun dismissFromVolumeKey() {
        if (dismissedByKey) return
        dismissedByKey = true
        LocationAlarmService.send(this, LocationAlarmService.ACTION_DISMISS)
        finish()
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    companion object {
        private const val EXTRA_ID = "alarm_id"
        private const val EXTRA_NAME = "alarm_name"

        fun intent(context: Context, alarmId: Long, name: String): Intent =
            Intent(context, AlarmRingingActivity::class.java)
                .putExtra(EXTRA_ID, alarmId)
                .putExtra(EXTRA_NAME, name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    }
}

@Composable
private fun RingingScreen(
    name: String,
    distance: String?,
    snoozeMinutes: Int,
    hint: String?,
    onDismiss: () -> Unit,
    onSnooze: () -> Unit,
) {
    BackHandler { /* a deliberate choice is required: Dismiss or Snooze */ }
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "ring",
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AlarmPalette.background)
            .systemBarsPadding()
            .padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Spacer(Modifier.height(8.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // The radius ring pulsing around the destination pin: the app's one loud moment.
            Box(
                Modifier
                    .size(168.dp)
                    .scale(pulse)
                    .border(6.dp, AlarmPalette.signal, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Place, contentDescription = null, tint = AlarmPalette.onBackground, modifier = Modifier.size(72.dp))
            }
            Spacer(Modifier.height(40.dp))
            Text("Get ready to get off", style = MaterialTheme.typography.titleMedium, color = AlarmPalette.signal)
            Spacer(Modifier.height(8.dp))
            Text(
                name,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold,
                color = AlarmPalette.onBackground,
                textAlign = TextAlign.Center,
            )
            if (distance != null) {
                Spacer(Modifier.height(8.dp))
                Text("$distance away", style = MaterialTheme.typography.titleLarge, color = AlarmPalette.onBackgroundMuted)
            }
        }
        Column(Modifier.fillMaxWidth()) {
            if (hint != null) {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AlarmPalette.onBackgroundMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                )
            }
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(72.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AlarmPalette.signal, contentColor = AlarmPalette.background),
            ) { Text("Dismiss", style = MaterialTheme.typography.titleLarge) }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onSnooze,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AlarmPalette.onBackground),
            ) { Text("Snooze $snoozeMinutes min", style = MaterialTheme.typography.titleMedium) }
        }
    }
}
