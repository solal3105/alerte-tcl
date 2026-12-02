package com.alertetcl.android.ui.velov

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.alertetcl.shared.design.AppColors
import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.models.AvailabilityColor
import com.alertetcl.shared.models.VelovFilter
import com.alertetcl.shared.models.VelovPlace
import com.alertetcl.shared.models.VelovPlaceKind
import com.alertetcl.shared.models.VelovStation
import com.alertetcl.shared.models.VelovTrip
import com.alertetcl.shared.models.VelovTripOption
import com.alertetcl.shared.models.VelovTripTexts
import com.alertetcl.shared.models.VelovTripZone
import com.alertetcl.shared.viewmodels.ParkingViewModel
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import com.alertetcl.shared.geo.LatLng as GeoLatLng

// La carte de l'onglet Vélo'v (parité iOS `VelovMapView`) : les stations, un point à la couleur de
// disponibilité de loin et le carré avec le nombre compté dès le zoom des arrêts ; puis, quand un trajet
// est montré, la marche en pointillés jusqu'à la station de départ et depuis celle d'arrivée, un trait
// droit entre les deux (aucun itinéraire cyclable n'est calculé), toutes les stations de la zone montrée
// (départ ou arrivée) avec leur état à l'heure où l'on y sera, et l'arrivée en épingle. Les dessins des
// marqueurs sont ceux de la carte et des fiches.

internal const val VELOV_DOT_LAYER = "velov-dot-layer"
internal const val VELOV_LAYER = "velov-layer"
/** Les stations de la zone montrée par le trajet, à toucher pour les choisir ; la propriété `zone` dit laquelle. */
internal const val TRIP_OPTIONS_LAYER = "velov-trip-options"
private const val VELOV_SRC = "velov-src"
private const val TRIP_LINES_SRC = "velov-trip-lines"
private const val TRIP_FROM_SRC = "velov-trip-from-src"
private const val TRIP_OPTIONS_SRC = "velov-trip-options-src"
private const val TRIP_PINS_SRC = "velov-trip-pins-src"
private const val TRIP_WALK_LAYER = "velov-trip-walk"
private const val TRIP_RIDE_LAYER = "velov-trip-ride"
private const val TRIP_FROM_LAYER = "velov-trip-from"
private const val TRIP_PINS_LAYER = "velov-trip-pins"
private const val DESTINATION_ICON = "velov_trip_destination"

/** Ce qu'une station Vélo'v montre sur la carte : son compte ou sa fourchette, et sa couleur, relevés ou prévus. */
private class VelovPin(val station: VelovStation, val label: String, val availability: AvailabilityColor)

/** Un marqueur Vélo'v, le nom de son image dans le style et sa couleur. */
private data class VelovPinImage(val pin: VelovPin, val key: String, val hex: String)

/**
 * Tient les stations de la carte à jour jusqu'à ce que le style change (la coroutine est alors annulée).
 * À « Maintenant », l'état réel de chaque station ; quand la barre d'heure a bougé, la fourchette prévue,
 * dans le même dessin, et seulement pour les stations qui ont une prévision. Seules les données de la
 * source changent d'une échéance à l'autre : les couches restent en place, la carte suit la barre. Les
 * flux sont lus ici plutôt que par l'écran, qui ne se recompose pas à chaque cran ; images et entités se
 * préparent hors du fil principal, une liste plus récente remplace celle en préparation. [visible] dit si
 * les couches, quand elles sont créées, se montrent (un trajet montré les cache).
 */
