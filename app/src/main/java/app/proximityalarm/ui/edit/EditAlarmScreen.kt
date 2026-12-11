package app.proximityalarm.ui.edit

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.proximityalarm.container
import app.proximityalarm.domain.DistanceFormat
import app.proximityalarm.domain.GeoMath
import app.proximityalarm.ui.rememberPermissionGate
import app.proximityalarm.ui.theme.Spacing
import app.proximityalarm.util.Permissions
import app.proximityalarm.util.Place
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.cos

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditAlarmScreen(alarmId: Long, onDone: () -> Unit) {
    val context = LocalContext.current
    val vm: EditAlarmViewModel = viewModel { EditAlarmViewModel(context.applicationContext as Application, alarmId) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val settings by context.container.settings.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val gate = rememberPermissionGate { message -> scope.launch { snackbar.showSnackbar(message) } }
    val framePaddingPx = with(LocalDensity.current) { 56.dp.roundToPx() }

    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(LatLng(20.0, 0.0), 2f) }
    val markerState = rememberMarkerState()
    var mapLoaded by remember { mutableStateOf(false) }
    var showCustomRadius by remember { mutableStateOf(false) }
    var hasLocation by remember { mutableStateOf(Permissions.hasFineLocation(context)) }
    LifecycleResumeEffect(Unit) {
        hasLocation = Permissions.hasFineLocation(context)
        onPauseOrDispose { }
    }

    LaunchedEffect(mapLoaded) { if (mapLoaded) vm.camera.collect { moveCamera(camera, it, framePaddingPx) } }
    LaunchedEffect(ui.pin) { ui.pin?.let { markerState.position = it } }
    LaunchedEffect(ui.saved) { if (ui.saved) onDone() }
    LaunchedEffect(ui.message) {
        ui.message?.let {
            snackbar.showSnackbar(it)
            vm.messageShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (alarmId > 0) "Edit alarm" else "New alarm") },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SearchBox(
                query = ui.query,
                results = ui.results,
                searching = ui.searching,
                onQuery = vm::onQueryChange,
                onSearch = vm::search,
                onPick = vm::pick,
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val pin = ui.pin
                val radiusColor = MaterialTheme.colorScheme.primary
                GoogleMap(
                    modifier = Modifier.matchParentSize(),
                    cameraPositionState = camera,
                    properties = MapProperties(isMyLocationEnabled = hasLocation),
                    uiSettings = MapUiSettings(myLocationButtonEnabled = false, zoomControlsEnabled = false, mapToolbarEnabled = false),
                    onMapClick = vm::onMapTap,
                    onMapLoaded = { mapLoaded = true },
                ) {
                    if (pin != null) {
                        Marker(state = markerState, title = ui.name.ifBlank { "Destination" })
                        Circle(
                            center = pin,
                            radius = ui.radiusM,
                            strokeColor = radiusColor,
                            strokeWidth = 5f,
                            fillColor = radiusColor.copy(alpha = 0.14f),
                        )
                    }
                }
                if (pin == null && !ui.loading) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        tonalElevation = 3.dp,
                        shadowElevation = 2.dp,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = Spacing.m),
                    ) {
                        Text(
                            "Tap the map to set your stop",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s),
                        )
                    }
                }
                SmallFloatingActionButton(
                    onClick = { gate.run { hasLocation = true; vm.useCurrentLocation() } },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.m),
                ) {
                    if (ui.locating) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.MyLocation, contentDescription = "Use my current location")
                    }
                }
            }
            DetailsPanel(
                ui = ui,
                imperial = settings.imperialUnits,
                onName = vm::onNameChange,
                onRadius = vm::onRadius,
                onCustomRadius = { showCustomRadius = true },
                onSave = { vm.save(activate = false) },
                onSaveAndStart = { gate.run { vm.save(activate = true) } },
            )
        }
    }

    if (showCustomRadius) {
        CustomRadiusDialog(
            imperial = settings.imperialUnits,
            onDismiss = { showCustomRadius = false },
            onConfirm = { meters ->
                vm.onRadius(meters)
                showCustomRadius = false
            },
        )
    }
}

