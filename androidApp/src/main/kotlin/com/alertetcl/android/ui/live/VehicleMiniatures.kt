package com.alertetcl.android.ui.live

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import com.alertetcl.android.ui.vehicle3d.MiniatureStore
import com.alertetcl.shared.design.AppColors
import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.models.LineColors
import com.alertetcl.shared.models.LinePalette
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.StageLight
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer

// Les véhicules de la carte Transport au niveau des rues : chacun montre sa miniature ([MapMiniature]), le numéro de sa ligne
// à ses pieds. Un véhicule dont on ne connaît pas le cap garde son marqueur. Parité iOS VehicleAnnotationView, règles dans
// DESIGN.md (« Véhicules de la carte »).

internal const val MINIATURES_LAYER = "miniatures-layer"
private const val MINIATURE_HALO_LAYER = "miniature-halo-layer"
private const val MINIATURE_LABELS_LAYER = "miniature-labels-layer"

/** Le côté des images peintes ici, étirées à la taille de la miniature. */
private const val HALO_PIXELS = 300

private val showsMiniature = Expression.has("picture")

/** Vrai pour un véhicule qui garde son marqueur, ou son point. */
internal val showsMarker: Expression = Expression.not(showsMiniature)

/** Pose les couches des miniatures au-dessus de la carte ; elles lisent les véhicules dans [source]. */
internal fun addMiniatureLayers(style: Style, source: String, density: Float) {
    /** La miniature grandit avec le zoom, quel que soit le nombre de points de son image. */
    fun size(pixels: Expression) = PropertyFactory.iconSize(Expression.interpolate(
        Expression.linear(), Expression.zoom(),
        *generateSequence(MapStyle.ZOOM_MINIATURES - 1) { it + 0.5 }.takeWhile { it <= 20 }
            .map { Expression.stop(it, Expression.division(Expression.literal(MapMiniature.side(it) * density), pixels)) }.toList().toTypedArray()
    ))
    fun layer(id: String, image: String) = SymbolLayer(id, source).withProperties(
        PropertyFactory.iconImage(Expression.get(image)), PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true)
    )
    style.addLayer(
        layer(MINIATURE_HALO_LAYER, "halo").withProperties(size(Expression.literal(HALO_PIXELS)))
            .withFilter(Expression.all(showsMiniature, Expression.eq(Expression.get("sel"), Expression.literal(1))))
    )
    style.addLayer(
        layer(MINIATURES_LAYER, "picture").withProperties(size(Expression.toNumber(Expression.get("pixels"))), PropertyFactory.iconOffset(Expression.get("lift")))
            .withFilter(showsMiniature)
    )
    style.addLayer(
        layer(MINIATURE_LABELS_LAYER, "label").withProperties(PropertyFactory.iconAnchor(Property.ICON_ANCHOR_TOP), PropertyFactory.iconOffset(Expression.get("drop")))
            .withFilter(showsMiniature)
    )
}

/**
 * Ce que montrent les véhicules sur [style] : l'image de chacun, demandée au peintre dès que sa direction, le zoom ou le
 * thème change.
 */
internal class VehicleMiniatures(private val style: Style, private val store: MiniatureStore, private val isDark: Boolean, private val density: Float) {
    private val shown = HashMap<String, MiniatureStore.Key>()
    private val posted = LinkedHashSet<String>()

