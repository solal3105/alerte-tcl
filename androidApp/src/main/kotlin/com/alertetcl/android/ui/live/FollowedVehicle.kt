package com.alertetcl.android.ui.live

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import com.alertetcl.android.ui.vehicle3d.VehicleStage
import com.alertetcl.shared.design.AppColors
import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.design.MiniatureView
import com.alertetcl.shared.geo.StreetRide
import com.alertetcl.shared.models.LineColors
import com.alertetcl.shared.models.LinePalette
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.util.easeOutQuad
import com.alertetcl.shared.vehicle3d.LiveMiniature
import com.alertetcl.shared.vehicle3d.StageLight
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource

// Le véhicule qu'on suit sur la carte Transport, au-dessus des autres : dès que sa miniature en 3D est prête ([MapMiniature]), elle
// prend la place de son marqueur, posée dans un cercle à la couleur de sa ligne, dont le numéro est à ses pieds. S'il ne dit pas vers où
// il va, il garde son marqueur. Parité iOS VehicleAnnotationView, règles dans DESIGN.md (« Sur la carte »).

internal const val FOLLOWED_LAYER = "followed-layer"
private const val FOLLOWED_LABEL_LAYER = "followed-label-layer"
private const val FOLLOWED_SRC = "followed-src"

private const val LABEL_RING_DP = 1.5f

/** Le temps que met sa miniature à arriver, puis à s'effacer quand on ne le suit plus, en secondes. */
private const val ARRIVAL = 0.35
private const val DEPARTURE = 0.2

/**
 * À rappeler ([show]) à chaque image où la carte ou lui bougent ; à fermer avant que la carte change de [style].
 *
 * @param isStill « Réduire les animations » : il ne fait que suivre la carte.
 * @param onPainted sa miniature vient d'être peinte, ou change de taille : le rappeler, même si rien ne bouge.
 */
