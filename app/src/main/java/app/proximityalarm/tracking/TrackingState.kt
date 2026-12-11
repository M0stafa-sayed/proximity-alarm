package app.proximityalarm.tracking

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class GpsStatus { STARTING, OK, WEAK, NO_SIGNAL, LOCATION_OFF }

data class TrackingSnapshot(
    val running: Boolean = false,
    val gps: GpsStatus = GpsStatus.STARTING,
    val lastFixWallTime: Long? = null,
    val accuracyM: Float? = null,
    val speedMps: Float? = null,
    val intervalMs: Long? = null,
    val distancesM: Map<Long, Double> = emptyMap(),
    val ringingAlarmId: Long? = null,
    val snoozedAlarmId: Long? = null,
    val snoozedUntil: Long? = null,
    val batterySaverMayStopGps: Boolean = false,
)

/** Live, in-memory state written by the service and read by the screens. Nothing here is persisted. */
object TrackingState {
    private val _snapshot = MutableStateFlow(TrackingSnapshot())
    val snapshot: StateFlow<TrackingSnapshot> = _snapshot.asStateFlow()

    fun update(transform: (TrackingSnapshot) -> TrackingSnapshot) = _snapshot.update(transform)
    fun reset() {
        _snapshot.value = TrackingSnapshot()
    }
}
