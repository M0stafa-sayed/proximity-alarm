package app.proximityalarm

import android.app.Application
import android.content.Context
import app.proximityalarm.alarm.Notifications
import app.proximityalarm.data.AlarmController
import app.proximityalarm.data.AppDatabase
import app.proximityalarm.data.AppGate
import app.proximityalarm.data.SettingsStore
import org.osmdroid.config.Configuration
import java.io.File

class ProximityAlarmApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannels(this)
        configureMapTiles()
    }

    /** OpenStreetMap tiles: identify the app to the tile server and keep the cache private (no storage permission). */
    private fun configureMapTiles() {
        Configuration.getInstance().apply {
            userAgentValue = "ProximityAlarm/0.1 (https://github.com/M0stafa-sayed/proximity-alarm)"
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
            tileFileSystemCacheMaxBytes = 100L * 1024 * 1024
            tileFileSystemCacheTrimBytes = 80L * 1024 * 1024
        }
    }
}

/** Manual dependency container. The app is small enough that a DI framework would only add build time. */
class AppContainer(context: Context) {
    private val database = AppDatabase.create(context)
    val alarmDao = database.alarmDao()
    val settings = SettingsStore(context)
    val controller = AlarmController(context, alarmDao)
    val gate = AppGate(context, alarmDao)
}

val Context.container: AppContainer
    get() = (applicationContext as ProximityAlarmApp).container
