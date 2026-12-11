package app.proximityalarm.domain

/**
 * Chooses how often to ask for GPS fixes. This is the main battery lever.
 *
 * Far from every boundary we sample slowly; close to one we sample every 2 s so a fast bus or train is
 * caught in time. Rule: take at least [SAMPLES_BEFORE_BOUNDARY] fixes in the time it would take to reach the
 * nearest boundary, assuming at least bus speed (15 m/s = 54 km/h) even if the phone reports less, because
 * a vehicle can pull away and we only learn its new speed on the next fix.
 */
object UpdatePolicy {
    data class Plan(val intervalMs: Long, val highAccuracy: Boolean)

    val STEPS_MS = longArrayOf(2_000, 5_000, 10_000, 20_000, 30_000, 60_000)
    private const val MIN_ASSUMED_SPEED_MPS = 15.0
    private const val SAMPLES_BEFORE_BOUNDARY = 4.0

    fun plan(distanceToBoundaryM: Double?, speedMps: Float?, preferHighAccuracy: Boolean): Plan {
        if (distanceToBoundaryM == null) return Plan(STEPS_MS[0], highAccuracy = true)
        val speed = maxOf(speedMps?.toDouble() ?: 0.0, MIN_ASSUMED_SPEED_MPS)
        val targetMs = distanceToBoundaryM / speed / SAMPLES_BEFORE_BOUNDARY * 1000.0
        val interval = STEPS_MS.lastOrNull { it <= targetMs } ?: STEPS_MS[0]
        // Near a boundary GPS is always used; far away the user may trade accuracy for battery.
        return Plan(interval, highAccuracy = preferHighAccuracy || interval <= 10_000)
    }
}
