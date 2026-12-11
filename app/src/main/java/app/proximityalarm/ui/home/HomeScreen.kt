package app.proximityalarm.ui.home

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AddLocationAlt
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.proximityalarm.container
import app.proximityalarm.data.LocationAlarm
import app.proximityalarm.domain.AlarmStatus
import app.proximityalarm.domain.DistanceFormat
import app.proximityalarm.tracking.TrackingState
import app.proximityalarm.ui.components.FixItCard
import app.proximityalarm.ui.components.StatusPill
import app.proximityalarm.ui.rememberPermissionGate
import app.proximityalarm.ui.theme.Spacing
import app.proximityalarm.util.Permissions
import app.proximityalarm.util.openSettings
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNewAlarm: () -> Unit,
    onOpenAlarm: (LocationAlarm) -> Unit,
    onEditAlarm: (Long) -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val vm: HomeViewModel = viewModel { HomeViewModel(context.container.controller) }
    val alarms by vm.alarms.collectAsStateWithLifecycle()
    val tracking by TrackingState.snapshot.collectAsStateWithLifecycle()
    val settings by context.container.settings.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val gate = rememberPermissionGate { message -> scope.launch { snackbar.showSnackbar(message) } }
    var toDelete by remember { mutableStateOf<LocationAlarm?>(null) }

    // Re-check permissions and settings every time the user comes back (e.g. from the Settings app).
    var resumeCount by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumeCount++
        onPauseOrDispose { }
    }
    val anyOn = alarms.orEmpty().any { it.status.isMonitored }
    val problems = remember(resumeCount, anyOn) { reliabilityProblems(context, anyOn) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Proximity Alarm") },
                actions = { IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNewAlarm,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New alarm") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val list = alarms
        when {
            list == null -> Box(Modifier.fillMaxSize().padding(padding))
            list.isEmpty() -> EmptyState(Modifier.padding(padding))
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = Spacing.m, end = Spacing.m, top = Spacing.s, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(problems, key = { it.title }) { p ->
                    FixItCard(p.title, p.body, p.action) { context.openSettings(p.intent) }
                }
                items(list, key = { it.id }) { alarm ->
                    AlarmCard(
                        alarm = alarm,
                        distanceM = tracking.distancesM[alarm.id],
                        imperial = settings.imperialUnits,
                        onToggle = { on -> if (on) gate.run { vm.turnOn(alarm) } else vm.turnOff(alarm) },
                        onReuse = { gate.run { vm.turnOn(alarm) } },
                        onClick = { onOpenAlarm(alarm) },
                        onEdit = { onEditAlarm(alarm.id) },
                        onDelete = { toDelete = alarm },
                    )
                }
            }
        }
    }

    toDelete?.let { alarm ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete \"${alarm.name}\"?") },
            text = { Text("This removes the alarm from this phone.") },
            confirmButton = { TextButton(onClick = { vm.delete(alarm); toDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AlarmCard(
    alarm: LocationAlarm,
    distanceM: Double?,
    imperial: Boolean,
    onToggle: (Boolean) -> Unit,
    onReuse: () -> Unit,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = Spacing.m, end = Spacing.s, top = Spacing.m, bottom = Spacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(alarm.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        alarm.address ?: String.format(Locale.US, "%.5f, %.5f", alarm.latitude, alarm.longitude),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(Spacing.s))
                if (alarm.status == AlarmStatus.TRIGGERED) {
                    FilledTonalButton(onClick = onReuse) { Text("Use again") }
                } else {
                    Switch(checked = alarm.status.isMonitored, onCheckedChange = onToggle)
                }
            }
            if (alarm.status.isMonitored && distanceM != null) {
                val toGo = max(0.0, distanceM - alarm.radiusMeters)
                Text(
                    if (toGo == 0.0) "Inside the alarm zone" else "${DistanceFormat.format(toGo, imperial)} to go",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = Spacing.s),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = Spacing.s)) {
                StatusPill(alarm.status)
                Spacer(Modifier.width(Spacing.s))
                Text(
                    "Rings within ${DistanceFormat.format(alarm.radiusMeters, imperial)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, contentDescription = "Edit ${alarm.name}") }
                IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, contentDescription = "Delete ${alarm.name}") }
            }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Outlined.AddLocationAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
        Spacer(Modifier.height(Spacing.m))
        Text("No alarms yet", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(Spacing.s))
        Text(
            "Pick your stop on the map and choose how close you want to be when it rings. " +
                "Then put the phone in your pocket.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private data class Problem(val title: String, val body: String, val action: String, val intent: Intent)

/** Everything that would stop an active alarm from ringing, most serious first. */
private fun reliabilityProblems(context: Context, anyOn: Boolean): List<Problem> = buildList {
    if (!anyOn) return@buildList
    if (!Permissions.hasFineLocation(context)) {
        add(Problem("Location permission is off", "Your alarms can't see where you are.", "Allow", Permissions.appSettingsIntent(context)))
    }
    if (!Permissions.isLocationEnabled(context)) {
        add(Problem("Location is turned off", "Turn on location so your alarms can ring.", "Turn on", Permissions.locationSettings()))
    }
    if (Permissions.isAlarmVolumeZero(context)) {
        add(Problem("Alarm volume is at zero", "The alarm would only vibrate. Raise the alarm volume.", "Sound settings", Permissions.soundSettings()))
    }
    if (Permissions.batterySaverMayStopGps(context)) {
        add(Problem("Battery Saver can pause GPS", "With the screen off, Battery Saver may stop location updates. Turn it off for the trip.", "Battery Saver", Permissions.batterySaverSettings()))
    }
    if (!Permissions.canUseFullScreenIntent(context)) {
        add(Problem("Lock-screen alarm is blocked", "Allow full-screen notifications so the alarm screen appears when the phone is locked.", "Allow", Permissions.fullScreenIntentSettings(context)))
    }
    if (!Permissions.hasBackgroundLocation(context)) {
        add(Problem("Resume after restart", "Choose \"Allow all the time\" under Location so alarms restart by themselves if the phone reboots.", "Open settings", Permissions.appSettingsIntent(context)))
    }
}