internal suspend fun drawVelovStations(style: Style, vm: ParkingViewModel, filters: Flow<VelovFilter>, isDark: Boolean, visible: () -> Boolean) {
    // Les images posées dans ce style. Celles du filtre courant restent : les mêmes libellés reviennent
    // sans cesse quand la barre glisse, et il n'y en a qu'une par libellé et couleur.
    val images = mutableSetOf<String>()
    combine(vm.velovStations, vm.velovForecastMarkers, filters) { stations, markers, filter ->
        val pins = markers?.map { VelovPin(it.station, it.label, it.availability) }
            ?: stations.map { VelovPin(it, it.shownCount(filter).toString(), it.availabilityFor(filter)) }
        pins to filter
    }.collectLatest { (pins, filter) ->
        val prefix = "velov_${filter.name}_"
        val entries = pins.map { pin ->
            val hex = AppColors.parkingAvailability(pin.availability).hex(isDark)
            VelovPinImage(pin, "$prefix${pin.label}_${hex.removePrefix("#")}", hex)
        }
        val missing = entries.filter { it.key !in images }.distinctBy { it.key }
        val (bitmaps, features) = withContext(Dispatchers.Default) {
            missing.associate { it.key to velovMarkerBitmap(it.pin.label, it.hex, filter) } to
                FeatureCollection.fromFeatures(entries.map { (pin, key, hex) ->
                    Feature.fromGeometry(Point.fromLngLat(pin.station.lng, pin.station.lat), JsonObject().apply {
                        addProperty("id", pin.station.id)
                        addProperty("icon", key)
                        addProperty("color", hex)
                    })
                })
        }
        // Le style a pu être remplacé (thème) pendant la préparation.
        if (!style.isFullyLoaded) return@collectLatest
        bitmaps.forEach { (key, bitmap) -> style.addImage(key, bitmap) }
        images += bitmaps.keys
        val source = style.getSourceAs<GeoJsonSource>(VELOV_SRC)
        if (source != null) {
            source.setGeoJson(features)
        } else {
            addVelovLayers(style, features)
            showVelovStationLayers(style, visible())
        }
        // Les images d'un autre filtre ne servent plus, une fois la source passée au filtre courant.
        images.filterNot { it.startsWith(prefix) }.forEach { style.removeImage(it) }
        images.retainAll { it.startsWith(prefix) }
    }
}

/**
 * Ajoute la source des stations et ses deux couches : le point à la couleur de disponibilité, à tous les
 * zooms, et par-dessus, dès le zoom des arrêts, le carré qui le recouvre. Le point reste dessous pour
 * qu'une station se voie même quand son carré manque (image encore en préparation, ou rendu des symboles
 * en défaut). Les couches du trajet, si elles sont déjà là, restent au-dessus.
 */
private fun addVelovLayers(style: Style, features: FeatureCollection) {
    style.addSource(GeoJsonSource(VELOV_SRC, features))
    addUnderTrip(style, CircleLayer(VELOV_DOT_LAYER, VELOV_SRC).withProperties(
        PropertyFactory.circleColor(Expression.get("color")),
        PropertyFactory.circleRadius(6f),
        PropertyFactory.circleStrokeColor(AndroidColor.WHITE),
        PropertyFactory.circleStrokeWidth(1.5f)
    ))
    val squares = SymbolLayer(VELOV_LAYER, VELOV_SRC).withProperties(
        PropertyFactory.iconImage(Expression.get("icon")),
        PropertyFactory.iconAllowOverlap(true),
        PropertyFactory.iconIgnorePlacement(true),
        PropertyFactory.iconSize(1f)
    )
    squares.setMinZoom(MapStyle.ZOOM_STOPS.toFloat())
    addUnderTrip(style, squares)
}

private fun addUnderTrip(style: Style, layer: Layer) {
    if (style.getLayer(TRIP_WALK_LAYER) != null) style.addLayerBelow(layer, TRIP_WALK_LAYER) else style.addLayer(layer)
}

/** Montre ou cache les stations : un trajet montré ne garde que ses stations. */
internal fun showVelovStationLayers(style: Style, visible: Boolean) {
    val visibility = PropertyFactory.visibility(if (visible) Property.VISIBLE else Property.NONE)
    listOf(VELOV_DOT_LAYER, VELOV_LAYER).forEach { style.getLayer(it)?.setProperties(visibility) }
}

/** Ce que la carte montre du trajet : l'arrivée seule pendant le calcul, puis le trajet proposé. */
internal class VelovTripDrawing(
    val from: VelovPlace?,
    val to: VelovPlace,
    val trip: VelovTrip?,
    /** La zone dont toutes les stations se montrent ; de l'autre, seule la station retenue. */
    val zone: VelovTripZone,
    /** Le filtre de la carte : le pictogramme des marqueurs ([VelovTripTexts.symbol]). */
    val filter: VelovFilter
)

/**
 * Pose ou met à jour le trajet sur la carte ; null l'efface. Les couleurs viennent des jetons partagés,
 * pour le thème [isDark].
 */
internal fun syncVelovTripLayers(style: Style, drawing: VelovTripDrawing?, isDark: Boolean) {
    val accent = AppColors.accent.hex(isDark)
    val lines = mutableListOf<Feature>()
    val starts = mutableListOf<Feature>()
    val options = mutableListOf<Feature>()
    val pins = mutableListOf<Feature>()
    if (drawing != null) {
        val found = drawing.trip
        val from = drawing.from
        if (found != null && from != null) {
            val departure = found.departure.chosen.station.coordinate
            val arrival = found.arrival.chosen.station.coordinate
            lines += line("walk", from.coordinate, departure)
            lines += line("ride", departure, arrival)
            lines += line("walk", arrival, drawing.to.coordinate)
            if (from.kind != VelovPlaceKind.POSITION && from.kind != VelovPlaceKind.STATION) {
                starts += Feature.fromGeometry(point(from.coordinate))
            }
            val zone = drawing.zone
            val shown = found.end(zone)
            val other = found.end(zone.other).chosen
            val symbol = VelovTripTexts.symbol(zone, drawing.filter)
            shown.options.filter { !it.chosen && it.station.id != other.station.id }.forEach {
                options += optionPin(style, it, symbol, zone, isDark)
            }
            pins += chosenPin(style, other, VelovTripTexts.symbol(zone.other, drawing.filter), VelovTripTexts.zone(zone.other), isDark)
            pins += chosenPin(style, shown.chosen, symbol, VelovTripTexts.zone(zone), isDark)
        }
        if (style.getImage(DESTINATION_ICON) == null) style.addImage(DESTINATION_ICON, destinationPinBitmap(AppColors.error.hex(isDark)))
        pins += Feature.fromGeometry(point(drawing.to.coordinate), JsonObject().apply {
            addProperty("icon", DESTINATION_ICON)
            addProperty("anchor", Property.ICON_ANCHOR_BOTTOM)
        })
    }
    val existing = style.getSourceAs<GeoJsonSource>(TRIP_LINES_SRC)
    if (existing != null) {
        existing.setGeoJson(FeatureCollection.fromFeatures(lines))
        style.getSourceAs<GeoJsonSource>(TRIP_FROM_SRC)?.setGeoJson(FeatureCollection.fromFeatures(starts))
        style.getSourceAs<GeoJsonSource>(TRIP_OPTIONS_SRC)?.setGeoJson(FeatureCollection.fromFeatures(options))
        style.getSourceAs<GeoJsonSource>(TRIP_PINS_SRC)?.setGeoJson(FeatureCollection.fromFeatures(pins))
        return
    }
    style.addSource(GeoJsonSource(TRIP_LINES_SRC, FeatureCollection.fromFeatures(lines)))
    style.addSource(GeoJsonSource(TRIP_FROM_SRC, FeatureCollection.fromFeatures(starts)))
    style.addSource(GeoJsonSource(TRIP_OPTIONS_SRC, FeatureCollection.fromFeatures(options)))
    style.addSource(GeoJsonSource(TRIP_PINS_SRC, FeatureCollection.fromFeatures(pins)))
    style.addLayer(LineLayer(TRIP_WALK_LAYER, TRIP_LINES_SRC).withProperties(
        PropertyFactory.lineColor(accent),
        PropertyFactory.lineWidth(3.5f),
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        // Des points : un trait nul et un vide de deux largeurs, arrondis par le bout de ligne.
        PropertyFactory.lineDasharray(arrayOf(0f, 2f))
    ).withFilter(Expression.eq(Expression.get("kind"), "walk")))
    style.addLayer(LineLayer(TRIP_RIDE_LAYER, TRIP_LINES_SRC).withProperties(
        PropertyFactory.lineColor(accent),
        PropertyFactory.lineOpacity(0.75f),
        PropertyFactory.lineWidth(4f),
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND)
    ).withFilter(Expression.eq(Expression.get("kind"), "ride")))
    // Le lieu de départ quand ce n'est ni la position (le point bleu) ni une station.
    style.addLayer(CircleLayer(TRIP_FROM_LAYER, TRIP_FROM_SRC).withProperties(
        PropertyFactory.circleColor(accent),
        PropertyFactory.circleRadius(7f),
        PropertyFactory.circleStrokeColor(AndroidColor.WHITE),
        PropertyFactory.circleStrokeWidth(2.5f)
    ))
    listOf(TRIP_OPTIONS_LAYER to TRIP_OPTIONS_SRC, TRIP_PINS_LAYER to TRIP_PINS_SRC).forEach { (layer, source) ->
        style.addLayer(SymbolLayer(layer, source).withProperties(
            PropertyFactory.iconImage(Expression.get("icon")),
            PropertyFactory.iconAnchor(Expression.get("anchor")),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true)
        ))
    }
}

