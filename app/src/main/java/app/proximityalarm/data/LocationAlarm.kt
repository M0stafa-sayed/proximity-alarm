package app.proximityalarm.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import app.proximityalarm.domain.AlarmStatus

@Entity(tableName = "alarms")
data class LocationAlarm(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val address: String?,
    val radiusMeters: Double,
    val status: AlarmStatus = AlarmStatus.INACTIVE,
    val createdAt: Long = System.currentTimeMillis(),
    val triggeredAt: Long? = null,
)
