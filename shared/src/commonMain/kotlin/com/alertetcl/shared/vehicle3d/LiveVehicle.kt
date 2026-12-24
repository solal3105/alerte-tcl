package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.design.VehicleDrawing
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min

/**
 * Le véhicule d'une fiche, en 3D : il prend la place exacte de son dessin, salue, puis tourne sous le doigt et réagit
 * quand on le touche. L'écran lui donne le temps qui passe et les gestes du doigt, et dessine ce que rend [frame].
 *
 * @param line le numéro écrit sur sa girouette, suivi de la [destination].
 * @param isStill « Réduire les animations » : rien ne bouge sans le doigt.
 */
class LiveVehicle(model: Model3D, line: String, destination: String?, private val isStill: Boolean) {
    private val entry = model.vehicle
    private val vehicle = Vehicle3D(model)
    private val sign = LedSign(line, destination)
    private val actor = Actor(floats = entry.floats)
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

    fun advance(dt: Double) {
        if (isStill) return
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

    /** L'image du moment, sur [width] × [height] points d'écran : une vue haute de [VehicleDrawing.LIVE_HEIGHT] unités. */
    fun frame(light: StageLight, width: Int, height: Int): Frame {
        vehicle.display = if (isStill) sign.whole else sign.at(time, vehicle.displayColumns)
        // De trois quarts, il est cadré comme sur son dessin ; plus on le tourne, plus c'est son milieu qu'on regarde
        val asDrawn = (1 + cos(turn * RADIANS)) / 2
        val (aim, slideX, slideY) = entry.drawing
        val unit = height / VehicleDrawing.LIVE_HEIGHT
        val camera = Camera3D(
            azimuth = THREE_QUARTERS + turn, elevation = 13.0, distance = DISTANCE,
            target = Vec3(0.0, mix(entry.middle, aim, asDrawn), 0.70), focal = 36 * DISTANCE * unit / min(width, height),
            slideX = slideX * asDrawn, slideY = slideY * asDrawn + (VehicleDrawing.LIVE_HEIGHT - VehicleDrawing.HEIGHT) / 2
        )
        return vehicle.frame(actor.pose(), camera, light, width, height)
    }

    private companion object {
        const val THREE_QUARTERS = -38.0
        const val DISTANCE = 26.0
        const val DEGREES_PER_SCREEN = 220.0

        /** Lancé, il perd les deux tiers de sa vitesse en un tiers de seconde. */
        const val FRICTION = 3.2

        /** Au bout de ce temps sans rien, en secondes, il fait un clin d'œil. */
        const val WINK_AFTER = 6.0
        val REACTIONS = listOf(Gesture.LAUGH, Gesture.JOY, Gesture.WINK, Gesture.SURPRISE, Gesture.DANCE, Gesture.GREET)
    }
}
