package app.proximityalarm.domain

/** One location fix, stripped of Android types so the logic can be unit-tested on a plain JVM. */
data class Fix(
    val latitude: Double,
    val longitude: Double,
    /** Horizontal accuracy (68 % radius) in metres. */
    val accuracyM: Float,
    val speedMps: Float?,
    /** How old the fix already is when we receive it. */
    val ageMs: Long,
    /** Monotonic timestamp of the fix (elapsed-realtime clock), used to measure gaps between fixes. */
    val timeMs: Long,
)

enum class Decision { IGNORE_FIX, NO_CHANGE, WAIT_FOR_EXIT, ARM, TRIGGER }

data class Evaluation(val distanceM: Double, val decision: Decision)

/**
 * Decides what a new fix means for one alarm.
 *
 * Rules against false alarms (GPS drift):
 *  - Fixes older than [maxFixAgeMs] or less accurate than [maxAccuracyFor] are ignored.
 *  - "Clearly inside" (distance + accuracy <= radius) rings immediately.
 *  - "Probably inside" (distance <= radius but the error circle crosses the edge) must be seen on
 *    [slowConfirmations] consecutive fixes while moving slowly, because drift while standing still is the
 *    main source of false alarms. At vehicle speed (>= [fastSpeedMps]) one fix is enough: then the risk is
 *    ringing too late, not too early.
 *
 * Rules against missed alarms (fast vehicles, GPS gaps in tunnels or under bridges):
 *  - If the straight path between the previous good fix and this one passed through the radius, ring
 *    even though both fixes are outside it ("passed through").
 *
 * Hysteresis:
 *  - An alarm switched on while already inside its radius does not ring at once; it waits until the user is
 *    clearly beyond radius + [exitMarginFor] and then arms. This also stops repeated triggering at the edge.
 */
class ProximityEvaluator(
    private val slowConfirmations: Int = 2,
    private val fastSpeedMps: Float = 8f, // about 29 km/h
    private val maxFixAgeMs: Long = 30_000,
    private val maxGapMs: Long = 15 * 60_000,
) {
    private val insideStreak = HashMap<Long, Int>()
    private val lastGoodFix = HashMap<Long, Fix>()

    fun evaluate(
        alarmId: Long,
        status: AlarmStatus,
        destLat: Double,
        destLon: Double,
        radiusM: Double,
        fix: Fix,
    ): Evaluation {
        val distance = GeoMath.distanceMeters(fix.latitude, fix.longitude, destLat, destLon)
        if (fix.ageMs > maxFixAgeMs || fix.accuracyM > maxAccuracyFor(radiusM)) {
            return Evaluation(distance, Decision.IGNORE_FIX)
        }
        val previous = lastGoodFix.put(alarmId, fix)
        val accuracy = fix.accuracyM.toDouble()
        val inside = distance <= radiusM
        val clearlyInside = distance + accuracy <= radiusM

        val decision = when (status) {
            AlarmStatus.ARMING ->
                if (clearlyInside) Decision.WAIT_FOR_EXIT else Decision.ARM

            AlarmStatus.WAITING_TO_EXIT ->
                if (distance - accuracy > radiusM + exitMarginFor(radiusM)) Decision.ARM else Decision.NO_CHANGE

            AlarmStatus.ARMED -> when {
                clearlyInside -> Decision.TRIGGER
                inside -> {
                    val streak = (insideStreak[alarmId] ?: 0) + 1
                    insideStreak[alarmId] = streak
                    val needed = if ((fix.speedMps ?: 0f) >= fastSpeedMps) 1 else slowConfirmations
                    if (streak >= needed) Decision.TRIGGER else Decision.NO_CHANGE
                }
                previous != null && passedThrough(previous, fix, destLat, destLon, radiusM) -> Decision.TRIGGER
                else -> {
                    insideStreak.remove(alarmId)
                    Decision.NO_CHANGE
                }
            }

            AlarmStatus.INACTIVE, AlarmStatus.TRIGGERED -> Decision.NO_CHANGE
        }
        if (decision != Decision.NO_CHANGE) insideStreak.remove(alarmId)
        return Evaluation(distance, decision)
    }

    /** Drop per-alarm memory (call when an alarm is deleted or switched off). */
    fun forget(alarmId: Long) {
        insideStreak.remove(alarmId)
        lastGoodFix.remove(alarmId)
    }

    private fun passedThrough(a: Fix, b: Fix, destLat: Double, destLon: Double, radiusM: Double): Boolean {
        if (b.timeMs - a.timeMs > maxGapMs) return false
        val closest = GeoMath.distanceToSegmentMeters(destLat, destLon, a.latitude, a.longitude, b.latitude, b.longitude)
        return closest + minOf(a.accuracyM, b.accuracyM) <= radiusM
    }

    companion object {
        /** Accept worse accuracy for big radii, demand better for small ones. */
        fun maxAccuracyFor(radiusM: Double): Double = (radiusM * 0.75).coerceIn(30.0, 150.0)

        fun exitMarginFor(radiusM: Double): Double = maxOf(50.0, radiusM * 0.1)

        /**
         * Distance to the boundary that matters for this status, used to decide how often to sample GPS.
         * null means "no reliable fix yet, sample fast".
         */
        fun distanceToBoundary(status: AlarmStatus, distanceM: Double, radiusM: Double): Double? = when (status) {
            AlarmStatus.ARMED -> (distanceM - radiusM).coerceAtLeast(0.0)
            AlarmStatus.WAITING_TO_EXIT -> (radiusM + exitMarginFor(radiusM) - distanceM).coerceAtLeast(0.0)
            else -> null
        }
    }
}
