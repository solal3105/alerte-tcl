package com.alertetcl.android.ui.live

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.alertetcl.shared.design.AppColors
import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.geo.GeoRegion
import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.models.LineColors
import com.alertetcl.shared.models.NetworkCuts
import com.google.gson.JsonObject
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.math.cos

// Coupures du réseau sur la carte Transport : dessine ce que rendent `NetworkCuts.mapCuts` et
// `NetworkCuts.markers` (module partagé). Un fond efface la couleur de la ligne, puis des points gris
// (coupé) ou des tirets à sa couleur (plus tard aujourd'hui), des repères le long des tronçons (badge
// de la ligne et son signe, regroupés quand ils se chevauchent), et la marque des arrêts touchés.
// Règles dans DESIGN.md (« Coupures du réseau »).

internal const val CUTS_CASING_LAYER = "cuts-casing-layer"
internal const val CUT_MARKERS_LAYER = "cut-markers-layer"
internal const val CUT_MARKS_LAYER = "cut-marks-layer"
private const val CUTS_SRC = "cuts-src"
private const val CUT_MARKERS_SRC = "cut-markers-src"
private const val CUT_MARKS_SRC = "cut-marks-src"
private const val CUTS_DOTS_LAYER = "cuts-dots-layer"
private const val CUTS_DASH_LAYER = "cuts-dash-layer"
private const val MARK_SOME_ICON = "cut_mark_some"
private const val MARK_ALL_ICON = "cut_mark_all"
/** Les bitmaps de la carte sont dessinés à cette échelle, comme ceux des arrêts et des véhicules. */
private const val DENSITY = 3f

/** Arrêt marqué : sa position et ce qu'il faut y poser. */
internal data class MarkedStop(val position: LatLng, val mark: NetworkCuts.StopMark)

/** Échelle de la carte et partie à couvrir de repères, relues à chaque arrêt de la caméra. */
internal data class CutCamera(val metersPerPoint: Double, val visible: GeoRegion)

/**
 * La caméra telle que les repères la voient. La région couvre deux fois l'écran dans chaque sens : un
 * petit déplacement ne montre pas de bord vide. [density] : pixels par dp.
 */
internal fun readCutCamera(map: MapLibreMap, density: Float): CutCamera? {
    val projection = map.projection
    val bounds = projection.visibleRegion.latLngBounds
    val widthDp = (projection.toScreenLocation(bounds.northEast).x - projection.toScreenLocation(bounds.northWest).x) / density
    if (widthDp <= 0f) return null
    val center = bounds.center
    val metersPerPoint = bounds.longitudeSpan * 111_320.0 * cos(Math.toRadians(center.latitude)) / widthDp
    return CutCamera(metersPerPoint, GeoRegion(LatLng(center.latitude, center.longitude), bounds.latitudeSpan, bounds.longitudeSpan))
}

/**
 * Pose ou met à jour les tracés des coupures [placed] et les marques des arrêts. [below] : couches
 * existantes sous lesquelles glisser les tracés (les arrêts et les véhicules restent au-dessus).
 */