internal class FollowedVehicle(
    private val style: Style, private val map: MapLibreMap, private val light: StageLight, private val density: Float,
    private val isStill: () -> Boolean, private val onPainted: () -> Unit
) {
    private val source = GeoJsonSource(FOLLOWED_SRC, EMPTY_FEATURE_COLLECTION)
    private val interfaceThread = Handler(Looper.getMainLooper())
    private val labels = HashSet<String>()
    private var followed: Miniature? = null

    /** Celle du véhicule qu'on ne suit plus, le temps qu'elle s'efface. */
    private var leaving: Miniature? = null
    private var shown = ""

    init {
        style.addSource(source)
        // Elle grandit avec le zoom et en venant vers nous, quel que soit le nombre de points de son image
        val size = Expression.interpolate(Expression.linear(), Expression.zoom(), *(-2..5).map { MapStyle.ZOOM_STREETS + it * 0.5 }.map { zoom ->
            val side = Expression.product(Expression.literal(MapMiniature.side(zoom) * density), Expression.toNumber(Expression.get("nearness")))
            Expression.stop(zoom, Expression.division(side, Expression.toNumber(Expression.get("pixels"))))
        }.toTypedArray())
        fun layer(id: String, image: String) = SymbolLayer(id, FOLLOWED_SRC).withProperties(
            PropertyFactory.iconImage(Expression.get(image)), PropertyFactory.iconOpacity(Expression.toNumber(Expression.get("opacity"))),
            PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true)
        )
        style.addLayer(layer(FOLLOWED_LAYER, "picture").withProperties(PropertyFactory.iconSize(size), PropertyFactory.iconOffset(Expression.get("lift"))))
        style.addLayer(layer(FOLLOWED_LABEL_LAYER, "label").withProperties(
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_TOP), PropertyFactory.iconOffset(Expression.get("drop"))
        ))
    }

    /** Le véhicule dont la miniature est à l'écran : il n'a plus besoin de son marqueur, qui ne s'en va qu'une fois caché derrière elle. */
    var withoutMarker: String? = null
        private set

    /**
     * Montre [vehicle] là où il est, en [place], à l'instant [now] ; `null` si on n'en suit aucun.
     *
     * @return vrai tant que sa miniature arrive ou s'efface : elle change alors même si rien ne bouge.
     */
    fun show(vehicle: Vehicle?, place: StreetRide.Place?, now: Double): Boolean {
        val subject = vehicle?.takeIf { place != null && place.bearing != 0.0 }
        // Un véhicule qui change de ligne change aussi de girouette et de couleur
        if (subject?.id != followed?.id || subject?.lineName != followed?.line) {
            leaving?.close()
            leaving = followed?.also { it.leave(now) }
            followed = subject?.let { Miniature(it.id, VehicleModel.of(it), it.lineName) }
        }
        if (leaving?.hasLeft(now) == true) {
            leaving?.close()
            leaving = null
        }
        if (place != null) followed?.look(place, Viewpoint(map))
        val features = listOfNotNull(leaving, followed).mapNotNull { it.feature(now) }.joinToString(",", "{\"type\":\"FeatureCollection\",\"features\":[", "]}")
        if (features != shown) source.setGeoJson(features)
        shown = features
        withoutMarker = followed?.takeIf { it.isOpaque(now) }?.id
        return leaving != null || followed?.isArriving(now) == true
    }

    /** On le touche : il réagit. */
    fun touch() {
        followed?.touch()
    }

    /** L'application est à l'écran, ou non. */
    fun setRunning(isRunning: Boolean) {
        followed?.setRunning(isRunning)
    }

    fun close() {
        leaving?.close()
        followed?.close()
    }

    /** La miniature d'un véhicule : une scène à elle la peint, la carte en montre la dernière image. */
    private inner class Miniature(val id: String, model: VehicleModel, val line: String) {
        /** De combien la chaussée est aplatie sous lui ; lu et changé sur le fil de sa scène. */
        private var flatness = 0.0

        // Chaque image passe par la carte : moitié moins souvent que sur la fiche
        private val stage = VehicleStage(
            surface = null, MapMiniature.file(model), imagesPerSecond = 30, { LiveMiniature(it, line, isStill()) }
        ) { vehicle, renderer, _, now ->
            vehicle.frame(now)?.let { frame ->
                val image = renderer.picture(frame) { drawRing(it, frame.width.toFloat()) }
                interfaceThread.post { receive(image) }
            }
        }.also { it.setRunning(true) }

        /** Les noms de ses images sur la carte, une par taille ; la dernière reçue. */
        private val pictures = HashSet<String>()
        private var picture = ""
        private var pixels = 0
        private var place: StreetRide.Place? = null
        private var view: MiniatureView? = null
        private var side = 0.0
        private var startedAt: Double? = null
        private var leftAt: Double? = null
        private var isClosed = false

        private val isPainted: Boolean get() = pixels > 0

        fun isArriving(now: Double): Boolean = isPainted && now - (startedAt ?: now) < ARRIVAL

        fun isOpaque(now: Double): Boolean = now - (startedAt ?: now) >= ARRIVAL / 2

        fun leave(now: Double) {
            leftAt = now
            stage.close()
        }

        fun hasLeft(now: Double): Boolean = !isPainted || now - (leftAt ?: now) >= DEPARTURE

        fun touch() = stage.act { it.touch() }

        fun setRunning(isRunning: Boolean) = stage.setRunning(isRunning)

        fun close() {
            if (leftAt == null) stage.close()
            isClosed = true
            if (style.isFullyLoaded) pictures.forEach(style::removeImage)
        }

        /** Comment la carte le montre à partir de maintenant. */
        fun look(place: StreetRide.Place, viewpoint: Viewpoint) {
            val view = viewpoint.view(place.position, place.bearing)
            this.place = place
            this.view = view
            side = viewpoint.side
            val pixels = MapMiniature.pixels(side * view.size, density.toDouble())
            val now = VehicleStage.now()
            stage.act {
                flatness = view.flatness
                it.look(view, light, pixels, now, glide = 0.0)
            }
        }

        private fun receive(image: Bitmap) {
            if (isClosed || leftAt != null || !style.isFullyLoaded) return
            // Un nom par taille : l'image et la taille où la montrer changent ainsi ensemble
            val name = "miniature $id $line ${image.width}"
            style.addImage(name, image)
            pictures += name
            if (name == picture) return
            picture = name
            pixels = image.width
            onPainted()
        }

        /** Ce que la carte en montre à l'instant [now] ; rien tant que sa première image n'est pas prête. */
        fun feature(now: Double): String? {
            val place = place
            val view = view
            if (!isPainted || place == null || view == null) return null
            val arrival = ((now - (startedAt ?: now.also { startedAt = it })) / ARRIVAL).coerceIn(0.0, 1.0)
            val opacity = minOf(1.0, 2 * arrival, 1 - (now - (leftAt ?: now)) / DEPARTURE)
            // MapLibre fait déjà la moitié du chemin : au loin, ses images rapetissent deux fois moins que le sol
            val shrunk = (1 + view.size) / 2
            val nearness = view.size / shrunk * (0.6 + 0.4 * easeOutQuad(arrival))
            val lift = (0.5 - MapMiniature.GROUND) * pixels / density
            val drop = (view.foot * side + MapMiniature.LABEL_GAP) / shrunk - LABEL_RING_DP
            return buildString {
                append("{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[")
                append(place.position.longitude).append(',').append(place.position.latitude)
                append("]},\"properties\":{\"id\":\"").append(id.jsonEscape())
                append("\",\"picture\":\"").append(picture.jsonEscape()).append("\",\"pixels\":").append(pixels)
                append(",\"nearness\":").append(nearness.toFloat()).append(",\"opacity\":").append(opacity.toFloat())
                append(",\"lift\":[0,").append(lift.toFloat()).append("],\"drop\":[0,").append(drop.toFloat())
                append("],\"label\":\"").append(label(line).jsonEscape()).append("\"}}")
            }
        }

        /** Un cercle à la couleur de sa ligne, posé sur la chaussée sous une image de [side] points de côté. */
        private fun drawRing(canvas: Canvas, side: Float) {
            val halfWidth = MapMiniature.HALO.toFloat() / 2 * side
            val halfHeight = halfWidth * flatness.toFloat()
            val middle = side * MapMiniature.GROUND.toFloat()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = parseAndroidColor(LineColors.routeStrokeHex(line)) }
            fun oval() = canvas.drawOval(side / 2 - halfWidth, middle - halfHeight, side / 2 + halfWidth, middle + halfHeight, paint)
            paint.alpha = 56
            oval()
            paint.alpha = 255
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = side / 50
            oval()
        }
    }

    /** Le numéro de la [line] dans sa capsule, détachée de la carte par un liseré : le nom de son image. */
    private fun label(line: String): String {
        val name = "miniature-numero ${LinePalette.version.value} $line"
        if (!labels.add(name)) return name
        val ring = LABEL_RING_DP * density
        val width = vehicleLabelWidth(line, density) + 2 * ring
        val height = VEHICLE_LABEL_HEIGHT_DP * density + 2 * ring
        val bitmap = Bitmap.createBitmap(width.toInt(), height.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawRoundRect(0f, 0f, width, height, height / 2, height / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor(AppColors.mapChrome.hex(light == StageLight.NIGHT))
        })
        drawVehicleLabel(canvas, line, width / 2, ring, density)
        style.addImage(name, bitmap)
        return name
    }
}