private fun point(at: GeoLatLng): Point = Point.fromLngLat(at.longitude, at.latitude)

private fun line(kind: String, from: GeoLatLng, to: GeoLatLng): Feature =
    Feature.fromGeometry(LineString.fromLngLats(listOf(point(from), point(to))), JsonObject().apply { addProperty("kind", kind) })

/** Une station possible de la zone [zone] : son marqueur, avec son compte ou sa fourchette à l'heure où l'on y sera. */
private fun optionPin(style: Style, option: VelovTripOption, filter: VelovFilter, zone: VelovTripZone, isDark: Boolean): Feature {
    val hex = AppColors.parkingAvailability(option.availability).hex(isDark)
    val key = "velov_trip_option_${filter.name}_${option.label}_${hex.removePrefix("#")}"
    if (style.getImage(key) == null) style.addImage(key, velovMarkerBitmap(option.label, hex, filter))
    return Feature.fromGeometry(point(option.station.coordinate), JsonObject().apply {
        addProperty("icon", key)
        addProperty("anchor", Property.ICON_ANCHOR_CENTER)
        addProperty("id", option.station.id)
        addProperty("zone", zone.name)
    })
}

/** Une station retenue : son marqueur cerclé d'accent et, à côté, « Départ » ou « Arrivée ». */
private fun chosenPin(style: Style, option: VelovTripOption, filter: VelovFilter, caption: String, isDark: Boolean): Feature {
    val hex = AppColors.parkingAvailability(option.availability).hex(isDark)
    val key = "velov_trip_${caption}_${filter.name}_${option.label}_${hex.removePrefix("#")}_$isDark"
    if (style.getImage(key) == null) {
        style.addImage(key, velovTripMarkerBitmap(option.label, hex, filter, caption, AppColors.accent.hex(isDark), AppColors.mapChrome.hex(isDark), isDark))
    }
    return Feature.fromGeometry(point(option.station.coordinate), JsonObject().apply {
        addProperty("icon", key)
        addProperty("anchor", Property.ICON_ANCHOR_CENTER)
    })
}