internal fun syncCutLayers(
    style: Style,
    placed: List<NetworkCuts.PlacedCut>,
    marks: List<MarkedStop>,
    isDark: Boolean,
    below: Array<String>,
    marksBelow: Array<String>
) {
    val lines = FeatureCollection.fromFeatures(placed.flatMap { cut ->
        cut.drawnTraces.map { trace ->
            Feature.fromGeometry(
                LineString.fromLngLats(trace.map { Point.fromLngLat(it.longitude, it.latitude) }),
                JsonObject().apply {
                    addProperty("style", cut.mapCut.style.name)
                    addProperty("color", LineColors.routeStrokeHex(cut.mapCut.line))
                }
            )
        }
    })
    if (style.getImage(MARK_SOME_ICON) == null) style.addImage(MARK_SOME_ICON, stopMarkBitmap(allLines = false))
    if (style.getImage(MARK_ALL_ICON) == null) style.addImage(MARK_ALL_ICON, stopMarkBitmap(allLines = true))
    val markFeatures = marks.map { m ->
        Feature.fromGeometry(Point.fromLngLat(m.position.longitude, m.position.latitude), JsonObject().apply {
            addProperty("icon", if (m.mark == NetworkCuts.StopMark.ALL_LINES) MARK_ALL_ICON else MARK_SOME_ICON)
        })
    }

    val linesSource = style.getSourceAs<GeoJsonSource>(CUTS_SRC)
    if (linesSource != null) {
        linesSource.setGeoJson(lines)
        style.getSourceAs<GeoJsonSource>(CUT_MARKS_SRC)?.setGeoJson(FeatureCollection.fromFeatures(markFeatures))
        return
    }
    style.addSource(GeoJsonSource(CUTS_SRC, lines))
    style.addSource(GeoJsonSource(CUT_MARKS_SRC, FeatureCollection.fromFeatures(markFeatures)))

    val casing = LineLayer(CUTS_CASING_LAYER, CUTS_SRC).withProperties(
        PropertyFactory.lineColor(AppColors.cutCasing.hex(isDark)),
        PropertyFactory.lineWidth(MapStyle.CUT_CASING_WIDTH.toFloat()),
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
    )
    val dots = LineLayer(CUTS_DOTS_LAYER, CUTS_SRC).withProperties(
        PropertyFactory.lineColor(AppColors.cutTrace.hex(isDark)),
        PropertyFactory.lineWidth(MapStyle.CUT_DOT_WIDTH.toFloat()),
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        PropertyFactory.lineDasharray(dashArray(MapStyle.CUT_DOT_PATTERN, MapStyle.CUT_DOT_WIDTH))
    ).withFilter(Expression.eq(Expression.get("style"), Expression.literal(NetworkCuts.MapStyleKind.CUT.name)))
    val dashes = LineLayer(CUTS_DASH_LAYER, CUTS_SRC).withProperties(
        PropertyFactory.lineColor(Expression.get("color")),
        PropertyFactory.lineWidth(MapStyle.SOON_DASH_WIDTH.toFloat()),
        PropertyFactory.lineCap(Property.LINE_CAP_BUTT),
        PropertyFactory.lineDasharray(dashArray(MapStyle.SOON_DASH_PATTERN, MapStyle.SOON_DASH_WIDTH))
    ).withFilter(Expression.eq(Expression.get("style"), Expression.literal(NetworkCuts.MapStyleKind.SOON.name)))
    val anchorBelow = below.firstOrNull { style.getLayer(it) != null }
    listOf(casing, dots, dashes).forEach { if (anchorBelow != null) style.addLayerBelow(it, anchorBelow) else style.addLayer(it) }

    val marksLayer = SymbolLayer(CUT_MARKS_LAYER, CUT_MARKS_SRC).withProperties(
        PropertyFactory.iconImage(Expression.get("icon")),
        PropertyFactory.iconAllowOverlap(true),
        PropertyFactory.iconIgnorePlacement(true)
    )
    marksLayer.setMinZoom(MapStyle.ZOOM_STOPS.toFloat())
    val marksAnchor = marksBelow.firstOrNull { style.getLayer(it) != null }
    if (marksAnchor != null) style.addLayerBelow(marksLayer, marksAnchor) else style.addLayer(marksLayer)
}

/**
 * Pose les repères [markers], sous la première des couches [below] déjà présentes (les véhicules restent
 * au-dessus) : on les touche pour ouvrir la fiche de la ligne, ou la
 * liste des lignes d'un repère groupé (propriété « key », `CutMarker.key`). [paletteVersion] fait partie
 * du nom des images : de nouvelles couleurs de lignes les redessinent.
 */
internal fun syncCutMarkers(
    style: Style,
    markers: List<NetworkCuts.CutMarker>,
    isDark: Boolean,
    onSurface: Int,
    paletteVersion: Int,
    below: Array<String>
) {
    val features = FeatureCollection.fromFeatures(markers.map { marker ->
        val icon = "cutmk${paletteVersion}_${if (isDark) "d" else "l"}_${marker.imageKey}".replace(Regex("[^A-Za-z0-9_]"), "_")
        if (style.getImage(icon) == null) style.addImage(icon, cutMarkerBitmap(marker, isDark, onSurface))
        Feature.fromGeometry(Point.fromLngLat(marker.position.longitude, marker.position.latitude), JsonObject().apply {
            addProperty("icon", icon)
            addProperty("key", marker.key)
        })
    })
    val source = style.getSourceAs<GeoJsonSource>(CUT_MARKERS_SRC)
    if (source != null) {
        source.setGeoJson(features)
        return
    }
    style.addSource(GeoJsonSource(CUT_MARKERS_SRC, features))
    val layer = SymbolLayer(CUT_MARKERS_LAYER, CUT_MARKERS_SRC).withProperties(
        PropertyFactory.iconImage(Expression.get("icon")),
        PropertyFactory.iconAllowOverlap(true),
        PropertyFactory.iconIgnorePlacement(true)
    )
    val anchor = below.firstOrNull { style.getLayer(it) != null }
    if (anchor != null) style.addLayerBelow(layer, anchor) else style.addLayer(layer)
}

