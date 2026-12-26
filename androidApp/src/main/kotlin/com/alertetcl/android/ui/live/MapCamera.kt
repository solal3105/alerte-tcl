package com.alertetcl.android.ui.live

import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.geo.GeoRegion
import com.alertetcl.shared.geo.LatLng
import org.maplibre.android.maps.MapLibreMap

/** D'où l'on regarde la carte, relu à chaque arrêt de la caméra : son niveau de zoom et la partie à couvrir de véhicules. */
internal data class MapCamera(val zoom: Double, val visible: GeoRegion) {
    /** La carte montre les rues : ses véhicules y sont des miniatures. */
    val showsStreets: Boolean get() = zoom >= MapStyle.ZOOM_MINIATURES
}

/** La partie à couvrir fait deux fois l'écran dans chaque sens : un petit déplacement ne montre pas de bord vide. */
internal fun readMapCamera(map: MapLibreMap): MapCamera {
    val bounds = map.projection.visibleRegion.latLngBounds
    val center = bounds.center
    return MapCamera(map.cameraPosition.zoom, GeoRegion(LatLng(center.latitude, center.longitude), bounds.latitudeSpan, bounds.longitudeSpan))
}
