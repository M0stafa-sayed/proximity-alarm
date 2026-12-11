package app.proximityalarm.ui.edit

import android.annotation.SuppressLint
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.proximityalarm.container
import app.proximityalarm.data.LocationAlarm
import app.proximityalarm.util.GeocoderHelper
import app.proximityalarm.util.Permissions
import app.proximityalarm.util.Place
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class EditUiState(
    val loading: Boolean = true,
    val existing: LocationAlarm? = null,
    val name: String = "",
    val pin: LatLng? = null,
    val address: String? = null,
    val radiusM: Double = 500.0,
    val query: String = "",
    val results: List<Place> = emptyList(),
    val searching: Boolean = false,
    val locating: Boolean = false,
    val message: String? = null,
    val saved: Boolean = false,
)

/** Where the map should move. With a radius, the whole circle is framed. */
data class CameraTarget(val position: LatLng, val radiusM: Double?, val animate: Boolean = true)

class EditAlarmViewModel(app: Application, private val alarmId: Long) : AndroidViewModel(app) {
    private val appContext: Application = app
    private val controller = app.container.controller
    private val geocoder = GeocoderHelper(app)
    private val fused = LocationServices.getFusedLocationProviderClient(app)

    private val _ui = MutableStateFlow(EditUiState())
    val ui: StateFlow<EditUiState> = _ui.asStateFlow()

    // A channel, not a StateFlow: each camera move happens once, and moves sent before the map is ready wait for it.
    private val _camera = Channel<CameraTarget>(Channel.BUFFERED)
    val camera = _camera.receiveAsFlow()

    private var nameTypedByUser = false
    private var lookupJob: Job? = null

    init {
        viewModelScope.launch {
            val existing = if (alarmId > 0) controller.get(alarmId) else null
            if (existing != null) {
                nameTypedByUser = true
                val pin = LatLng(existing.latitude, existing.longitude)
                _ui.update {
                    it.copy(loading = false, existing = existing, name = existing.name, pin = pin, address = existing.address, radiusM = existing.radiusMeters)
                }
                _camera.trySend(CameraTarget(pin, existing.radiusMeters, animate = false))
            } else {
                _ui.update { it.copy(loading = false) }
                lastKnownPosition()?.let { _camera.trySend(CameraTarget(it, radiusM = null, animate = false)) }
            }
        }
    }

    fun onMapTap(position: LatLng) = placePin(position, knownAddress = null, moveCamera = false)

    fun onNameChange(value: String) {
        nameTypedByUser = true
        _ui.update { it.copy(name = value) }
    }

    fun onQueryChange(value: String) = _ui.update { it.copy(query = value, results = if (value.isEmpty()) emptyList() else it.results) }

    fun onRadius(meters: Double) {
        _ui.update { it.copy(radiusM = meters) }
        _ui.value.pin?.let { _camera.trySend(CameraTarget(it, meters)) }
    }

    fun search() {
        val query = _ui.value.query.trim()
        if (query.isEmpty()) return
        viewModelScope.launch {
            _ui.update { it.copy(searching = true, results = emptyList()) }
            val places = geocoder.search(query)
            _ui.update {
                it.copy(
                    searching = false,
                    results = places,
                    message = if (places.isEmpty()) "No places found. Check your internet connection, or tap the map to drop a pin." else null,
                )
            }
        }
    }

    fun pick(place: Place) {
        _ui.update { it.copy(query = "", results = emptyList()) }
        placePin(LatLng(place.latitude, place.longitude), knownAddress = place.label, moveCamera = true)
    }

    @SuppressLint("MissingPermission") // the screen runs the permission gate first; checked again below
    fun useCurrentLocation() {
        if (!Permissions.hasFineLocation(appContext)) return
        viewModelScope.launch {
            _ui.update { it.copy(locating = true) }
            val location = runCatching {
                fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token).await()
            }.getOrNull()
            _ui.update { it.copy(locating = false) }
            if (location == null) {
                _ui.update { it.copy(message = "Couldn't get a GPS fix. Try near a window or outdoors.") }
            } else {
                placePin(LatLng(location.latitude, location.longitude), knownAddress = null, moveCamera = true)
            }
        }
    }

    fun messageShown() = _ui.update { it.copy(message = null) }

    fun save(activate: Boolean) {
        val state = _ui.value
        val pin = state.pin ?: return
        viewModelScope.launch {
            val base = state.existing ?: LocationAlarm(name = "", latitude = 0.0, longitude = 0.0, address = null, radiusMeters = 0.0)
            val alarm = base.copy(
                name = state.name.trim().ifEmpty { "Destination" },
                latitude = pin.latitude,
                longitude = pin.longitude,
                address = state.address,
                radiusMeters = state.radiusM,
            )
            // Editing an alarm that is already on re-arms it with the new pin and radius.
            val keepOn = state.existing?.status?.isMonitored == true
            controller.save(alarm, activate = activate || keepOn)
            _ui.update { it.copy(saved = true) }
        }
    }

    private fun placePin(position: LatLng, knownAddress: String?, moveCamera: Boolean) {
        _ui.update { it.copy(pin = position, address = knownAddress, results = emptyList()) }
        if (moveCamera) _camera.trySend(CameraTarget(position, _ui.value.radiusM))
        if (knownAddress != null) {
            if (!nameTypedByUser) _ui.update { it.copy(name = shortName(knownAddress)) }
            return
        }
        lookupJob?.cancel()
        lookupJob = viewModelScope.launch {
            val address = geocoder.reverse(position.latitude, position.longitude) ?: return@launch
            _ui.update { state ->
                if (state.pin != position) state
                else state.copy(address = address, name = if (nameTypedByUser) state.name else shortName(address))
            }
        }
    }

    private fun shortName(address: String) = address.substringBefore(',').trim().take(40)

    @SuppressLint("MissingPermission")
    private suspend fun lastKnownPosition(): LatLng? {
        if (!Permissions.hasFineLocation(appContext)) return null
        return runCatching { fused.lastLocation.await() }.getOrNull()?.let { LatLng(it.latitude, it.longitude) }
    }
}