// ── Dessins ────────────────────────────────────────────────────────────────

private val density: Float get() = android.content.res.Resources.getSystem().displayMetrics.density

/** Largeur et hauteur, en pixels, du marqueur d'une station qui porte [label]. */
private fun velovMarkerSize(label: String): Pair<Int, Int> {
    val height = (30 * density).toInt()
    return maxOf(height, (labelPaint().measureText(label) + 10 * density).toInt()) to height
}

private fun labelPaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = AndroidColor.WHITE; textSize = 10f * density; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.CENTER
}

/**
 * Marqueur d'une station Vélo'v au zoom serré : carré arrondi à la couleur de disponibilité, le
 * pictogramme du filtre courant et [label], le nombre compté ou la fourchette prévue (parité iOS
 * `VelovMarker`). Le carré s'élargit pour une fourchette (« 12–25 ») en gardant autour du texte la
 * marge d'un nombre.
 */
fun velovMarkerBitmap(label: String, colorHex: String, filter: VelovFilter): Bitmap {
    val (width, height) = velovMarkerSize(label)
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    drawVelovMarker(Canvas(bmp), 0f, 0f, label, colorHex, filter)
    return bmp
}

/** Dessine le marqueur de [velovMarkerBitmap] avec son coin haut gauche en ([left], [top]). */
private fun drawVelovMarker(canvas: Canvas, left: Float, top: Float, label: String, colorHex: String, filter: VelovFilter) {
    val (width, height) = velovMarkerSize(label)
    val inset = 1.5f * density
    val rect = RectF(left + inset, top + inset, left + width - inset, top + height - inset)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.parseColor(colorHex); style = Paint.Style.FILL; setShadowLayer(2f * density, 0f, density, AndroidColor.argb(64, 0, 0, 0)) }
    canvas.drawRoundRect(rect, 9 * density, 9 * density, fill)
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.argb(230, 255, 255, 255); style = Paint.Style.STROKE; strokeWidth = 1.5f * density }
    canvas.drawRoundRect(rect, 9 * density, 9 * density, stroke)
    val cx = left + width / 2f
    fun y(at: Float) = top + at * density
    if (filter == VelovFilter.STANDS) {
        // Un « P » de place libre, comme le pictogramme des parkings.
        val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE; textSize = 13f * density
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.CENTER
        }
        canvas.drawText("P", cx, y(14.5f), letter)
    } else if (filter == VelovFilter.ELECTRIC) {
        // Éclair plein.
        val bolt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; style = Paint.Style.FILL }
        val path = android.graphics.Path().apply {
            moveTo(cx + 1.5f * density, y(4.5f))
            lineTo(cx - 3.5f * density, y(11f))
            lineTo(cx - 0.5f * density, y(11f))
            lineTo(cx - 1.5f * density, y(16.5f))
            lineTo(cx + 3.5f * density, y(9.5f))
            lineTo(cx + 0.5f * density, y(9.5f))
            close()
        }
        canvas.drawPath(path, bolt)
    } else {
        // Vélo stylisé : deux roues et un cadre.
        val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.4f * density; strokeCap = Paint.Cap.ROUND }
        val wheelY = y(12.5f)
        val wheelR = 3.2f * density
        canvas.drawCircle(cx - 5.5f * density, wheelY, wheelR, glyph)
        canvas.drawCircle(cx + 5.5f * density, wheelY, wheelR, glyph)
        canvas.drawLine(cx - 5.5f * density, wheelY, cx - 1f * density, y(7f), glyph)
        canvas.drawLine(cx - 1f * density, y(7f), cx + 5.5f * density, wheelY, glyph)
        canvas.drawLine(cx - 1f * density, y(7f), cx + 2.5f * density, y(6f), glyph)
        canvas.drawLine(cx - 5.5f * density, wheelY, cx + 1.5f * density, wheelY, glyph)
    }
    canvas.drawText(label, cx, top + height - 4.5f * density, labelPaint())
}

