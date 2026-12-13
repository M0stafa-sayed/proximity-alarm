package app.proximityalarm.data

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Why the app is switched off; shown on the blocked screen. */
data class BlockInfo(val message: String)

/**
 * The developer's remote off switch.
 *
 * The app reads a tiny public file (app-status.json in the project's GitHub repository) when it opens, when the
 * tracking service starts, and every 6 hours while tracking. If the file says `"enabled": false`, or this build's
 * version code is below `minVersionCode`, every alarm is switched off and the app shows a notice instead of its
 * screens. Only someone with write access to the repository can change the file.
 *
 * Deliberately fails open: with no internet, or an unreadable file, the app keeps its last known state. An alarm
 * that has to work in a tunnel or in airplane mode must not depend on a web server being reachable. The file holds
 * no user data and the request carries none.
 */
class AppGate(private val context: Context, private val alarmDao: AlarmDao) {
    private val prefs = context.getSharedPreferences("app_gate", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        if (prefs.getBoolean(KEY_BLOCKED, false)) BlockInfo(prefs.getString(KEY_MESSAGE, null) ?: DEFAULT_MESSAGE) else null,
    )
    val state: StateFlow<BlockInfo?> = _state.asStateFlow()
    val isBlocked: Boolean get() = _state.value != null

    /** Checks the status file and applies it. Does nothing if the file cannot be read. */
    suspend fun refresh() {
        val remote = fetch() ?: return
        val installed = PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))
        val blocked = !remote.enabled || installed < remote.minVersionCode
        prefs.edit().putBoolean(KEY_BLOCKED, blocked).putString(KEY_MESSAGE, remote.message).apply()
        if (blocked) {
            alarmDao.deactivateAll() // the tracking service watches the database and stops itself
            _state.value = BlockInfo(remote.message)
        } else {
            _state.value = null
        }
    }

    private data class Remote(val enabled: Boolean, val minVersionCode: Int, val message: String)

    private suspend fun fetch(): Remote? = withContext(Dispatchers.IO) {
        try {
            val connection = (URL(STATUS_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 8_000
                useCaches = false
            }
            try {
                if (connection.responseCode != 200) return@withContext null
                val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                Remote(
                    enabled = json.optBoolean("enabled", true),
                    minVersionCode = json.optInt("minVersionCode", 0),
                    message = json.optString("message", DEFAULT_MESSAGE).ifBlank { DEFAULT_MESSAGE }.take(300),
                )
            } finally {
                connection.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) { // offline, DNS failure, malformed JSON: keep the last known state
            null
        }
    }

    private companion object {
        const val STATUS_URL = "https://raw.githubusercontent.com/M0stafa-sayed/proximity-alarm/main/app-status.json"
        const val DEFAULT_MESSAGE = "This version of Proximity Alarm is no longer available. Please contact the developer."
        const val KEY_BLOCKED = "blocked"
        const val KEY_MESSAGE = "message"
    }
}
