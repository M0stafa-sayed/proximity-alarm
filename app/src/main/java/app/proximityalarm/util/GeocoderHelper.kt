package app.proximityalarm.util

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

data class Place(val label: String, val latitude: Double, val longitude: Double)

/**
 * Address search and reverse lookup with Android's built-in Geocoder: free, no API key, no quota to manage.
 * It needs internet; offline it simply returns nothing and the user can still drop a pin on the map.
 */
class GeocoderHelper(context: Context) {
    private val geocoder = Geocoder(context, Locale.getDefault())

    suspend fun search(query: String, maxResults: Int = 5): List<Place> = safely {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            awaitGeocode { geocoder.getFromLocationName(query, maxResults, it) }
        } else {
            withContext(Dispatchers.IO) { geocoder.getFromLocationName(query, maxResults).orEmpty() }
        }
    }.mapNotNull { it.toPlace() }

    suspend fun reverse(latitude: Double, longitude: Double): String? = safely {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            awaitGeocode { geocoder.getFromLocation(latitude, longitude, 1, it) }
        } else {
            withContext(Dispatchers.IO) { geocoder.getFromLocation(latitude, longitude, 1).orEmpty() }
        }
    }.firstOrNull()?.getAddressLine(0)

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun awaitGeocode(call: (Geocoder.GeocodeListener) -> Unit): List<Address> =
        withTimeoutOrNull(10_000) {
            suspendCancellableCoroutine { cont ->
                call(object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (cont.isActive) cont.resume(addresses)
                    }

                    override fun onError(errorMessage: String?) {
                        if (cont.isActive) cont.resume(emptyList())
                    }
                })
            }
        } ?: emptyList()

    private suspend fun safely(block: suspend () -> List<Address>): List<Address> {
        if (!Geocoder.isPresent()) return emptyList()
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) { // IOException when offline, IllegalArgumentException on bad input
            emptyList()
        }
    }

    private fun Address.toPlace(): Place? {
        if (!hasLatitude() || !hasLongitude()) return null
        val label = getAddressLine(0) ?: featureName ?: String.format(Locale.US, "%.5f, %.5f", latitude, longitude)
        return Place(label, latitude, longitude)
    }
}
