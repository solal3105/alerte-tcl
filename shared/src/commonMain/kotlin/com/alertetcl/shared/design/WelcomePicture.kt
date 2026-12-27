package com.alertetcl.shared.design

import com.alertetcl.shared.vehicle3d.RADIANS
import kotlin.math.cos
import kotlin.math.sin

/**
 * Une image que l'accueil pose par son point d'appui, au sol sous le milieu de ce qu'elle montre : large de [width] sur
 * [height], elle a ce point en ([baseX], [baseY]) depuis son coin en haut à gauche. Longueurs en unités ([VehicleDrawing]).
 */
data class PictureFrame(val width: Double, val height: Double, val baseX: Double, val baseY: Double)

/**
 * Les images des véhicules pendant l'accueil : le film du tram qui sort de l'icône, ou le dessin d'un véhicule.
 *
 * @param body la place du véhicule au repos, autour de son point d'appui.
 * @param pin où se plante le repère de position ([WelcomePin]), depuis le point d'appui : à côté de son nez.
 */
enum class WelcomePicture(val frame: PictureFrame, internal val body: Body, internal val pin: Spot, private val view: View) {
    /** [Film.WELCOME], à 400 pixels par unité ; sa place est mesurée sur ses images. */
    FILM(
        PictureFrame(2.88, 2.88, baseX = 1.514, baseY = 2.645),
        Body(halfWidth = 1.016, height = 2.045), Spot(1.56, -0.14), View(azimuth = 26.0, elevation = 7.0)
    ),
    DRAWING(
        with(VehicleDrawing) { PictureFrame(WIDTH, HEIGHT, baseX = WIDTH / 2, baseY = HEIGHT - GROUND) },
        Body(halfWidth = 1.435, height = 1.80), Spot(1.74, -0.17), View(azimuth = 38.0, elevation = 13.0)
    );

    internal class Body(val halfWidth: Double, val height: Double)

    internal class Spot(val x: Double, val y: Double)

    /** D'où l'on voit le véhicule : tourné vers la droite de [azimuth] degrés, de [elevation] degrés au-dessus. */
    internal class View(val azimuth: Double, val elevation: Double)

    /** Où est l'image d'un véhicule qui a roulé de [way] unités vers l'avant : plus près de nous, plus à droite et plus grande. */
    internal fun driven(way: Double): PicturePose = with(view) {
        val nearer = way * cos(azimuth * RADIANS)
        val size = DISTANCE / (DISTANCE - nearer * cos(elevation * RADIANS))
        PicturePose(x = way * sin(azimuth * RADIANS) * size, y = nearer * sin(elevation * RADIANS) * size, size = size)
    }

    /** De quelle distance il faut l'amener pour qu'il entre par le bord d'un écran de [halfScreen] unités de demi-largeur. */
    internal fun wayIn(halfScreen: Double): Double = with(view) {
        DISTANCE * (halfScreen + frame.width - frame.baseX) / (DISTANCE * sin(azimuth * RADIANS) - halfScreen * cos(azimuth * RADIANS) * cos(elevation * RADIANS))
    }

    private companion object {
        /** De quelle distance on le voit : de plus près, il grandirait davantage en s'approchant. */
        const val DISTANCE = 26.0
    }
}

/** Le repère de position de l'accueil : son image, et son ombre, un ovale au sol. */
object WelcomePin {
    val PICTURE = PictureFrame(0.6044, 0.9244, baseX = 0.3022, baseY = 0.8933)
    val SHADOW = PictureFrame(0.64, 0.14, baseX = 0.32, baseY = 0.07)

    /** L'opacité de l'ombre au centre, à mi-chemin et au bord. */
    val SHADOW_OPACITIES: List<Double> = listOf(0.50, 0.18, 0.0)
}
