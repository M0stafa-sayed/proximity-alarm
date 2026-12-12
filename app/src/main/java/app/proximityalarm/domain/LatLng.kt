package app.proximityalarm.domain

/** A point on the map. A tiny own type, so screens and view models do not depend on any map library. */
data class LatLng(val latitude: Double, val longitude: Double)
