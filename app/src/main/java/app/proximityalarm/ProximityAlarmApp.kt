package app.proximityalarm

import android.app.Application
import android.content.Context
import app.proximityalarm.alarm.Notifications
import app.proximityalarm.data.AlarmController
import app.proximityalarm.data.AppDatabase
import app.proximityalarm.data.SettingsStore

class ProximityAlarmApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannels(this)
    }
}

/** Manual dependency container. The app is small enough that a DI framework would only add build time. */
class AppContainer(context: Context) {
    private val database = AppDatabase.create(context)
    val alarmDao = database.alarmDao()
    val settings = SettingsStore(context)
    val controller = AlarmController(context, alarmDao)
}

val Context.container: AppContainer
    get() = (applicationContext as ProximityAlarmApp).container
