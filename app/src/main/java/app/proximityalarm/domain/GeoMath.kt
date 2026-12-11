package app.proximityalarm.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object GeoMath {
    const val EARTH_RADIUS_M = 6_371_008.8

    /**
     * Great-circle (Haversine) distance. Compared with the WGS-84 ellipsoid the error is under 0.5 %
     * (under 2.5 m at 500 m), far below GPS noise, so a heavier geodesic library is not needed.
     */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dLat = p2 - p1
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(p1) * cos(p2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(min(1.0, a)))
    }

    /**
     * Shortest distance from point P to the straight segment A→B. Uses a local flat projection centred on P,
     * which is accurate to well under 1 % for segments of a few kilometres.
     */
    fun distanceToSegmentMeters(
        pLat: Double, pLon: Double,
        aLat: Double, aLon: Double,
        bLat: Double, bLon: Double,
    ): Double {
        val cosLat = cos(Math.toRadians(pLat))
        fun x(lon: Double) = Math.toRadians(lon - pLon) * cosLat * EARTH_RADIUS_M
        fun y(lat: Double) = Math.toRadians(lat - pLat) * EARTH_RADIUS_M
        val ax = x(aLon); val ay = y(aLat)
        val dx = x(bLon) - ax; val dy = y(bLat) - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
        val cx = ax + t * dx
        val cy = ay + t * dy
        return sqrt(cx * cx + cy * cy)
    }
}
