package app.proximityalarm.domain

/** Lifecycle of one saved alarm. Persisted, so it survives app restarts and reboots. */
enum class AlarmStatus {
    /** Saved but not monitored. */
    INACTIVE,

    /** Just switched on; waiting for the first reliable fix to decide between ARMED and WAITING_TO_EXIT. */
    ARMING,

    /** Was switched on while already inside the radius. Arms once the user is clearly outside it. */
    WAITING_TO_EXIT,

    /** Monitoring: rings on entering the radius. */
    ARMED,

    /** Has rung. Never rings again until the user resets it, which prevents duplicate alarms. */
    TRIGGERED;

    val isMonitored: Boolean
        get() = this == ARMING || this == WAITING_TO_EXIT || this == ARMED
}
