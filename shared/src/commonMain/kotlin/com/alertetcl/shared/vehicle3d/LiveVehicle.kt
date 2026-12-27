package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.design.VehicleDrawing
import kotlin.math.abs
import kotlin.math.exp

/**
 * Le véhicule en 3D d'une fiche : il prend la place exacte de son dessin, salue, puis tourne sous le doigt et réagit quand on
 * le touche. L'écran demande à chaque instant l'image à peindre ([frame]).
 *
 * @param line le numéro écrit sur sa girouette, suivi de la destination.
 * @param isStill « Réduire les animations » : rien ne bouge sans le doigt.
 */
class LiveVehicle(model: Model3D, line: String, destination: String?, isStill: Boolean) : Performer(model, isStill, isClose = true) {
    private val entry = model.vehicle
    private val sign = LedSign(line, destination)

    /** Depuis combien de temps sa girouette montre la destination, en secondes. */
    private var signed = 0.0

    /** De combien on l'a tourné, en degrés, et sa vitesse quand le doigt l'a lancé. */
    private var turn = 0.0
    private var spin = 0.0

    override fun touch() {
        super.touch()
        signed = 0.0
    }

    /** Le doigt glisse sur le côté, de [share] fois la largeur de l'écran. */
    fun drag(share: Double) {
        turn -= share * DEGREES_PER_SCREEN
        spin = 0.0
    }

    /** Le doigt le lâche ; il glissait à [speed] largeurs d'écran par seconde. */
    fun letGo(speed: Double) {
        if (!isStill) spin = -speed * DEGREES_PER_SCREEN
    }

    /** L'image de l'instant [now], en secondes, sur [width] × [height] points d'écran ; `null` si elle n'a pas changé. */
    fun frame(now: Double, light: StageLight, width: Int, height: Int): Frame? {
        val elapsed = step(now)
        signed += elapsed
        turn += spin * elapsed
        spin = if (abs(spin) < STOPPED) 0.0 else spin * exp(-FRICTION * elapsed)
        vehicle.display = if (isStill) sign.whole else sign.at(signed, vehicle.displayColumns)
        return next(elapsed, View(turn, vehicle.display, light, width, height)) { pose ->
            vehicle.frame(pose, camera(width.toDouble(), height.toDouble()), if (light == StageLight.DAY) BY_DAY else AT_NIGHT, width, height)
        }
    }

    internal fun camera(width: Double, height: Double) = entry.drawnCamera(turn, width, height, tall = VehicleDrawing.LIVE_HEIGHT)

    /** Ce qu'on voit de lui, en dehors de ses gestes. */
    private data class View(val turn: Double, val sign: List<Int>, val light: StageLight, val width: Int, val height: Int)

    private companion object {
        const val DEGREES_PER_SCREEN = 220.0

        /** Lancé, il perd les deux tiers de sa vitesse en un tiers de seconde, puis s'arrête, en degrés par seconde. */
        const val FRICTION = 3.2
        const val STOPPED = 0.5

        /** La lumière des dessins, sur le fond de l'interface. */
        val BY_DAY = Lighting(night = 0.0, shadow = 0.6, edge = 0.30, ground = Vec3(0.10, 0.105, 0.115))
        val AT_NIGHT = Lighting(night = 0.66, shadow = 0.8, edge = 0.0, ground = Vec3.ZERO)
    }
}
