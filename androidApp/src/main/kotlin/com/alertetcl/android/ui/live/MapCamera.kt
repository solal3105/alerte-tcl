package com.alertetcl.android.ui.live

import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.design.MiniatureCamera
import com.alertetcl.shared.design.MiniatureView
import com.alertetcl.shared.geo.GeoRegion
import com.alertetcl.shared.geo.LatLng
import org.maplibre.android.maps.MapLibreMap
import kotlin.math.PI
import kotlin.math.tan
import org.maplibre.android.geometry.LatLng as MapLatLng

/** D'où l'on regarde la carte : son niveau de zoom et la partie à couvrir de véhicules. */
internal data class MapCamera(val zoom: Double, val visible: GeoRegion) {
    /** La carte montre les rues : ses véhicules y sont des miniatures. */
    val showsStreets: Boolean get() = zoom >= MapStyle.ZOOM_MINIATURES
}

/**
 * D'où la carte montre ses miniatures en ce moment ([MiniatureCamera]) : elle s'incline et tourne sous elles. MapLibre la regarde
 * d'une fois et demie sa hauteur.
 */
internal class StreetCamera(private val map: MapLibreMap) {
    private val position = map.cameraPosition
    private val camera = MiniatureCamera(position.bearing, position.tilt, shrink = tan(position.tilt * PI / 180) / (1.5 * map.height))

    /** Le côté de leurs images au milieu de l'écran, en dp. */
    val side = MapMiniature.side(position.zoom)

    fun view(place: LatLng, bearing: Double): MiniatureView {
        // À plat, on les voit toutes pareil où qu'elles soient
        if (position.tilt == 0.0) return camera.view(bearing, right = 0.0, up = 0.0)
        val at = map.projection.toScreenLocation(MapLatLng(place.latitude, place.longitude))
        return camera.view(bearing, right = at.x - map.width / 2.0, up = map.height / 2.0 - at.y)
    }
}

/** La partie à couvrir fait deux fois l'écran dans chaque sens : un petit déplacement ne montre pas de bord vide. */
internal fun readMapCamera(map: MapLibreMap): MapCamera {
    val bounds = map.projection.visibleRegion.latLngBounds
    val center = bounds.center
    return MapCamera(map.cameraPosition.zoom, GeoRegion(LatLng(center.latitude, center.longitude), bounds.latitudeSpan, bounds.longitudeSpan))
}