/**
 * Marqueur d'une station du trajet : celui de la carte, cerclé d'accent, et à sa droite une capsule
 * « Départ » ou « Arrivée » ([caption]) sur le fond des barres de la carte ([chromeHex]). L'image est
 * symétrique, la capsule ayant son pendant vide à gauche : le marqueur reste centré sur la station.
 */
private fun velovTripMarkerBitmap(label: String, colorHex: String, filter: VelovFilter, caption: String, accentHex: String, chromeHex: String, isDark: Boolean): Bitmap {
    val (markerWidth, markerHeight) = velovMarkerSize(label)
    val ring = 3f * density
    val gap = 2f * density
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (isDark) AndroidColor.WHITE else AndroidColor.BLACK
        textSize = 12f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val capsuleWidth = text.measureText(caption) + 20 * density
    val capsuleHeight = 26 * density
    val ringed = markerWidth + 2 * (ring + gap)
    val spacing = 6 * density
    val width = (ringed + 2 * (spacing + capsuleWidth)).toInt()
    val height = maxOf(markerHeight + 2 * (ring + gap), capsuleHeight + 4 * density).toInt()
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val markerLeft = (width - markerWidth) / 2f
    val markerTop = (height - markerHeight) / 2f
    drawVelovMarker(canvas, markerLeft, markerTop, label, colorHex, filter)
    val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.parseColor(accentHex); style = Paint.Style.STROKE; strokeWidth = ring }
    val around = RectF(markerLeft - gap - ring / 2, markerTop - gap - ring / 2, markerLeft + markerWidth + gap + ring / 2, markerTop + markerHeight + gap + ring / 2)
    canvas.drawRoundRect(around, 11 * density, 11 * density, outline)
    val capsuleLeft = (width + ringed) / 2f + spacing
    val capsuleTop = (height - capsuleHeight) / 2f
    val capsule = RectF(capsuleLeft, capsuleTop, capsuleLeft + capsuleWidth, capsuleTop + capsuleHeight)
    val chrome = AndroidColor.parseColor(chromeHex)
    val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(235, AndroidColor.red(chrome), AndroidColor.green(chrome), AndroidColor.blue(chrome))
        setShadowLayer(2f * density, 0f, density, AndroidColor.argb(50, 0, 0, 0))
    }
    canvas.drawRoundRect(capsule, capsuleHeight / 2, capsuleHeight / 2, background)
    canvas.drawText(caption, capsuleLeft + 10 * density, capsuleTop + capsuleHeight / 2 - (text.ascent() + text.descent()) / 2, text)
    return bmp
}

/** L'épingle de l'arrivée, à la couleur des erreurs comme sur iOS, sa pointe sur le lieu. */
private fun destinationPinBitmap(colorHex: String): Bitmap {
    val width = (28 * density).toInt()
    val height = (38 * density).toInt()
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val radius = 12 * density
    val cx = width / 2f
    val cy = radius + 2 * density
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor(colorHex)
        setShadowLayer(2f * density, 0f, density, AndroidColor.argb(64, 0, 0, 0))
    }
    val body = android.graphics.Path().apply {
        addCircle(cx, cy, radius, android.graphics.Path.Direction.CW)
        moveTo(cx - radius * 0.62f, cy + radius * 0.78f)
        lineTo(cx, height - 2 * density)
        lineTo(cx + radius * 0.62f, cy + radius * 0.78f)
        close()
    }
    canvas.drawPath(body, fill)
    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.5f * density }
    canvas.drawCircle(cx, cy, radius, ring)
    canvas.drawCircle(cx, cy, 4.5f * density, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE })
    return bmp
}
