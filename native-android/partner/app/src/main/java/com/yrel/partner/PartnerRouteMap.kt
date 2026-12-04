package com.yrel.partner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

@Composable
fun PartnerRouteMap(
    fromLat: Double,
    fromLng: Double,
    toLat: Double,
    toLng: Double,
    route: PartnerNavRoute?,
    modifier: Modifier = Modifier
) {
    var mapView by remember { mutableStateOf<MapView?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            Configuration.getInstance().userAgentValue = context.packageName
            MapView(context).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                isTilesScaledToDpi = true
                controller.setZoom(12.0)
                controller.setCenter(GeoPoint(fromLat, fromLng))
                mapView = this
            }
        },
        update = { map ->
            map.overlays.clear()
            val start = GeoPoint(fromLat, fromLng)
            val end = GeoPoint(toLat, toLng)
            map.overlays.add(Marker(map).apply {
                position = start
                title = "Your location"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            })
            map.overlays.add(Marker(map).apply {
                position = end
                title = "Destination"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            })
            val points = route?.coordinates?.map { GeoPoint(it.first, it.second) }.orEmpty()
            if (points.size > 1) {
                map.overlays.add(Polyline(map).apply {
                    setPoints(points)
                    outlinePaint.color = android.graphics.Color.rgb(255, 107, 0)
                    outlinePaint.strokeWidth = 9f
                })
                val north = maxOf(fromLat, toLat, points.maxOf { it.latitude })
                val south = minOf(fromLat, toLat, points.minOf { it.latitude })
                val east = maxOf(fromLng, toLng, points.maxOf { it.longitude })
                val west = minOf(fromLng, toLng, points.minOf { it.longitude })
                map.zoomToBoundingBox(BoundingBox(north, east, south, west), true)
            } else {
                map.controller.setZoom(12.0)
                map.controller.setCenter(start)
            }
            map.invalidate()
        }
    )
    DisposableEffect(mapView) {
        mapView?.onResume()
        onDispose {
            mapView?.onPause()
            mapView?.onDetach()
            mapView = null
        }
    }
}
