package com.alertetcl.android.ui.live

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import com.alertetcl.android.ui.vehicle3d.MiniatureStore
import com.alertetcl.shared.design.AppColors
import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.design.MiniaturePicture
import com.alertetcl.shared.design.MiniatureView
import com.alertetcl.shared.geo.LatLng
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
import kotlin.math.PI
import kotlin.math.sin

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
    /** La miniature grandit avec le zoom et en venant vers nous, quel que soit le nombre de points de son image. */
    fun size(pixels: Expression) = PropertyFactory.iconSize(Expression.interpolate(
        Expression.linear(), Expression.zoom(),
        *generateSequence(MapStyle.ZOOM_MINIATURES - 1) { it + 0.5 }.takeWhile { it <= 20 }.map {
            val side = Expression.product(Expression.literal(MapMiniature.side(it) * density), Expression.toNumber(Expression.get("nearness")))
            Expression.stop(it, Expression.division(side, pixels))
        }.toList().toTypedArray()
    ))
    fun layer(id: String, image: String) = SymbolLayer(id, source).withProperties(
        PropertyFactory.iconImage(Expression.get(image)), PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true)
    )
    style.addLayer(
        layer(MINIATURE_HALO_LAYER, "halo").withProperties(size(Expression.literal(HALO_PIXELS)))
            .withFilter(Expression.all(showsMiniature, Expression.eq(Expression.get("sel"), Expression.literal(1))))
    )
    style.addLayer(
        layer(MINIATURES_LAYER, "picture").withProperties(size(Expression.toNumber(Expression.get("pixels"))), PropertyFactory.iconOffset(Expression.get("lift")), PropertyFactory.iconRotate(Expression.toNumber(Expression.get("turn"))))
            .withFilter(showsMiniature)
    )
    style.addLayer(
        layer(MINIATURE_LABELS_LAYER, "label").withProperties(PropertyFactory.iconAnchor(Property.ICON_ANCHOR_TOP), PropertyFactory.iconOffset(Expression.get("drop")))
            .withFilter(showsMiniature)
    )
}

/**
 * Ce que montrent les véhicules sur [style] : l'image de chacun, demandée au peintre dès que la vue qu'on en a, le zoom ou le
 * thème change.
 */
internal class VehicleMiniatures(private val style: Style, private val store: MiniatureStore, private val isDark: Boolean, private val density: Float) {
    private val shown = HashMap<String, MiniaturePicture>()
    private val posted = LinkedHashSet<String>()

    /**
     * Écrit dans [json] ce qu'il faut à la carte pour montrer la miniature de [vehicle] en [place], tourné vers [bearing] ; rien
     * tant qu'il garde son marqueur.
     */
    fun append(json: StringBuilder, vehicle: Vehicle, place: LatLng, bearing: Double, camera: StreetCamera, isSelected: Boolean) {
        // Sans cap, on ne saurait pas comment tourner la miniature
        if (bearing == 0.0) {
            shown -= vehicle.id
            return
        }
        val view = camera.view(place, bearing)
        val picture = picture(vehicle, view, camera.side) ?: return
        val stretch = view.stretch(picture)
        val line = vehicle.lineName
        val palette = LinePalette.version.value
        val label = post("miniature-numero $palette $line") { labelBitmap(line) }
        // MapLibre fait déjà la moitié du chemin : au loin, ses images rapetissent deux fois moins que le sol
        val shrunk = (1 + view.size) / 2
        val lift = (0.5 - MapMiniature.GROUND) * picture.pixels / density
        val drop = (view.foot * camera.side + MapMiniature.LABEL_GAP) / shrunk - LABEL_RING_DP
        json.append(",\"picture\":\"").append(picture.name).append("\",\"pixels\":").append(picture.pixels)
            .append(",\"nearness\":").append((stretch.scale / shrunk).toFloat()).append(",\"turn\":").append(stretch.turn.toFloat())
            .append(",\"lift\":[0,").append(lift.toFloat()).append("],\"drop\":[0,").append(drop.toFloat())
            .append("],\"label\":\"").append(label.jsonEscape()).append('"')
        if (isSelected) {
            val halo = post("miniature-halo $palette $line ${picture.elevation}") { haloBitmap(line, picture.elevation) }
            json.append(",\"halo\":\"").append(halo.jsonEscape()).append('"')
        }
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

    private fun picture(vehicle: Vehicle, view: MiniatureView, side: Double): MiniaturePicture? {
        val before = shown[vehicle.id]
        val light = if (isDark) StageLight.NIGHT else StageLight.DAY
        val wanted = view.picture(before?.model ?: VehicleModel.of(vehicle), light, side, density.toDouble(), before)
        if (wanted == before) return before
        // En attendant la bonne image, il garde celle qu'il montre
        val image = store.image(wanted, before?.let(view::gap)) ?: return before
        post(wanted.name) { image }
        shown[vehicle.id] = wanted
        return wanted
    }

    private fun post(name: String, image: () -> Bitmap): String {
        if (posted.add(name)) style.addImage(name, image())
        return name
    }

    private val MiniaturePicture.name get() = "$PICTURE${model.key} $direction $elevation $pixels"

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

    /** Un cercle posé sur la chaussée, vu de [elevation] degrés de haut comme le véhicule, à la couleur de la ligne. */
    private fun haloBitmap(line: String, elevation: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(HALO_PIXELS, HALO_PIXELS, Bitmap.Config.ARGB_8888)
        val halfWidth = MapMiniature.HALO.toFloat() / 2 * HALO_PIXELS
        val halfHeight = halfWidth * sin(elevation * PI / 180).toFloat()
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