    /**
     * Écrit dans [json] ce qu'il faut à la carte pour montrer la miniature de [vehicle], tourné vers [bearing] ; rien tant qu'il
     * garde son marqueur.
     */
    fun append(json: StringBuilder, vehicle: Vehicle, bearing: Double, zoom: Double, isSelected: Boolean) {
        val picture = picture(vehicle, bearing, zoom) ?: return
        val line = vehicle.lineName
        val palette = LinePalette.version.value
        val label = post("miniature-numero $palette $line") { labelBitmap(line) }
        val lift = (0.5 - MapMiniature.GROUND) * picture.pixels / density
        val drop = (MapMiniature.foot(picture.direction) - MapMiniature.GROUND) * MapMiniature.side(zoom) + MapMiniature.LABEL_GAP - LABEL_RING_DP
        json.append(",\"picture\":\"").append(picture.name).append("\",\"pixels\":").append(picture.pixels)
            .append(",\"lift\":[0,").append(lift.toFloat()).append("],\"drop\":[0,").append(drop.toFloat())
            .append("],\"label\":\"").append(label.jsonEscape()).append('"')
        if (isSelected) json.append(",\"halo\":\"").append(post("miniature-halo $palette $line") { haloBitmap(line) }.jsonEscape()).append('"')
    }

    /** Retire de la carte les images que plus personne ne montre, quand il y en a trop. */
    fun tidy(vehicles: Set<String>) {
        shown.keys.retainAll(vehicles)
        if (posted.size <= MOST_IMAGES) return
        val used = shown.values.mapTo(HashSet()) { it.name }
        posted.filter { it.startsWith(PICTURE) && it !in used }.forEach {
            style.removeImage(it)
            posted -= it
        }
    }

    private fun picture(vehicle: Vehicle, bearing: Double, zoom: Double): MiniatureStore.Key? {
        // Sans cap, on ne saurait pas comment tourner la miniature
        if (bearing == 0.0) {
            shown -= vehicle.id
            return null
        }
        val before = shown[vehicle.id]
        val wanted = MiniatureStore.Key(
            before?.model ?: VehicleModel.of(vehicle), MapMiniature.direction(bearing, before?.direction),
            if (isDark) StageLight.NIGHT else StageLight.DAY, MapMiniature.pixels(MapMiniature.side(zoom), density.toDouble())
        )
        if (wanted == before) return before
        // En attendant la bonne image, il garde celle qu'il montre
        val picture = store.picture(wanted) ?: return before
        post(wanted.name) { picture }
        shown[vehicle.id] = wanted
        return wanted
    }

    private fun post(name: String, image: () -> Bitmap): String {
        if (posted.add(name)) style.addImage(name, image())
        return name
    }

    private val MiniatureStore.Key.name get() = "$PICTURE${model.key} $direction $pixels"

    /** Le numéro de la ligne dans sa capsule, détachée de la carte par un liseré. */
    private fun labelBitmap(line: String): Bitmap {
        val ring = LABEL_RING_DP * density
        val width = vehicleLabelWidth(line, density) + 2 * ring
        val height = VEHICLE_LABEL_HEIGHT_DP * density + 2 * ring
        val bitmap = Bitmap.createBitmap(width.toInt(), height.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawRoundRect(0f, 0f, width, height, height / 2, height / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor(AppColors.mapChrome.hex(isDark))
        })
        drawVehicleLabel(canvas, line, width / 2, ring, density)
        return bitmap
    }

    /** Un cercle posé sur la chaussée, vu d'aussi haut que le véhicule, à la couleur de la ligne. */
    private fun haloBitmap(line: String): Bitmap {
        val bitmap = Bitmap.createBitmap(HALO_PIXELS, HALO_PIXELS, Bitmap.Config.ARGB_8888)
        val (halfWidth, halfHeight) = 0.40f * HALO_PIXELS to 0.285f * HALO_PIXELS
        val middle = HALO_PIXELS / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = parseAndroidColor(LineColors.backgroundHex(line)) }
        val canvas = Canvas(bitmap)
        paint.alpha = 56
        canvas.drawOval(middle - halfWidth, middle - halfHeight, middle + halfWidth, middle + halfHeight, paint)
        paint.alpha = 255
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 6f
        canvas.drawOval(middle - halfWidth, middle - halfHeight, middle + halfWidth, middle + halfHeight, paint)
        return bitmap
    }

    private companion object {
        const val PICTURE = "miniature "
        const val LABEL_RING_DP = 1.5f

        /** Assez pour un écran plein de véhicules qui tournent. */
        const val MOST_IMAGES = 60
    }
}
