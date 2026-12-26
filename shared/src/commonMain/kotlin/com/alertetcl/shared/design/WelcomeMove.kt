package com.alertetcl.shared.design

import com.alertetcl.shared.vehicle3d.RADIANS
import com.alertetcl.shared.vehicle3d.hop
import com.alertetcl.shared.vehicle3d.keys
import com.alertetcl.shared.vehicle3d.smooth
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * La posture d'une image à un instant : de combien elle a glissé vers la droite et vers le bas, en unités, sa taille, puis
 * son étirement et sa bascule autour de son point d'appui ([tilt], en degrés, dans le sens d'une montre), et son opacité.
 */
data class PicturePose(
    val x: Double = 0.0, val y: Double = 0.0, private val size: Double = 1.0, private val stretch: Double = 0.0, val tilt: Double = 0.0, val alpha: Double = 1.0,
) {
    /** Étirée vers le haut, elle s'affine d'autant. */
    val scaleX: Double get() = size / sqrt(1 + stretch)
    val scaleY: Double get() = size * (1 + stretch)

    /** Celle de l'ombre du repère de position, qui reste au sol : plus il est haut, plus elle est large et pâle. */
    val shadow: PicturePose get() = PicturePose(size = size * (1 - 1.9 * y), alpha = 1 / (1 - 5 * y))
}

/**
 * Un mouvement d'une image pendant l'accueil ; [at] donne sa posture un certain temps après son début, en secondes. Il s'ajoute
 * à la place de l'image ([StageShot]).
 */
class WelcomeMove internal constructor(val duration: Double, private val pose: (Double) -> PicturePose) {
    fun at(time: Double): PicturePose = pose(time.coerceIn(0.0, duration))

