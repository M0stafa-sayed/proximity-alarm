package app.proximityalarm.ui.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.proximityalarm.domain.GeoMath
import app.proximityalarm.domain.LatLng
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import kotlin.math.cos

/** Where the map should move. With a radius, the whole alarm zone is framed. */
data class CameraTarget(val position: LatLng, val radiusM: Double?, val animate: Boolean = true)

/**
 * OpenStreetMap through osmdroid: free, no API key, no billing account. The map view is created once per screen
 * and follows the screen's lifecycle so tile loading and the location dot pause when the app is in the background.
 */
@Composable
fun rememberMapView(): MapView {
    val context = LocalContext.current
    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            minZoomLevel = 3.0
            maxZoomLevel = 19.0
            controller.setZoom(3.0)
            controller.setCenter(GeoPoint(20.0, 0.0))
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onDetach()
        }
    }
    return mapView
}

/** The map with an optional destination pin, its alarm zone, the user's own position, and tap-to-place. */
@Composable
fun AlarmMap(
    mapView: MapView,
    pin: LatLng?,
    radiusM: Double,
    pinTitle: String,
    showMyLocation: Boolean,
    modifier: Modifier = Modifier,
    onTap: ((LatLng) -> Unit)? = null,
) {
    val context = LocalContext.current
    val zoneColor = MaterialTheme.colorScheme.primary.toArgb()
    val currentOnTap by rememberUpdatedState(onTap)

    val tapOverlay = remember(mapView) {
        MapEventsOverlay(
            object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                    val handler = currentOnTap ?: return false
                    handler(LatLng(p.latitude, p.longitude))
                    return true
                }

                override fun longPressHelper(p: GeoPoint): Boolean = false
            },
        )
    }
    val locationOverlay = remember(mapView) { MyLocationNewOverlay(GpsMyLocationProvider(context), mapView) }

    // Tiles are drawn in whole blocks that can spill past the view; without clipping they would paint over
    // neighbouring Compose content such as the search box.
    Box(modifier.clipToBounds()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
            update = { map ->
                if (showMyLocation && !locationOverlay.isMyLocationEnabled) locationOverlay.enableMyLocation()
                if (!showMyLocation && locationOverlay.isMyLocationEnabled) locationOverlay.disableMyLocation()

                map.overlays.clear()
                map.overlays.add(tapOverlay)
                map.overlays.add(CopyrightOverlay(context)) // "© OpenStreetMap contributors" is required by the tile licence
                if (pin != null) {
                    val center = GeoPoint(pin.latitude, pin.longitude)
                    map.overlays.add(
                        Polygon(map).apply {
                            points = Polygon.pointsAsCircle(center, radiusM)
                            fillPaint.color = (zoneColor and 0x00FFFFFF) or (0x24 shl 24)
                            outlinePaint.color = zoneColor
                            outlinePaint.strokeWidth = 5f
                            infoWindow = null
                        },
                    )
                    map.overlays.add(
                        Marker(map).apply {
                            position = center
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                            title = pinTitle
                            infoWindow = null
                            setOnMarkerClickListener { _, _ -> true }
                        },
                    )
                }
                if (showMyLocation) map.overlays.add(locationOverlay)
                map.invalidate()
            },
        )
    }
}

/** Moves the camera. Before the first layout, osmdroid waits and applies the move once the map has a size. */
fun MapView.moveTo(target: CameraTarget, paddingPx: Int) {
    val center = GeoPoint(target.position.latitude, target.position.longitude)
    val radius = target.radiusM
    if (radius != null) {
        zoomToBoundingBox(circleBox(center, radius), target.animate, paddingPx)
    } else {
        controller.setZoom(15.0)
        if (target.animate) controller.animateTo(center) else controller.setCenter(center)
    }
}

private fun circleBox(center: GeoPoint, radiusM: Double): BoundingBox {
    val dLat = Math.toDegrees(radiusM / GeoMath.EARTH_RADIUS_M)
    val dLon = Math.toDegrees(radiusM / (GeoMath.EARTH_RADIUS_M * cos(Math.toRadians(center.latitude))))
    return BoundingBox(center.latitude + dLat, center.longitude + dLon, center.latitude - dLat, center.longitude - dLon)
}
