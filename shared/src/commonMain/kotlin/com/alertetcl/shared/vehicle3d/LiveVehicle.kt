package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.design.VehicleDrawing
import kotlin.math.exp

/**
 * Le véhicule en 3D d'une fiche : il prend la place exacte de son dessin, salue, puis tourne sous le doigt et réagit quand on
 * le touche. L'écran demande à chaque instant l'image à peindre ([frame]).
 *
 * @param line le numéro écrit sur sa girouette, suivi de la destination.
 * @param isStill « Réduire les animations » : rien ne bouge sans le doigt.
 */
class LiveVehicle(model: Model3D, line: String, destination: String?, private val isStill: Boolean) {
    private val vehicle = Vehicle3D(model)
    private val entry = model.vehicle
    private val sign = LedSign(line, destination)
    private val actor = Actor(floats = entry.floats)
    private var last: Double? = null
    private var time = 0.0
    private var quiet = 0.0
    private var touches = 0

    /** De combien on l'a tourné, en degrés, et sa vitesse quand le doigt l'a lancé. */
    private var turn = 0.0
    private var spin = 0.0

    /** Les triangles de sa bouche ; ses sommets sont dans [Frame.mouth]. */
    val mouthIndices: ByteArray get() = vehicle.mouthIndices

    init {
        if (!isStill) actor.play(Gesture.GREET, fade = 0.35)
    }

    /** On le touche : il réagit, chaque fois autrement. */
    fun touch() {
        if (isStill) return
        actor.play(REACTIONS[touches++ % REACTIONS.size], fade = 0.2)
        quiet = 0.0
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

    /** L'image de l'instant [now], en secondes, sur [width] × [height] points d'écran. */
    fun frame(now: Double, light: StageLight, width: Int, height: Int): Frame {
        // Après une pause, il reprend où il en était au lieu de sauter
        val elapsed = minOf(now - (last ?: now), LONGEST_STEP)
        last = now
        if (!isStill) advance(elapsed)
        vehicle.display = if (isStill) sign.whole else sign.at(time, vehicle.displayColumns)
        val lighting = if (light == StageLight.DAY) BY_DAY else AT_NIGHT
        return vehicle.frame(actor.pose(), camera(width.toDouble(), height.toDouble()), lighting, width, height)
    }

    internal fun camera(width: Double, height: Double) = entry.drawnCamera(turn, width, height, tall = VehicleDrawing.LIVE_HEIGHT)

    private fun advance(dt: Double) {
        time += dt
        turn += spin * dt
        spin *= exp(-FRICTION * dt)
        actor.advance(dt)
        if (actor.isOver) actor.play(Gesture.IDLE, fade = 0.22)
        if (actor.gesture != Gesture.IDLE) return
        quiet += dt
        if (quiet > WINK_AFTER) {
            quiet = 0.0
            actor.react(Gesture.WINK, Side.BOTH[touches % 2])
        }
    }

    private companion object {
        const val LONGEST_STEP = 0.1

        /** Au bout de ce temps sans rien, en secondes, il fait un clin d'œil. */
        const val WINK_AFTER = 6.0
        const val DEGREES_PER_SCREEN = 220.0

        /** Lancé, il perd les deux tiers de sa vitesse en un tiers de seconde. */
        const val FRICTION = 3.2
        val REACTIONS = listOf(Gesture.LAUGH, Gesture.JOY, Gesture.WINK, Gesture.SURPRISE, Gesture.DANCE, Gesture.GREET)

        /** La lumière des dessins, sur le fond de l'interface. */
        val BY_DAY = Lighting(night = 0.0, shadow = 0.6, edge = 0.30, ground = Vec3(0.10, 0.105, 0.115))
        val AT_NIGHT = Lighting(night = 0.66, shadow = 0.8, edge = 0.0, ground = Vec3.ZERO)
    }
}