/** Motif en points d'écran ramené à l'épaisseur du trait, l'unité de MapLibre. */
private fun dashArray(pattern: List<Double>, width: Double): Array<Float> = pattern.map { (it / width).toFloat() }.toTypedArray()

/**
 * Repère : badge carré de la ligne (ou deux badges et « +N » d'un repère groupé) dans un liseré, le signe
 * en haut à droite. La marge autour garde le centre de l'image au centre des badges, posé sur le tracé.
 * Mêmes dimensions que sur iOS (`MapStyle`).
 */
private fun cutMarkerBitmap(marker: NetworkCuts.CutMarker, isDark: Boolean, onSurface: Int): Bitmap {
    val d = DENSITY
    val badgeH = MapStyle.CUT_MARKER_BADGE.toFloat() * d
    val ring = MapStyle.CUT_MARKER_RING.toFloat() * d
    val overflow = MapStyle.CUT_MARKER_SIGN_OVERFLOW.toFloat() * d
    val sign = MapStyle.CUT_MARKER_SIGN.toFloat() * d
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    val moreText = "+${marker.more}"
    val widths = marker.badges.map { MapStyle.cutMarkerBadgeWidth(it, MapStyle.CUT_MARKER_BADGE).toFloat() * d }
    text.textSize = 12 * d
    val moreW = if (marker.more > 0) maxOf(badgeH, text.measureText(moreText) + 10 * d) else 0f
    val items = widths + listOfNotNull(moreW.takeIf { it > 0 })
    val pillW = items.sum() + ring * (items.size - 1) + 2 * ring
    val pillH = badgeH + 2 * ring
    val margin = overflow + 6 * d
    val bmp = Bitmap.createBitmap((pillW + 2 * margin).toInt(), (pillH + 2 * margin).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    fill.color = AndroidColor.parseColor(AppColors.cutMarkerRing.hex(isDark))
    fill.setShadowLayer(2 * d, 0f, 1.5f * d, AndroidColor.argb(77, 0, 0, 0))
    canvas.drawRoundRect(RectF(margin, margin, margin + pillW, margin + pillH), 7 * d, 7 * d, fill)
    fill.clearShadowLayer()

    var x = margin + ring
    val top = margin + ring
    val radius = badgeH * 0.2f
    marker.badges.forEachIndexed { i, line ->
        val rect = RectF(x, top, x + widths[i], top + badgeH)
        fill.color = AndroidColor.parseColor(LineColors.backgroundHex(line))
        canvas.drawRoundRect(rect, radius, radius, fill)
        if (LineColors.needsBorder(line)) {
            val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = d; color = AndroidColor.parseColor(AppColors.neutralBorder.hex(isDark)) }
            canvas.drawRoundRect(RectF(rect.left + d / 2, rect.top + d / 2, rect.right - d / 2, rect.bottom - d / 2), radius, radius, border)
        }
        text.textSize = badgeH * MapStyle.cutMarkerFontScale(line).toFloat()
        text.color = AndroidColor.parseColor(LineColors.textHex(line))
        canvas.drawText(line, rect.centerX(), rect.centerY() + text.textSize * 0.36f, text)
        x += widths[i] + ring
    }
    if (marker.more > 0) {
        val rect = RectF(x, top, x + moreW, top + badgeH)
        fill.color = AndroidColor.parseColor(AppColors.neutralFill.hex(isDark))
        canvas.drawRoundRect(rect, 5 * d, 5 * d, fill)
        text.textSize = 12 * d
        text.color = onSurface
        canvas.drawText(moreText, rect.centerX(), rect.centerY() + text.textSize * 0.36f, text)
    }

    // Le signe, cerclé du liseré, déborde du coin haut droit.
    val cx = margin + pillW + overflow - (sign / 2 + ring)
    val cy = margin - overflow + (sign / 2 + ring)
    fill.color = AndroidColor.parseColor(AppColors.cutMarkerRing.hex(isDark))
    canvas.drawCircle(cx, cy, sign / 2 + ring, fill)
    drawCutSign(canvas, marker.sign, cx, cy, sign, isDark)
    return bmp
}