@Composable
private fun SearchBox(
    query: String,
    results: List<Place>,
    searching: Boolean,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onPick: (Place) -> Unit,
) {
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.m, vertical = Spacing.s)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search a place or address") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                when {
                    searching -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    query.isNotEmpty() -> IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, contentDescription = "Clear search") }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); onSearch() }),
            shape = MaterialTheme.shapes.medium,
        )
        if (results.isNotEmpty()) {
            Card(Modifier.fillMaxWidth().padding(top = Spacing.xs)) {
                results.forEach { place ->
                    ListItem(
                        headlineContent = { Text(place.label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { Icon(Icons.Outlined.Place, contentDescription = null) },
                        modifier = Modifier.clickable {
                            focus.clearFocus()
                            onPick(place)
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsPanel(
    ui: EditUiState,
    imperial: Boolean,
    onName: (String) -> Unit,
    onRadius: (Double) -> Unit,
    onCustomRadius: () -> Unit,
    onSave: () -> Unit,
    onSaveAndStart: () -> Unit,
) {
    Surface(tonalElevation = 2.dp, shadowElevation = 12.dp, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val pin = ui.pin
            if (pin != null) {
                Column {
                    Text(ui.address ?: "Finding the address…", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        String.format(Locale.US, "%.5f, %.5f", pin.latitude, pin.longitude),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            OutlinedTextField(
                value = ui.name,
                onValueChange = onName,
                label = { Text("Name") },
                placeholder = { Text("e.g. Home stop") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Ring when I'm within", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                DistanceFormat.PRESETS_M.forEach { meters ->
                    FilterChip(
                        selected = ui.radiusM == meters,
                        onClick = { onRadius(meters) },
                        label = { Text(DistanceFormat.format(meters, imperial)) },
                    )
                }
                val isCustom = ui.radiusM !in DistanceFormat.PRESETS_M
                FilterChip(
                    selected = isCustom,
                    onClick = onCustomRadius,
                    label = { Text(if (isCustom) "Custom: ${DistanceFormat.format(ui.radiusM, imperial)}" else "Custom") },
                )
            }
            if (ui.radiusM < 150) {
                Text(
                    "Inside a bus or train GPS is often 20–50 m off, so a small zone can ring late. 250 m or more is safer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            val alreadyOn = ui.existing?.status?.isMonitored == true
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (alreadyOn) {
                    Button(onClick = onSave, enabled = pin != null, modifier = Modifier.weight(1f)) { Text("Save changes") }
                } else {
                    OutlinedButton(onClick = onSave, enabled = pin != null, modifier = Modifier.weight(1f)) { Text("Save") }
                    Button(onClick = onSaveAndStart, enabled = pin != null, modifier = Modifier.weight(1f)) { Text("Save and turn on") }
                }
            }
        }
    }
}

@Composable
private fun CustomRadiusDialog(imperial: Boolean, onDismiss: () -> Unit, onConfirm: (Double) -> Unit) {
    var text by remember { mutableStateOf("") }
    val unit = DistanceFormat.inputUnit(imperial)
    val meters = text.toDoubleOrNull()?.let { DistanceFormat.inputToMeters(it, imperial) }
    val valid = meters != null && meters in DistanceFormat.MIN_RADIUS_M..DistanceFormat.MAX_RADIUS_M
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom distance") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { value -> text = value.filter { it.isDigit() || it == '.' } },
                label = { Text("Distance in $unit") },
                singleLine = true,
                isError = text.isNotEmpty() && !valid,
                supportingText = {
                    Text(
                        "Between ${DistanceFormat.format(DistanceFormat.MIN_RADIUS_M, imperial)} " +
                            "and ${DistanceFormat.format(DistanceFormat.MAX_RADIUS_M, imperial)}",
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = { TextButton(onClick = { meters?.let(onConfirm) }, enabled = valid) { Text("Set distance") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private suspend fun moveCamera(state: CameraPositionState, target: CameraTarget, paddingPx: Int) {
    val update = if (target.radiusM != null) {
        CameraUpdateFactory.newLatLngBounds(circleBounds(target.position, target.radiusM), paddingPx)
    } else {
        CameraUpdateFactory.newLatLngZoom(target.position, 14f)
    }
    try {
        if (target.animate) state.animate(update, 600) else state.move(update)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // newLatLngBounds fails if the map has no size yet; fall back to a plain zoom.
        state.move(CameraUpdateFactory.newLatLngZoom(target.position, 14f))
    }
}

private fun circleBounds(center: LatLng, radiusM: Double): LatLngBounds {
    val dLat = Math.toDegrees(radiusM / GeoMath.EARTH_RADIUS_M)
    val dLon = Math.toDegrees(radiusM / (GeoMath.EARTH_RADIUS_M * cos(Math.toRadians(center.latitude))))
    return LatLngBounds(LatLng(center.latitude - dLat, center.longitude - dLon), LatLng(center.latitude + dLat, center.longitude + dLon))
}
