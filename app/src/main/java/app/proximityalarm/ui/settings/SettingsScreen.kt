package app.proximityalarm.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Column
import app.proximityalarm.container
import app.proximityalarm.tracking.LocationAlarmService
import app.proximityalarm.ui.components.CheckRow
import app.proximityalarm.ui.components.SectionTitle
import app.proximityalarm.ui.components.SettingRow
import app.proximityalarm.ui.components.SwitchRow
import app.proximityalarm.ui.rememberPermissionGate
import app.proximityalarm.ui.theme.Spacing
import app.proximityalarm.util.Permissions
import app.proximityalarm.util.openSettings
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = context.container.settings
    val s by store.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val gate = rememberPermissionGate { message -> scope.launch { snackbar.showSnackbar(message) } }

    var resumeCount by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumeCount++
        onPauseOrDispose { }
    }
    val checks = remember(resumeCount) { Checks.read(context) }

    val soundPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
            if (uri != null) store.update { it.copy(alarmSoundUri = uri.toString()) }
        }
    }
    val soundName = remember(s.alarmSoundUri) { soundTitle(context, s.alarmSoundUri) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SectionTitle("Alarm")
            SettingRow("Alarm sound", soundName, onClick = { soundPicker.launch(soundPickerIntent(s.alarmSoundUri)) })
            SwitchRow("Vibrate", checked = s.vibrate, onChange = { v -> store.update { it.copy(vibrate = v) } })
            SwitchRow(
                "Volume buttons dismiss the alarm",
                "Press either volume button while the alarm rings to switch it off, without looking at the screen.",
                checked = s.volumeDismiss,
                onChange = { v -> store.update { it.copy(volumeDismiss = v) } },
            )
            SettingRow("Snooze length", "How long Snooze waits before ringing again")
            ChoiceChips(listOf(2, 5, 10), selected = s.snoozeMinutes, label = { "$it min" }) { m -> store.update { it.copy(snoozeMinutes = m) } }
            SettingRow(
                "Test the alarm",
                "Rings in 5 seconds without moving anywhere. Lock the phone right after tapping to check the lock-screen alarm.",
                onClick = {
                    gate.run {
                        LocationAlarmService.send(context, LocationAlarmService.ACTION_TEST_ALARM)
                        scope.launch { snackbar.showSnackbar("Test alarm in 5 seconds. Lock your phone now.") }
                    }
                },
            )

            SectionTitle("Distance units")
            ChoiceChips(listOf(false, true), selected = s.imperialUnits, label = { if (it) "Feet and miles" else "Metres and kilometres" }) { imperial ->
                store.update { it.copy(imperialUnits = imperial) }
            }

            SectionTitle("GPS")
            SwitchRow(
                "High accuracy all the time",
                "On: GPS is used for the whole trip. Off: uses Wi-Fi and cell towers while far away to save battery. " +
                    "GPS is always used when you get close.",
                checked = s.highAccuracy,
                onChange = { v -> store.update { it.copy(highAccuracy = v) } },
            )

            SectionTitle("Will my alarm ring?")
            Text(
                "Each item below can silently stop a location alarm. Tap any item that isn't ticked to fix it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.m),
            )
            CheckRow("Precise location", "Allowed", "Not allowed. Tap to open app permissions", checks.preciseLocation) {
                context.openSettings(Permissions.appSettingsIntent(context))
            }
            CheckRow("Location services", "On", "Off. Tap to turn on", checks.locationOn) {
                context.openSettings(Permissions.locationSettings())
            }
            CheckRow("Notifications", "Allowed", "Blocked. The alarm screen and status won't show", checks.notifications) {
                context.openSettings(Permissions.notificationSettings(context))
            }
            if (Build.VERSION.SDK_INT >= 34) {
                CheckRow("Full-screen alarm", "Allowed", "Blocked. The alarm can't appear over the lock screen", checks.fullScreen) {
                    context.openSettings(Permissions.fullScreenIntentSettings(context))
                }
            }
            CheckRow("Alarm volume", "Above zero", "At zero. The alarm would only vibrate", checks.alarmVolumeOk) {
                context.openSettings(Permissions.soundSettings())
            }
            CheckRow(
                "Allow all the time",
                "Alarms resume by themselves after a restart",
                "Not set. After a restart you'll need to open the app once. Choose Location, then Allow all the time",
                checks.backgroundLocation,
            ) { context.openSettings(Permissions.appSettingsIntent(context)) }
            CheckRow(
                "Battery: unrestricted",
                "The phone won't put this app to sleep",
                "Optimised. Some phones close apps to save battery. Set this app to Unrestricted or Don't optimise",
                checks.batteryUnrestricted,
            ) { context.openSettings(Permissions.batteryOptimizationSettings()) }
            CheckRow("Battery Saver", "Not limiting GPS", "On, and may pause GPS while the screen is off", checks.batterySaverOk) {
                context.openSettings(Permissions.batterySaverSettings())
            }
            HorizontalDivider(Modifier.padding(vertical = Spacing.s))
            SettingRow(
                "Phone brand tips",
                "Samsung, Xiaomi, Oppo, Huawei and others add their own app killers. Opens dontkillmyapp.com",
                onClick = { context.openSettings(Intent(Intent.ACTION_VIEW, Uri.parse("https://dontkillmyapp.com"))) },
            )
            Spacer(Modifier.height(Spacing.xl))
        }
    }
}

@Composable
private fun <T> ChoiceChips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.padding(horizontal = Spacing.m), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
    }
}

private data class Checks(
    val preciseLocation: Boolean,
    val locationOn: Boolean,
    val notifications: Boolean,
    val fullScreen: Boolean,
    val alarmVolumeOk: Boolean,
    val backgroundLocation: Boolean,
    val batteryUnrestricted: Boolean,
    val batterySaverOk: Boolean,
) {
    companion object {
        fun read(context: Context) = Checks(
            preciseLocation = Permissions.hasFineLocation(context),
            locationOn = Permissions.isLocationEnabled(context),
            notifications = Permissions.hasNotifications(context),
            fullScreen = Permissions.canUseFullScreenIntent(context),
            alarmVolumeOk = !Permissions.isAlarmVolumeZero(context),
            backgroundLocation = Permissions.hasBackgroundLocation(context),
            batteryUnrestricted = Permissions.isIgnoringBatteryOptimizations(context),
            batterySaverOk = !Permissions.batterySaverMayStopGps(context),
        )
    }
}

private fun soundPickerIntent(current: String?): Intent =
    Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Alarm sound")
        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
        .putExtra(
            RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
            current?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
        )

private fun soundTitle(context: Context, uri: String?): String {
    if (uri == null) return "Phone's default alarm"
    return runCatching { RingtoneManager.getRingtone(context, Uri.parse(uri))?.getTitle(context) }.getOrNull()
        ?: "Custom sound"
}
