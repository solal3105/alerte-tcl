package com.alertetcl.android.ui.live

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import com.alertetcl.shared.design.AppColors
import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.models.NetworkCuts
import com.google.gson.JsonObject
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

// Coupures du réseau sur la carte Transport : les morceaux en pointillés des lignes coupées en ce moment
// (`NetworkCuts.routePieces`, module partagé, découpés avec les tracés dans `buildRoutesGeoJson`) et la
// marque des arrêts touchés. Règles dans DESIGN.md (« Coupures du réseau »).

internal const val CUT_ROUTES_LAYER = "cut-routes-layer"
internal const val CUT_MARKS_LAYER = "cut-marks-layer"
private const val CUT_ROUTES_SRC = "cut-routes-src"
private const val CUT_MARKS_SRC = "cut-marks-src"
private const val MARK_SOME_ICON = "cut_mark_some"
private const val MARK_ALL_ICON = "cut_mark_all"
/** Les bitmaps de la carte sont dessinés à cette échelle, comme ceux des arrêts et des véhicules. */
private const val DENSITY = 3f

/** Arrêt marqué : sa position et ce qu'il faut y poser. */
internal data class MarkedStop(val position: LatLng, val mark: NetworkCuts.StopMark)

/**
 * Pose ou met à jour les morceaux en pointillés des lignes coupées ([features], GeoJSON de chaque morceau,
 * avec sa ligne, sa couleur et son épaisseur), sous la première des couches [below] déjà présentes : sous les
 * tracés pleins, pour qu'une ligne qui roule sur la même voie se voie. On les touche pour ouvrir la page de
 * la ligne (propriété « line »).
 */
internal fun syncCutRoutes(style: Style, features: List<String>, below: Array<String>) {
    val geojson = features.joinToString(",", prefix = "{\"type\":\"FeatureCollection\",\"features\":[", postfix = "]}")
    val source = style.getSourceAs<GeoJsonSource>(CUT_ROUTES_SRC)
    if (source != null) {
        source.setGeoJson(geojson)
        return
    }
    style.addSource(GeoJsonSource(CUT_ROUTES_SRC, geojson))
    val layer = LineLayer(CUT_ROUTES_LAYER, CUT_ROUTES_SRC).withProperties(
        PropertyFactory.lineColor(Expression.get("color")),
        PropertyFactory.lineWidth(Expression.get("width")),
        PropertyFactory.lineOpacity(MapStyle.routeOpacity.toFloat()),
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        PropertyFactory.lineDasharray(MapStyle.CUT_DOT_PATTERN.map { it.toFloat() }.toTypedArray())
    )
    val anchor = below.firstOrNull { style.getLayer(it) != null }
    if (anchor != null) style.addLayerBelow(layer, anchor) else style.addLayer(layer)
}

/** Pose ou met à jour la marque des arrêts touchés [marks], sous la première des couches [below] déjà présentes. */
internal fun syncStopMarks(style: Style, marks: List<MarkedStop>, below: Array<String>) {
    if (style.getImage(MARK_SOME_ICON) == null) style.addImage(MARK_SOME_ICON, stopMarkBitmap(allLines = false))
    if (style.getImage(MARK_ALL_ICON) == null) style.addImage(MARK_ALL_ICON, stopMarkBitmap(allLines = true))
    val features = FeatureCollection.fromFeatures(marks.map { m ->
        Feature.fromGeometry(Point.fromLngLat(m.position.longitude, m.position.latitude), JsonObject().apply {
            addProperty("icon", if (m.mark == NetworkCuts.StopMark.ALL_LINES) MARK_ALL_ICON else MARK_SOME_ICON)
        })
    })
    val source = style.getSourceAs<GeoJsonSource>(CUT_MARKS_SRC)
    if (source != null) {
        source.setGeoJson(features)
        return
    }
    style.addSource(GeoJsonSource(CUT_MARKS_SRC, features))
    val layer = SymbolLayer(CUT_MARKS_LAYER, CUT_MARKS_SRC).withProperties(
        PropertyFactory.iconImage(Expression.get("icon")),
        PropertyFactory.iconAllowOverlap(true),
        PropertyFactory.iconIgnorePlacement(true)
    )
    layer.setMinZoom(MapStyle.ZOOM_STOPS.toFloat())
    val anchor = below.firstOrNull { style.getLayer(it) != null }
    if (anchor != null) style.addLayerBelow(layer, anchor) else style.addLayer(layer)
}

/** Signe d'une coupure cerclé de son liseré, pour les lignes de « Lignes et horaires ». [diameter] en dp. */
internal fun cutSignBitmap(sign: NetworkCuts.Sign, isDark: Boolean, diameter: Float): Bitmap {
    val d = DENSITY
    val ring = MapStyle.CUT_SIGN_RING.toFloat() * d
    val radius = diameter * d / 2 + ring
    val bmp = Bitmap.createBitmap((2 * radius).toInt(), (2 * radius).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawCircle(radius, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.parseColor(AppColors.cutSignRing.hex(isDark)) })
    drawCutSign(canvas, sign, radius, radius, diameter * d, isDark)
    return bmp
}

/** Signe d'une coupure, centré en ([cx], [cy]) : rond rouge barré, rond orange « ! » ou rond orange à l'horloge. */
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
