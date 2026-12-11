package app.proximityalarm.data

import android.content.Context
import app.proximityalarm.domain.AlarmStatus
import app.proximityalarm.tracking.LocationAlarmService

/** The single entry point the UI uses to change alarms. Keeps the service in step with the database. */
class AlarmController(private val context: Context, private val dao: AlarmDao) {
    fun observeAll() = dao.observeAll()
    fun observe(id: Long) = dao.observe(id)
    suspend fun get(id: Long) = dao.get(id)

    /**
     * Saves an alarm and returns its id. With [activate] it (re)starts monitoring from a clean state:
     * a moved pin or changed radius is re-evaluated from the first new fix.
     */
    suspend fun save(alarm: LocationAlarm, activate: Boolean): Long {
        val toSave = if (activate) alarm.copy(status = AlarmStatus.ARMING, triggeredAt = null) else alarm
        val id = if (toSave.id == 0L) dao.insert(toSave) else toSave.id.also { dao.update(toSave) }
        if (activate) LocationAlarmService.sync(context)
        return id
    }

    /** Switch on, or reuse an alarm that already rang. */
    suspend fun activate(id: Long) {
        dao.setStatus(id, AlarmStatus.ARMING, null)
        LocationAlarmService.sync(context)
    }

    /** The service watches the database and stops itself when nothing is left to monitor. */
    suspend fun deactivate(id: Long) = dao.setStatus(id, AlarmStatus.INACTIVE, null)

    suspend fun delete(alarm: LocationAlarm) = dao.delete(alarm)
}
