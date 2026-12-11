package app.proximityalarm.ui.active

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.proximityalarm.container
import app.proximityalarm.data.LocationAlarm
import app.proximityalarm.domain.AlarmStatus
import app.proximityalarm.domain.DistanceFormat
import app.proximityalarm.domain.ProximityEvaluator
import app.proximityalarm.tracking.GpsStatus
import app.proximityalarm.tracking.LocationAlarmService
import app.proximityalarm.tracking.TrackingSnapshot
import app.proximityalarm.tracking.TrackingState
import app.proximityalarm.ui.components.StatusPill
import app.proximityalarm.ui.rememberPermissionGate
import app.proximityalarm.ui.theme.DistanceReadout
import app.proximityalarm.ui.theme.Spacing
import app.proximityalarm.util.Permissions
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveAlarmScreen(alarmId: Long, onBack: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val controller = context.container.controller
    val alarm by remember(alarmId) { controller.observe(alarmId) }.collectAsStateWithLifecycle(initialValue = null)
    val tracking by TrackingState.snapshot.collectAsStateWithLifecycle()
    val settings by context.container.settings.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val gate = rememberPermissionGate { message -> scope.launch { snackbar.showSnackbar(message) } }

    // Ticks once a second so "updated 12 s ago" stays honest.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(alarm?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = { IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, contentDescription = "Edit alarm") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val a = alarm
        if (a == null) return@Scaffold
        Column(Modifier.fillMaxSize().padding(padding)) {
            DestinationMap(a, hasLocation = Permissions.hasFineLocation(context), modifier = Modifier.weight(1f))
            Surface(tonalElevation = 2.dp, shape = MaterialTheme.shapes.large) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = Spacing.m),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    StatusPill(a.status)
                    Readout(a, tracking, settings.imperialUnits)
                    TrackingLine(a, tracking, now)
                    if (a.status == AlarmStatus.WAITING_TO_EXIT) {
                        val armAt = a.radiusMeters + ProximityEvaluator.exitMarginFor(a.radiusMeters)
                        Text(
                            "You turned this on inside the zone, so it won't ring right away. " +
                                "It arms once you're ${DistanceFormat.format(armAt, settings.imperialUnits)} from the destination.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (tracking.batterySaverMayStopGps) {
                        Text(
                            "Battery Saver is on and may pause GPS while the screen is off.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    if (a.status.isMonitored) {
                        if (!tracking.running) {
                            Button(onClick = { gate.run { LocationAlarmService.sync(context) } }, modifier = Modifier.fillMaxWidth()) {
                                Text("Restart tracking")
                            }
                        }
                        OutlinedButton(
                            onClick = { scope.launch { controller.deactivate(a.id); onBack() } },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Turn off this alarm") }
                    } else {
                        Button(onClick = { gate.run { scope.launch { controller.activate(a.id) } } }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (a.status == AlarmStatus.TRIGGERED) "Use again" else "Turn on")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationMap(alarm: LocationAlarm, hasLocation: Boolean, modifier: Modifier) {
    val destination = LatLng(alarm.latitude, alarm.longitude)
    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(destination, 13f) }
    val marker = rememberMarkerState(position = destination)
    val color = MaterialTheme.colorScheme.primary
    GoogleMap(
        modifier = modifier.fillMaxWidth(),
        cameraPositionState = camera,
        properties = MapProperties(isMyLocationEnabled = hasLocation),
        uiSettings = MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false),
    ) {
        Marker(state = marker, title = alarm.name)
        Circle(center = destination, radius = alarm.radiusMeters, strokeColor = color, strokeWidth = 5f, fillColor = color.copy(alpha = 0.14f))
    }
}

/** The one big number on screen: how far until the alarm rings. */
@Composable
private fun Readout(alarm: LocationAlarm, tracking: TrackingSnapshot, imperial: Boolean) {
    val distance = tracking.distancesM[alarm.id]
    val toGo = distance?.let { it - alarm.radiusMeters }
    val headline = when {
        alarm.status == AlarmStatus.TRIGGERED -> "Arrived"
        !alarm.status.isMonitored -> "Off"
        toGo == null -> "Waiting for GPS"
        toGo <= 0 -> "In the zone"
        else -> DistanceFormat.format(toGo, imperial)
    }
    val isNumber = alarm.status.isMonitored && toGo != null && toGo > 0
    Text(
        headline,
        style = if (isNumber) DistanceReadout else MaterialTheme.typography.headlineMedium,
        color = if (isNumber) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    )
    if (distance != null && alarm.status.isMonitored) {
        val speed = tracking.speedMps
        val eta = if (speed != null && speed >= 1.5f && toGo != null && toGo > 0) {
            ", about ${(toGo / speed / 60).roundToInt().coerceAtLeast(1)} min at this speed"
        } else ""
        Text(
            "until it rings$eta. Destination is ${DistanceFormat.format(distance, imperial)} away; " +
                "the alarm zone is ${DistanceFormat.format(alarm.radiusMeters, imperial)} around it.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TrackingLine(alarm: LocationAlarm, tracking: TrackingSnapshot, now: Long) {
    if (!alarm.status.isMonitored) return
    val text = when {
        !tracking.running -> "Tracking is not running. Tap Restart tracking."
        tracking.gps == GpsStatus.LOCATION_OFF -> "Location is turned off on this phone."
        tracking.gps == GpsStatus.NO_SIGNAL -> "No GPS signal right now. Keeping watch; a window seat helps."
        tracking.gps == GpsStatus.STARTING -> "Getting a GPS fix…"
        else -> {
            val age = tracking.lastFixWallTime?.let { ((now - it) / 1000).coerceAtLeast(0) }
            val accuracy = tracking.accuracyM?.let { "accurate to ${it.roundToInt()} m" } ?: "accuracy unknown"
            val every = tracking.intervalMs?.let { ", checking every ${it / 1000} s" }.orEmpty()
            val weak = if (tracking.gps == GpsStatus.WEAK) "Weak GPS, " else "GPS "
            "$weak$accuracy, updated ${age ?: 0} s ago$every"
        }
    }
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
