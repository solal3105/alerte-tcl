package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.models.Intro
import com.alertetcl.shared.models.IntroStep
import kotlin.concurrent.Volatile
import kotlin.math.exp
import kotlin.math.ln

/** La place d'un véhicule pendant l'accueil, en points : sur un écran de [width] sur [height], ce qui est libre entre [top] et [bottom]. */
data class StageArea(val width: Double, val height: Double, val top: Double, val bottom: Double) {
    /**
     * Les véhicules se dessinent en haut de l'écran, sur toute sa largeur et sur cette hauteur. Quand ils s'en vont, la carte du
     * bas ne cache plus leurs roues, et plus l'écran est large, plus elles descendent avant d'en sortir.
     */
    val canvasHeight: Double get() = minOf(0.6 * height + 0.35 * width, height)
}

/**
 * La scène de l'accueil ([Intro]) : son décor et son appareil photo, communs à tous ses véhicules. L'interface la change
 * ([open], [show]) et chaque image la lit à son instant, depuis n'importe quel fil. Les instants sont en secondes.
 *
 * @param startsInIcon elle commence dans l'icône de l'application, jusqu'à [open].
 * @param isStill « Réduire les animations » : tout est en place d'emblée.
 */
class WelcomeStage(step: IntroStep, area: StageArea, startsInIcon: Boolean, internal val isStill: Boolean) {
    /** Où en est la scène, remplacé d'un coup à chaque changement. [opensAt] est l'instant où l'icône s'ouvre ; nul : pas encore. */
    private class State(val step: IntroStep, val area: StageArea, val opensAt: Double?, val travel: Travel)

    @Volatile
    private var state = (if (startsInIcon && !isStill) null else LONG_AGO).let { State(step, area, it, Travel(goal(step, area, it))) }

    internal val step: IntroStep get() = state.step

    /** Le tram de l'icône est à l'écran : elle s'ouvrira [OPENS_AFTER] secondes plus tard. */
    fun open(now: Double) = with(state) {
        if (opensAt != null) return
        val opensAt = now + OPENS_AFTER
        state = State(step, area, opensAt, travel.toward(goal(step, area, opensAt), opensAt))
    }

    /** L'écran montre une autre étape, ou sa place a changé. */
    fun show(step: IntroStep, area: StageArea, now: Double) {
        val before = state
        if (step == before.step && area == before.area) return
        val goal = goal(step, area, before.opensAt)
        val isMoving = before.opensAt != null && !isStill
        state = State(step, area, before.opensAt, if (isMoving) before.travel.toward(goal, maxOf(now, before.opensAt)) else Travel(goal))
    }

    /** De 0, l'icône fermée, à 1, le décor en plein écran. */
    fun opening(now: Double): Double = state.opensAt?.let { smoothstep(it, it + OPENS_IN, now) } ?: 0.0

    /** Le décor à peindre derrière les véhicules. */
    fun backdrop(now: Double): IconBackdrop.Disc = with(state) { IconBackdrop(area.width, area.height).disc(opening(now), travel.at(now)[TIP]) }

    /** Vrai quand le décor ne bouge plus : inutile de le repeindre. */
    fun isSettled(now: Double): Boolean = with(state) { opensAt != null && now > opensAt + OPENS_IN && travel.isOver(now) }

    /** Ce qu'on voit d'un véhicule dont le milieu est à [middle], dans une image large de [width] points. */
    internal fun camera(now: Double, width: Double, middle: Double): Camera3D = with(state) { shot(travel.at(now), width / area.width, middle) }

    /** À quelle distance de sa place un véhicule qui roule entre dans l'image. */
    internal val entryDistance: Double get() = with(state) { (area.width / 2 / framing(step, area).scale + HALF_LENGTH) / SIDEWAYS }