    companion object {
        /** Au bout de ce temps, un véhicule qui s'en va n'est plus à l'écran. */
        const val GONE_AFTER = 1.35

        /** Il arrive par la gauche, freine, et plonge du nez. */
        fun arrival(shot: StageShot): WelcomeMove {
            val picture = WelcomePicture.DRAWING
            val start = BRAKES_AT - (picture.wayIn(shot.area.width / 2 / shot.vehicle(picture).scale) - BRAKING) / SPEED
            return WelcomeMove(duration = 2.0 - start) { elapsed ->
                val t = start + elapsed
                val left = if (t < BRAKES_AT) BRAKING + SPEED * (BRAKES_AT - t) else BRAKING * (1 - ((t - BRAKES_AT) / 0.42).coerceAtMost(1.0)).pow(2)
                picture.driven(-left).leaning(
                    tilt = keys(t, 0.95, 0.0, 1.18, 2.6, 1.40, 2.8, 1.60, -1.2, 1.80, 0.5, 2.0, 0.0),
                    stretch = keys(t, 0.95, 0.0, 1.25, -0.05, 1.42, -0.06, 1.60, 0.035, 1.80, -0.01, 2.0, 0.0)
                )
            }
        }

        /** Il se tasse, lève le nez et file. */
        fun departure(picture: WelcomePicture) = WelcomeMove(GONE_AFTER) { t ->
            picture.driven(7 * maxOf(0.0, t - 0.10).pow(2)).leaning(
                tilt = keys(t, 0.0, 0.0, 0.10, 0.8, 0.30, -2.2, 0.70, -1.4, 1.20, -1.2),
                stretch = keys(t, 0.0, 0.0, 0.10, -0.06, 0.26, 0.025, 0.45, 0.0)
            )
        }

        /** Il s'écrase, s'étire et se dandine : il est content. */
        val JOY = WelcomeMove(1.05) { t ->
            PicturePose().leaning(
                tilt = keys(t, 0.16, 0.0, 0.34, -2.4, 0.60, 2.0, 0.85, -0.8, 1.05, 0.0),
                stretch = keys(t, 0.0, 0.0, 0.16, -0.12, 0.34, 0.13, 0.52, -0.07, 0.70, 0.04, 0.88, -0.015, 1.05, 0.0)
            )
        }

        /** Le repère de position tombe du ciel, au-dessus de l'écran, et rebondit. */
        fun pinFall(shot: StageShot, picture: WelcomePicture): WelcomeMove {
            val sky = shot.pin(picture).let { it.y / it.scale } + 0.1
            return WelcomeMove(PIN_LANDS + LANDING) { t -> pinLanding(t, PIN_LANDS, height = sky * (1 - ((t - PIN_LANDS + FALL).coerceIn(0.0, FALL) / FALL).pow(2))) }
        }

        /** Puis il bondit de temps en temps, tant qu'on n'a pas répondu ; ce mouvement recommence. */
        val PIN_WAITS = WelcomeMove(5.0) { t ->
            pinLanding(t, 4.0, height = hop(t, 3.2, 4.0, 0.46), stretch = keys(t, 3.08, 0.0, 3.18, -0.22, 3.28, 0.16, 3.52, 0.0))
        }

        /** On a donné sa position : il bondit, puis s'enfonce à l'instant où la carte s'ouvre à cet endroit. */
        val PIN_SINKS = WelcomeStage.MAP_OPENS_AFTER.let { sinks ->
            WelcomeMove(sinks + 0.14) { t ->
                PicturePose(
                    y = -hop(t, 0.10, sinks, 0.75), size = maxOf(1 - smooth((t - sinks) / 0.14), NEARLY_GONE),
                    stretch = keys(t, 0.0, 0.0, 0.09, -0.20, 0.18, 0.18, 0.42, 0.0, 0.66, 0.14, 0.76, -0.45)
                )
            }
        }

        /** On ne l'a pas donnée : il rétrécit et disparaît. */
        val PIN_LEAVES = WelcomeMove(0.25) { t -> PicturePose(size = maxOf(1 - smooth(t / 0.25), NEARLY_GONE)) }

        // Un véhicule qui arrive freine à cet instant, à cette distance de sa place, lancé à cette vitesse
        private const val BRAKES_AT = 0.95
        private const val BRAKING = 0.966
        private const val SPEED = 4.6

        /** Le repère touche le sol à cet instant, après [FALL] secondes de chute, et ne bouge plus [LANDING] secondes après. */
        private const val PIN_LANDS = 0.85
        private const val FALL = 0.60
        private const val LANDING = 0.44

        /** Une image sans aucune taille ne se dessine pas du tout sur certains téléphones. */
        private const val NEARLY_GONE = 0.001

        /** Il touche le sol à l'instant [lands], s'écrase et rebondit un peu. */
        private fun pinLanding(t: Double, lands: Double, height: Double, stretch: Double = 0.0) = (t - lands).let { after ->
            PicturePose(
                y = -height - hop(after, 0.0, LANDING, 0.13),
                stretch = stretch + keys(after, -0.48, 0.0, -0.08, 0.06, 0.04, -0.18, 0.16, 0.08, 0.30, -0.04, LANDING, 0.0)
            )
        }

        /** Un véhicule bascule autour de ses roues avant ou arrière : les autres quittent le sol. */
        private fun PicturePose.leaning(tilt: Double, stretch: Double) = copy(y = y - 0.9 * sin(abs(tilt) * RADIANS), tilt = tilt, stretch = stretch)
    }
}

/** Le visage d'un véhicule dessiné pendant l'accueil, peint une fois pour toutes ; la scène passe de l'un à l'autre. Durées en secondes. */
enum class WelcomeFace {
    CALM, BLINKING, HAPPY;

    companion object {
        /** Il cligne à ces instants, pendant [BLINK], et recommence au bout de [PERIOD]. */
        const val PERIOD = 6.8
        const val BLINK = 0.13
        val BLINKS: List<Double> = listOf(0.9, 2.05, 3.5, 5.35, 5.62)

        /** Il reste content ce temps-là. */
        const val JOY = 1.5
    }
}
