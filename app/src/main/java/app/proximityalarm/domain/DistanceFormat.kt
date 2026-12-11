package app.proximityalarm.domain

import java.util.Locale
import kotlin.math.roundToInt

object DistanceFormat {
    private const val M_PER_FT = 0.3048
    private const val M_PER_MI = 1609.344

    const val MIN_RADIUS_M = 50.0
    const val MAX_RADIUS_M = 50_000.0
    val PRESETS_M = listOf(100.0, 250.0, 500.0, 1_000.0, 2_000.0, 5_000.0)

    fun format(meters: Double, imperial: Boolean): String = if (imperial) {
        val miles = meters / M_PER_MI
        when {
            miles < 0.1 -> "${(meters / M_PER_FT).roundToInt()} ft"
            miles < 10 -> String.format(Locale.US, "%.1f mi", miles)
            else -> String.format(Locale.US, "%.0f mi", miles)
        }
    } else {
        when {
            meters < 1_000 -> "${meters.roundToInt()} m"
            meters < 10_000 -> String.format(Locale.US, "%.1f km", meters / 1_000)
            else -> String.format(Locale.US, "%.0f km", meters / 1_000)
        }
    }

    /** Custom radius is typed in metres (metric) or feet (imperial). */
    fun inputToMeters(value: Double, imperial: Boolean): Double = if (imperial) value * M_PER_FT else value

    fun inputUnit(imperial: Boolean): String = if (imperial) "ft" else "m"
}
