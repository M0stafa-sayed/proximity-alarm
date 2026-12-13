package app.proximityalarm.tracking

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.text.format.DateFormat
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.proximityalarm.alarm.AlarmRinger
import app.proximityalarm.alarm.Notifications
import app.proximityalarm.container
import app.proximityalarm.data.LocationAlarm
import app.proximityalarm.domain.AlarmStatus
import app.proximityalarm.domain.Decision
import app.proximityalarm.domain.DistanceFormat
import app.proximityalarm.domain.Fix
import app.proximityalarm.domain.ProximityEvaluator
import app.proximityalarm.domain.UpdatePolicy
import app.proximityalarm.util.Permissions
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Date

/**
 * The heart of the app: a foreground service of type "location".
 *
 * Why a foreground service and not the Geofencing API: geofence events on Android are batched and can
 * arrive minutes late, and a bus covers 500 m in about 35 s. A foreground service gets continuous fixes while
 * the screen is locked, at the cost of a permanent notification, which Android requires and which also tells
 * the user that tracking is on.
 *
 * Responsibilities: watch the active alarms in Room, request GPS at an adaptive rate (UpdatePolicy), run every
 * fix through ProximityEvaluator, and own the ringing (sound + vibration + full-screen notification) so the alarm
 * works even when the activity cannot be shown.
 */
class LocationAlarmService : LifecycleService() {

    private lateinit var fused: FusedLocationProviderClient
    private lateinit var ringer: AlarmRinger
    private val evaluator = ProximityEvaluator()

    private var monitored: List<LocationAlarm> = emptyList()
    /** Statuses this service wrote that Room has not echoed back yet; stops a stale emission undoing them. */
    private val pendingStatus = HashMap<Long, AlarmStatus>()
    private var plan: UpdatePolicy.Plan? = null
    private var observing = false
    private var startedElapsedMs = 0L
    private var lastFixElapsedMs = 0L

    private var ringingAlarm: LocationAlarm? = null
    private var snoozedAlarm: LocationAlarm? = null
    private var snoozeJob: Job? = null
    private var testPending = false
    private var timerWakeLock: PowerManager.WakeLock? = null
    private var lastNotificationKey: String? = null
    private var lastGateCheckMs = 0L

