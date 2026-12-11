package app.proximityalarm.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import app.proximityalarm.domain.AlarmStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<LocationAlarm>>

    @Query("SELECT * FROM alarms WHERE id = :id")
    fun observe(id: Long): Flow<LocationAlarm?>

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun get(id: Long): LocationAlarm?

    @Query("SELECT COUNT(*) FROM alarms WHERE status IN ('ARMING', 'WAITING_TO_EXIT', 'ARMED')")
    suspend fun countMonitored(): Int

    @Insert
    suspend fun insert(alarm: LocationAlarm): Long

    @Update
    suspend fun update(alarm: LocationAlarm)

    @Delete
    suspend fun delete(alarm: LocationAlarm)

    @Query("UPDATE alarms SET status = :status, triggeredAt = :triggeredAt WHERE id = :id")
    suspend fun setStatus(id: Long, status: AlarmStatus, triggeredAt: Long?)

    @Query("UPDATE alarms SET status = 'INACTIVE' WHERE status IN ('ARMING', 'WAITING_TO_EXIT', 'ARMED')")
    suspend fun deactivateAll()
}