    companion object {
        /** L'icône reste fermée le temps que le tram se réveille et prenne son élan. */
        const val OPENS_AFTER = 0.86
        private const val OPENS_IN = 0.92

        /** De combien un véhicule qui avance d'une unité glisse sur le côté de l'image. */
        private const val SIDEWAYS = 0.5

        /** Tous les véhicules sont à la même échelle : la moitié du plus long, et le plus haut. */
        private const val HALF_LENGTH = 1.58
        private const val TALLEST = 1.62
        private const val MARGIN = 22.0

        /** Ce que suit l'appareil photo : un plan, puis la hauteur de la pointe du décor. */
        private fun goal(step: IntroStep, area: StageArea, opensAt: Double?): DoubleArray =
            (if (opensAt == null) inIcon(area) else framing(step, area)).run {
                // La distance et l'échelle avancent en proportion : un zoom paraît régulier
                doubleArrayOf(
                    azimuth, elevation, ln(distance), target.x, target.y, target.z, ln(scale), x, y, roll, fromAzimuth, fromElevation,
                    mix(area.top, area.bottom, 0.62)
                )
            }

        private const val TIP = 12

        private fun shot(n: DoubleArray, pixels: Double, middle: Double) = Camera3D(
            azimuth = n[0], elevation = n[1], distance = exp(n[2]), target = Vec3(n[3], n[4] + middle, n[5]), scale = exp(n[6]) * pixels,
            x = n[7] * pixels, y = n[8] * pixels, roll = n[9], fromAzimuth = n[10], fromElevation = n[11]
        )

        /** Le plan où le tram se superpose à celui de l'icône, mesuré sur elle. */
        private fun inIcon(area: StageArea): Camera3D {
            val icon = IconBackdrop(area.width, area.height)
            return Camera3D(
                azimuth = -8.81, elevation = 0.56, distance = 3.371, target = Vec3(0.0, -0.715, 0.80), scale = 0.36690 * icon.size,
                x = icon.centerX - 0.03238 * icon.size, y = icon.centerY - 0.01008 * icon.size,
                roll = 0.45, fromAzimuth = -30.22, fromElevation = -3.20
            )
        }

        /** Le plan qui montre un véhicule en entier dans la place libre : d'où on le regarde, et sa plus grande échelle. */
        private fun framing(step: IntroStep, area: StageArea): Camera3D {
            val target = Vec3(0.0, 0.0, TALLEST / 2)
            fun camera(scale: Double, x: Double, y: Double) = when (step) {
                IntroStep.WELCOME, IntroStep.NEWS -> Camera3D(-26.0, 7.0, 6.0, target, minOf(scale, 180.0), x, y)
                IntroStep.LINES -> Camera3D(SheetVehicle.THREE_QUARTERS, 13.0, 26.0, target, minOf(scale, 110.0), x, y)
                IntroStep.POSITION -> Camera3D(-24.0, 8.0, 7.5, target, minOf(scale, 150.0), x, y)
            }
            val whole = camera(1.0, 0.0, 0.0)
            val corners = listOf(-0.5, 0.5).flatMap { x ->
                listOf(-HALF_LENGTH, HALF_LENGTH).flatMap { y -> listOf(0.0, TALLEST).map { z -> whole.offset(Vec3(x, y, z)) } }
            }
            val left = corners.minOf { it.first }
            val right = corners.maxOf { it.first }
            val top = corners.minOf { it.second }
            val bottom = corners.maxOf { it.second }
            val center = mix(area.top, area.bottom, 0.54)
            val scale = camera(minOf((area.width - 2 * MARGIN) / (right - left), 2 * (area.bottom - center) / (bottom - top)), 0.0, 0.0).scale
            return camera(scale, area.width / 2 - (left + right) / 2 * scale, center - (top + bottom) / 2 * scale)
        }
    }
}

private const val LONG_AGO = -1e6

/**
 * Des nombres qui rejoignent leur but ensemble, sans à-coup ni rebond, depuis l'instant [since] ; le but peut changer en
 * route ([toward]).
 */
private class Travel private constructor(private val from: DoubleArray, private val speed: DoubleArray, private val goal: DoubleArray, private val since: Double) {
    /** Déjà arrivés. */
    constructor(goal: DoubleArray) : this(goal, DoubleArray(goal.size), goal, LONG_AGO)

    fun toward(goal: DoubleArray, now: Double) = Travel(at(now), speedAt(now), goal, now)

    fun at(now: Double): DoubleArray = each(now) { i, t, left -> goal[i] + (from[i] - goal[i] + push(i) * t) * left }

    fun isOver(now: Double): Boolean = now - since > 2.0

    private fun speedAt(now: Double): DoubleArray = each(now) { i, t, left -> (speed[i] - PULSE * push(i) * t) * left }

    private fun push(i: Int) = speed[i] + PULSE * (from[i] - goal[i])

    private inline fun each(now: Double, value: (i: Int, t: Double, left: Double) -> Double): DoubleArray {
        val t = maxOf(now - since, 0.0)
        val left = exp(-PULSE * t)
        return DoubleArray(goal.size) { value(it, t, left) }
    }

    private companion object {
        /** Au bout d'une demi-seconde, il reste un cinquième du chemin. */
        const val PULSE = 6.2
    }
}
