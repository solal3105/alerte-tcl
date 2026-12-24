package com.alertetcl.android.ui.live

import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.geo.GeoRegion
import com.alertetcl.shared.geo.LatLng
import org.maplibre.android.maps.MapLibreMap
import kotlin.math.cos

/** Échelle de la carte et partie à couvrir de repères et de véhicules, relues à chaque arrêt de la caméra. */
internal data class MapCamera(val zoom: Double, val metersPerPoint: Double, val visible: GeoRegion) {
    /** La carte montre les rues : ses véhicules y sont des miniatures. */
    val showsStreets: Boolean get() = zoom >= MapStyle.ZOOM_MINIATURES
}

/**
 * La caméra telle que les repères la voient. La région couvre deux fois l'écran dans chaque sens : un
 * petit déplacement ne montre pas de bord vide. [density] : pixels par dp.
 */
internal fun readMapCamera(map: MapLibreMap, density: Float): MapCamera? {
    val projection = map.projection
    val bounds = projection.visibleRegion.latLngBounds
    val widthDp = (projection.toScreenLocation(bounds.northEast).x - projection.toScreenLocation(bounds.northWest).x) / density
    if (widthDp <= 0f) return null
    val center = bounds.center
    val metersPerPoint = bounds.longitudeSpan * 111_320.0 * cos(Math.toRadians(center.latitude)) / widthDp
    val visible = GeoRegion(LatLng(center.latitude, center.longitude), bounds.latitudeSpan, bounds.longitudeSpan)
    return MapCamera(map.cameraPosition.zoom, metersPerPoint, visible)
}