    private val dao get() = container.alarmDao
    private val settings get() = container.settings.current

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let(::onLocation)
        }

        override fun onLocationAvailability(availability: LocationAvailability) {
            if (!availability.isLocationAvailable) refreshHealth()
        }
    }

    override fun onCreate() {
        super.onCreate()
        fused = LocationServices.getFusedLocationProviderClient(this)
        ringer = AlarmRinger(this)
        startedElapsedMs = SystemClock.elapsedRealtime()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // startForeground must come first: Android kills a service started with startForegroundService()
        // that does not call it within a few seconds.
        if (!enterForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (container.gate.isBlocked) {
            // The developer has switched this version off: leave straight away.
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_DISMISS -> dismiss()
            ACTION_SNOOZE -> snooze()
            ACTION_STOP_ALL -> lifecycleScope.launch { dao.deactivateAll() }
            ACTION_TEST_ALARM -> scheduleTestAlarm()
            else -> Unit // ACTION_SYNC, or a null intent when Android restarts the service after killing it
        }
        if (!observing) {
            observing = true
            checkGate()
            observeAlarms()
            watchHealth()
        }
        // Ask Android to recreate the service if it kills the process for memory.
        return START_STICKY
    }

    override fun onDestroy() {
        stopLocationUpdates()
        ringer.stop()
        releaseTimerWakeLock()
        Notifications.cancelRinging(this)
        TrackingState.reset()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- foreground + alarms

    private fun enterForeground(): Boolean = try {
        val (title, text) = notificationContent()
        ServiceCompat.startForeground(
            this,
            Notifications.ID_TRACKING,
            Notifications.tracking(this, title, text),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
        )
        TrackingState.update { it.copy(running = true) }
        true
    } catch (e: Exception) {
        // Android 12+: ForegroundServiceStartNotAllowedException when started from the background without
        // an exemption. Android 14+: SecurityException when location permission is missing or not usable
        // from the background. Either way: tell the user one tap in the app resumes monitoring.
        Log.w(TAG, "Could not enter foreground", e)
        Notifications.showResumePrompt(this)
        false
    }

    private fun observeAlarms() {
        lifecycleScope.launch {
            dao.observeAll().distinctUntilChanged().collect { all ->
                val effective = all.map { alarm ->
                    when (val pending = pendingStatus[alarm.id]) {
                        null -> alarm
                        alarm.status -> alarm.also { pendingStatus.remove(alarm.id) }
                        else -> alarm.copy(status = pending)
                    }
                }
                val ids = all.mapTo(HashSet()) { it.id }
                pendingStatus.keys.retainAll(ids)
                val next = effective.filter { it.status.isMonitored }
                monitored.filter { old -> next.none { it.id == old.id } }.forEach { evaluator.forget(it.id) }
                monitored = next

                if (monitored.isEmpty()) {
                    stopLocationUpdates()
                    stopIfIdle()
                } else {
                    // A newly switched-on alarm needs a fresh, fast fix to decide ARMED vs WAITING_TO_EXIT.
                    if (plan == null || monitored.any { it.status == AlarmStatus.ARMING }) {
                        requestUpdates(UpdatePolicy.plan(null, null, settings.highAccuracy))
                    }
                    updateNotification()
                }
            }
        }
    }

    private fun onLocation(location: Location) {
        val fix = Fix(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyM = if (location.hasAccuracy()) location.accuracy else Float.MAX_VALUE,
            speedMps = if (location.hasSpeed()) location.speed else null,
            ageMs = (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000,
            timeMs = location.elapsedRealtimeNanos / 1_000_000,
        )
        lastFixElapsedMs = SystemClock.elapsedRealtime()

        val distances = HashMap<Long, Double>()
        var nearestBoundary: Double? = null
        var needFast = false
        val stillMonitored = ArrayList<LocationAlarm>()

        for (alarm in monitored) {
            val result = evaluator.evaluate(alarm.id, alarm.status, alarm.latitude, alarm.longitude, alarm.radiusMeters, fix)
            distances[alarm.id] = result.distanceM
            val newStatus = when (result.decision) {
                Decision.TRIGGER -> AlarmStatus.TRIGGERED
                Decision.ARM -> AlarmStatus.ARMED
                Decision.WAIT_FOR_EXIT -> AlarmStatus.WAITING_TO_EXIT
                Decision.IGNORE_FIX, Decision.NO_CHANGE -> alarm.status
            }
            if (newStatus != alarm.status) persistStatus(alarm.id, newStatus)
            if (newStatus == AlarmStatus.TRIGGERED) {
                startRinging(alarm)
                continue
            }
            stillMonitored += alarm.copy(status = newStatus)
            val boundary = ProximityEvaluator.distanceToBoundary(newStatus, result.distanceM, alarm.radiusMeters)
            if (boundary == null) needFast = true else nearestBoundary = minOf(nearestBoundary ?: boundary, boundary)
        }
        monitored = stillMonitored

        TrackingState.update {
            it.copy(
                gps = if (fix.accuracyM > WEAK_ACCURACY_M) GpsStatus.WEAK else GpsStatus.OK,
                lastFixWallTime = System.currentTimeMillis(),
                accuracyM = if (location.hasAccuracy()) location.accuracy else null,
                speedMps = fix.speedMps,
                distancesM = it.distancesM + distances,
            )
        }

        if (monitored.isEmpty()) {
            stopLocationUpdates()
            stopIfIdle()
        } else {
            val boundary = if (needFast) null else nearestBoundary
            requestUpdates(UpdatePolicy.plan(boundary, fix.speedMps, settings.highAccuracy))
        }
        updateNotification()
    }

    private fun persistStatus(id: Long, status: AlarmStatus) {
        pendingStatus[id] = status
        val triggeredAt = if (status == AlarmStatus.TRIGGERED) System.currentTimeMillis() else null
        lifecycleScope.launch { dao.setStatus(id, status, triggeredAt) }
    }

    // ---------------------------------------------------------------- GPS requests

    @SuppressLint("MissingPermission") // checked just below
    private fun requestUpdates(next: UpdatePolicy.Plan) {
        if (next == plan) return
        if (!Permissions.hasFineLocation(this)) {
            Notifications.showProblem(this, "Location permission was removed, so alarms are paused. Open the app to fix it.")
            stopLocationUpdates()
            return
        }
        plan = next
        val priority = if (next.highAccuracy) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY
        val request = LocationRequest.Builder(priority, next.intervalMs)
            .setMinUpdateIntervalMillis(next.intervalMs / 2)
            .build()
        // Re-registering the same callback replaces the previous request.
        fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
            .addOnFailureListener { Log.w(TAG, "requestLocationUpdates failed", it) }
        TrackingState.update { it.copy(intervalMs = next.intervalMs) }
    }

    private fun stopLocationUpdates() {
        fused.removeLocationUpdates(callback)
        plan = null
    }

    /** Detects "no fix for a while", location switched off, and Battery Saver restricting GPS. */
    private fun watchHealth() {
        lifecycleScope.launch {
            while (isActive) {
                delay(15_000)
                refreshHealth()
            }
        }
    }

    /** Asks the off-switch file whether this version may keep running; if not, every alarm is switched off. */
    private fun checkGate() {
        lastGateCheckMs = SystemClock.elapsedRealtime()
        lifecycleScope.launch { container.gate.refresh() }
    }

    private fun refreshHealth() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastGateCheckMs > GATE_CHECK_INTERVAL_MS) checkGate()
        val silenceLimit = maxOf(45_000L, 3 * (plan?.intervalMs ?: 0L))
        val sinceLastFix = now - (if (lastFixElapsedMs == 0L) startedElapsedMs else lastFixElapsedMs)
        val current = TrackingState.snapshot.value.gps
        val gps = when {
            !Permissions.isLocationEnabled(this) -> GpsStatus.LOCATION_OFF
            monitored.isNotEmpty() && sinceLastFix > silenceLimit -> GpsStatus.NO_SIGNAL
            lastFixElapsedMs == 0L -> GpsStatus.STARTING
            current == GpsStatus.WEAK -> GpsStatus.WEAK
            else -> GpsStatus.OK
        }
        TrackingState.update { it.copy(gps = gps, batterySaverMayStopGps = Permissions.batterySaverMayStopGps(this)) }
        updateNotification()
    }

    // ---------------------------------------------------------------- ringing

    private fun startRinging(alarm: LocationAlarm) {
        snoozeJob?.cancel()
        snoozeJob = null
        releaseTimerWakeLock()
        snoozedAlarm = null
        ringingAlarm = alarm
        val s = settings
        ringer.start(s.alarmSoundUri, s.vibrate)
        val distance = TrackingState.snapshot.value.distancesM[alarm.id]
        Notifications.showRinging(this, alarm.id, alarm.name, distance?.let { DistanceFormat.format(it, s.imperialUnits) })
        TrackingState.update { it.copy(ringingAlarmId = alarm.id, snoozedAlarmId = null, snoozedUntil = null) }
        updateNotification()
    }

    private fun snooze() {
        val alarm = ringingAlarm ?: return
        ringer.stop()
        Notifications.cancelRinging(this)
        ringingAlarm = null
        snoozedAlarm = alarm
        val snoozeMs = settings.snoozeMinutes * 60_000L
        // Without a wake lock the CPU sleeps with the screen off and the snooze timer would run late.
        acquireTimerWakeLock(snoozeMs + 10_000)
        TrackingState.update {
            it.copy(ringingAlarmId = null, snoozedAlarmId = alarm.id, snoozedUntil = System.currentTimeMillis() + snoozeMs)
        }
        snoozeJob = lifecycleScope.launch {
            delay(snoozeMs)
            startRinging(alarm)
        }
        updateNotification()
    }

    private fun dismiss() {
        snoozeJob?.cancel()
        snoozeJob = null
        releaseTimerWakeLock()
        ringer.stop()
        Notifications.cancelRinging(this)
        ringingAlarm = null
        snoozedAlarm = null
        TrackingState.update { it.copy(ringingAlarmId = null, snoozedAlarmId = null, snoozedUntil = null) }
        updateNotification()
        stopIfIdle()
    }

    /** Rings the real alarm path (sound, vibration, full-screen UI) after 5 s, so it can be checked on the lock screen. */
    private fun scheduleTestAlarm() {
        testPending = true
        acquireTimerWakeLock(TEST_DELAY_MS + 5_000)
        lifecycleScope.launch {
            delay(TEST_DELAY_MS)
            testPending = false
            startRinging(
                LocationAlarm(id = TEST_ALARM_ID, name = "Test alarm", latitude = 0.0, longitude = 0.0, address = null, radiusMeters = 0.0),
            )
        }
    }

    private fun stopIfIdle() {
        if (monitored.isNotEmpty() || ringingAlarm != null || snoozedAlarm != null || testPending) return
        stopLocationUpdates()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireTimerWakeLock(timeoutMs: Long) {
        releaseTimerWakeLock()
        timerWakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ProximityAlarm:timer")
            .apply { acquire(timeoutMs) }
    }

    private fun releaseTimerWakeLock() {
        timerWakeLock?.let { if (it.isHeld) it.release() }
        timerWakeLock = null
    }

    // ---------------------------------------------------------------- notification text

    private fun notificationContent(): Pair<String, String> {
        val snap = TrackingState.snapshot.value
        val imperial = settings.imperialUnits
        val ringing = ringingAlarm
        val snoozed = snoozedAlarm
        val title = when {
            ringing != null -> "Alarm ringing: ${ringing.name}"
            snoozed != null -> "Snoozed: ${snoozed.name}"
            monitored.isEmpty() -> "Location alarm"
            monitored.size == 1 -> monitored[0].name
            else -> "${monitored.size} location alarms on"
        }
        val nearest = monitored
            .mapNotNull { alarm -> snap.distancesM[alarm.id]?.let { alarm to it } }
            .minByOrNull { (alarm, d) -> d - alarm.radiusMeters }
        val distanceLine = when {
            snoozed != null && snap.snoozedUntil != null ->
                "Rings again at ${DateFormat.getTimeFormat(this).format(Date(snap.snoozedUntil))}"
            nearest == null -> null
            nearest.second <= nearest.first.radiusMeters -> "Inside the alarm zone"
            else -> "${DistanceFormat.format(nearest.second - nearest.first.radiusMeters, imperial)} to the alarm zone"
        }
        val gpsLine = when (snap.gps) {
            GpsStatus.STARTING -> "Getting a GPS fix"
            GpsStatus.NO_SIGNAL -> "Searching for GPS signal"
            GpsStatus.LOCATION_OFF -> "Location is off. Turn it on for the alarm to work"
            GpsStatus.WEAK -> "Weak GPS signal"
            GpsStatus.OK -> null
        }
        val saverLine = if (snap.batterySaverMayStopGps) "Battery Saver may pause GPS" else null
        val text = listOfNotNull(distanceLine, gpsLine, saverLine).joinToString(". ").ifEmpty { "Watching your location" }
        return title to text
    }

    private fun updateNotification() {
        val (title, text) = notificationContent()
        val key = "$title|$text"
        if (key == lastNotificationKey) return
        lastNotificationKey = key
        Notifications.notify(this, Notifications.ID_TRACKING, Notifications.tracking(this, title, text))
    }

    companion object {
        private const val TAG = "LocationAlarmService"
        private const val WEAK_ACCURACY_M = 50f
        private const val TEST_DELAY_MS = 5_000L
        private const val GATE_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
        const val TEST_ALARM_ID = -1L

        const val ACTION_SYNC = "app.proximityalarm.action.SYNC"
        const val ACTION_DISMISS = "app.proximityalarm.action.DISMISS"
        const val ACTION_SNOOZE = "app.proximityalarm.action.SNOOZE"
        const val ACTION_STOP_ALL = "app.proximityalarm.action.STOP_ALL"
        const val ACTION_TEST_ALARM = "app.proximityalarm.action.TEST_ALARM"

        fun intent(context: Context, action: String): Intent =
            Intent(context, LocationAlarmService::class.java).setAction(action)

        /** Starts or nudges the service. Returns false if Android refused (background start without exemption). */
        fun send(context: Context, action: String): Boolean = try {
            ContextCompat.startForegroundService(context, intent(context, action))
            true
        } catch (e: Exception) {
            Log.w(TAG, "Could not start service for $action", e)
            false
        }

        fun sync(context: Context): Boolean = send(context, ACTION_SYNC)
    }
}
