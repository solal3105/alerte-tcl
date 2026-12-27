package com.alertetcl.shared.design

import com.alertetcl.shared.models.IntroEnding
import com.alertetcl.shared.models.IntroStep
import com.alertetcl.shared.vehicle3d.mix
import kotlin.math.PI

/**
 * La place des véhicules pendant l'accueil, en points : sur un écran de [width] sur [height], ce qui est libre entre [top] et
 * [bottom]. [mapCenter] est la hauteur où la carte qui attend dessous met notre position.
 */
data class StageArea(val width: Double, val height: Double, val top: Double, val bottom: Double, val mapCenter: Double)

/** Où se pose une image : son point d'appui sur l'écran, et combien de points y mesure une unité. */
data class Placement(val x: Double, val y: Double, val scale: Double)

/** Ce que montre la scène de l'accueil : une étape, la place qu'elle laisse aux véhicules, et comment l'accueil finit. */
data class StageShot(val step: IntroStep, val area: StageArea, val ending: IntroEnding? = null) {
    val hasPin: Boolean get() = step == IntroStep.POSITION

    /** Un véhicule tient en entier dans la place libre, et le repère de position avec lui ; à la fin, il suit le repère. */
    fun vehicle(picture: WelcomePicture): Placement {
        val framed = framing(picture)
        if (ending != IntroEnding.LOCATED) return framed
        val pin = beside(framed, picture)
        return framed.copy(x = framed.x + area.width / 2 - pin.x, y = framed.y + area.mapCenter - pin.y)
    }

    /** Le repère de position, à côté du véhicule ; à la fin, là où la carte s'ouvre. */
    fun pin(picture: WelcomePicture): Placement = beside(vehicle(picture), picture)

    /** La hauteur de la pointe du secteur bleu, une fois le décor ouvert : elle reste derrière le véhicule. */
    val tipY: Double get() = mix(area.top, area.bottom, 0.62)

    private fun beside(vehicle: Placement, picture: WelcomePicture) =
        vehicle.copy(x = vehicle.x + picture.pin.x * vehicle.scale, y = vehicle.y + picture.pin.y * vehicle.scale)

    private fun framing(picture: WelcomePicture): Placement = with(picture.body) {
        val right = if (hasPin) picture.pin.x + PIN_HALF_WIDTH else halfWidth
        val scale = minOf((area.width - 2 * MARGIN) / (halfWidth + right), 0.92 * (area.bottom - area.top) / height, largest)
        Placement(x = area.width / 2 - (right - halfWidth) / 2 * scale, y = mix(area.top, area.bottom, 0.54) + height / 2 * scale, scale)
    }

    private val largest: Double get() = when (step) {
        IntroStep.WELCOME, IntroStep.NEWS -> 180.0
        IntroStep.LINES -> 110.0
        IntroStep.POSITION -> 150.0
    }

    private companion object {
        const val MARGIN = 22.0
        const val PIN_HALF_WIDTH = 0.27
    }
}

/** Le rythme de la scène, le même sur les deux plateformes. Durées en secondes. */
object WelcomeStage {
    /** L'icône reste fermée le temps que le tram se réveille et prenne son élan, puis elle s'ouvre en [OPENS_IN]. */
    const val OPENS_AFTER = 0.86
    const val OPENS_IN = 0.92

    /** Un téléphone qui ne lit pas le film passe à la suite au bout de ce temps, avec son image fixe. */
    const val WAITS_FOR_FILM = 3.0

    /** Un véhicule que l'on remplace avant qu'il soit arrivé s'efface en ce temps. */
    const val FADES_IN = 0.2

    /** À la fin, la carte commence à se découvrir ce temps après le dernier choix, puis elle prend tout l'écran en [MAP_OPENS_IN]. */
    const val MAP_OPENS_AFTER = 0.70
    const val MAP_OPENS_IN = 0.50

    /** Vers leur nouvelle place, les images vont comme au bout d'un ressort sans rebond : sa raideur, et sa durée comme la compte iOS. */
    const val SPRING_STIFFNESS = 6.2 * 6.2
    const val SPRING_DURATION = 2 * PI / 6.2
}
