package com.yrel.app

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
fun YrelRouteMap(
    pickup: YrelPlace,
    drop: YrelPlace,
    route: YrelRoute?,
    driver: Pair<Double, Double>? = null,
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
                controller.setCenter(GeoPoint(pickup.lat, pickup.lon))
                mapView = this
            }
        },
        update = { map ->
            map.overlays.clear()
            val start = GeoPoint(pickup.lat, pickup.lon)
            val end = GeoPoint(drop.lat, drop.lon)
            val startMarker = Marker(map).apply {
                position = start
                title = "Pickup"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            }
            val endMarker = Marker(map).apply {
                position = end
                title = "Drop"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            }
            map.overlays.add(startMarker)
            map.overlays.add(endMarker)
            driver?.let { point ->
                map.overlays.add(Marker(map).apply {
                    position = GeoPoint(point.first, point.second)
                    title = "YREL Partner"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                })
            }
            val points = route?.coordinates?.map { GeoPoint(it.first, it.second) }.orEmpty()
            if (points.size > 1) {
                val line = Polyline(map).apply {
                    setPoints(points)
                    outlinePaint.color = android.graphics.Color.rgb(255, 107, 0)
                    outlinePaint.strokeWidth = 9f
                    title = "YREL driving route"
                }
                map.overlays.add(line)
                val north = maxOf(pickup.lat, drop.lat, points.maxOf { it.latitude }, driver?.first ?: pickup.lat)
                val south = minOf(pickup.lat, drop.lat, points.minOf { it.latitude }, driver?.first ?: pickup.lat)
                val east = maxOf(pickup.lon, drop.lon, points.maxOf { it.longitude }, driver?.second ?: pickup.lon)
                val west = minOf(pickup.lon, drop.lon, points.minOf { it.longitude }, driver?.second ?: pickup.lon)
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