/** Signe d'un repère cerclé du liseré, seul, pour la feuille d'un repère groupé. [diameter] en dp. */
internal fun cutSignBitmap(sign: NetworkCuts.Sign, isDark: Boolean, diameter: Float): Bitmap {
    val d = DENSITY
    val ring = MapStyle.CUT_MARKER_RING.toFloat() * d
    val radius = diameter * d / 2 + ring
    val bmp = Bitmap.createBitmap((2 * radius).toInt(), (2 * radius).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawCircle(radius, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.parseColor(AppColors.cutMarkerRing.hex(isDark)) })
    drawCutSign(canvas, sign, radius, radius, diameter * d, isDark)
    return bmp
}

/** Signe d'un repère, centré en ([cx], [cy]) : rond rouge barré, rond orange « ! » ou rond orange à l'horloge. */
private fun drawCutSign(canvas: Canvas, sign: NetworkCuts.Sign, cx: Float, cy: Float, diameter: Float, isDark: Boolean) {
    val color = if (sign == NetworkCuts.Sign.STOPPED) AppColors.error else AppColors.warning
    canvas.drawCircle(cx, cy, diameter / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = AndroidColor.parseColor(color.hex(isDark)) })
    val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = AndroidColor.WHITE }
    val left = cx - diameter / 2
    val top = cy - diameter / 2
    when (sign) {
        NetworkCuts.Sign.STOPPED -> canvas.drawRoundRect(
            RectF(left + diameter * 0.275f, top + diameter * 0.44f, left + diameter * 0.725f, top + diameter * 0.565f),
            diameter * 0.06f, diameter * 0.06f, white
        )
        NetworkCuts.Sign.LATER -> {
            white.style = Paint.Style.STROKE
            white.strokeWidth = diameter * 0.13f
            white.strokeCap = Paint.Cap.ROUND
            white.strokeJoin = Paint.Join.ROUND
            val hands = android.graphics.Path().apply {
                moveTo(left + diameter * 0.5f, top + diameter * 0.3f)
                lineTo(left + diameter * 0.5f, top + diameter * 0.52f)
                lineTo(left + diameter * 0.66f, top + diameter * 0.61f)
            }
            canvas.drawPath(hands, white)
        }
        NetworkCuts.Sign.DISRUPTED -> {
            canvas.drawRoundRect(
                RectF(left + diameter * 0.445f, top + diameter * 0.2f, left + diameter * 0.555f, top + diameter * 0.54f),
                diameter * 0.055f, diameter * 0.055f, white
            )
            canvas.drawCircle(left + diameter * 0.5f, top + diameter * 0.69f, diameter * 0.06f, white)
        }
    }
}

/**
 * Marque d'un arrêt, centrée sur lui : cercle gris barré quand plus aucune ligne ne passe ([allLines]),
 * sinon petit sens interdit rouge en haut à droite du disque.
 */
private fun stopMarkBitmap(allLines: Boolean): Bitmap {
    val d = DENSITY
    val side = (24 * d).toInt()
    val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val c = side / 2f
    if (allLines) {
        val grey = AndroidColor.parseColor(AppColors.cutTrace.light)
        val r = 8 * d
        canvas.drawCircle(c, c, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE })
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = grey; style = Paint.Style.STROKE; strokeWidth = 1.6f * d; strokeCap = Paint.Cap.ROUND }
        canvas.drawCircle(c, c, r, stroke)
        val k = r * 0.45f
        canvas.drawLine(c - k, c - k, c + k, c + k, stroke)
        canvas.drawLine(c + k, c - k, c - k, c + k, stroke)
    } else {
        val r = 5 * d
        val x = c + 6 * d; val y = c - 6 * d
        canvas.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.parseColor(AppColors.error.light) })
        canvas.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; style = Paint.Style.STROKE; strokeWidth = d })
        canvas.drawRect(x - r * 0.55f, y - d, x + r * 0.55f, y + d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE })
    }
    return bmp
}
