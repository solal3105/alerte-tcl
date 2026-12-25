package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.design.VehicleDrawing
import kotlin.math.cos

/**
 * Un véhicule en 3D à l'écran : son jeu, sa girouette, et ses réactions quand on le touche. L'écran demande à chaque
 * instant l'image à peindre ([frame]).
 *
 * @param line le numéro écrit sur sa girouette, suivi de la destination.
 * @param isStill « Réduire les animations » : rien ne bouge sans le doigt.
 */
abstract class LiveVehicle internal constructor(model: Model3D, line: String, destination: String?, internal val isStill: Boolean, internal val actor: Actor) {
    internal val entry = model.vehicle
    internal var sign = LedSign(line, destination)
    private val vehicle = Vehicle3D(model)
    private var last: Double? = null
    private var time = 0.0
    private var quiet = 0.0
    private var touches = 0

    /** Les triangles de sa bouche ; ses sommets sont dans [Frame.mouth]. */
    val mouthIndices: ByteArray get() = vehicle.mouthIndices

    /** On le touche : il réagit, chaque fois autrement. */
    fun touch() {
        if (isStill || !isFree) return
        actor.play(REACTIONS[touches++ % REACTIONS.size], fade = 0.2)
        quiet = 0.0
    }

    /** L'image de l'instant [now], en secondes, sur [width] × [height] points d'écran. */
    fun frame(now: Double, light: StageLight, width: Int, height: Int): Frame {
        // Après une pause, il reprend où il en était au lieu de sauter
        val elapsed = minOf(now - (last ?: now), LONGEST_STEP)
        last = now
        if (!isStill) advance(elapsed)
        vehicle.display = if (isStill) sign.whole else sign.at(time, vehicle.displayColumns)
        val pose = actor.pose()
        return vehicle.frame(pose, camera(now, width.toDouble(), height.toDouble()), lighting(now, light), width, height, pin(pose))
    }

    internal open fun advance(dt: Double) {
        time += dt
        actor.advance(dt)
        if (actor.isOver) carryOn(fade = 0.22)
        if (actor.gesture != Gesture.IDLE) return
        quiet += dt
        if (quiet > WINK_AFTER) {
            quiet = 0.0
            actor.react(Gesture.WINK, Side.BOTH[touches % 2])
        }
    }

    /** Faux quand il fait quelque chose qu'on n'interrompt pas. */
    internal open val isFree: Boolean get() = true

    /** Après un geste fini, lance le suivant ; sans rien lancer, il en garde la dernière posture. */
    internal open fun carryOn(fade: Double) = actor.play(Gesture.IDLE, fade)

    /** Le repère de position planté à côté de lui, s'il y en a un. */
    internal open fun pin(pose: Pose): PinPose? = null

    internal abstract fun camera(now: Double, width: Double, height: Double): Camera3D

    /** La lumière des dessins, sur le fond de l'interface. */
    internal open fun lighting(now: Double, light: StageLight) = when (light) {
        StageLight.DAY -> Lighting(night = 0.0, shadow = 0.6, edge = 0.30, ground = Vec3(0.10, 0.105, 0.115))
        StageLight.NIGHT -> Lighting(night = 0.66, shadow = 0.8, edge = 0.0, ground = Vec3.ZERO)
    }

    /** L'image d'un dessin, haute de [VehicleDrawing.LIVE_HEIGHT] unités, le véhicule tourné de [turn] degrés. */
    internal fun drawnCamera(turn: Double, width: Double, height: Double): Camera3D {
        // De trois quarts, il est cadré comme sur son dessin ; plus on le tourne, plus c'est son milieu qu'on regarde
        val asDrawn = (1 + cos(turn * RADIANS)) / 2
        val (aim, slideX, slideY) = entry.drawing
        val scale = height / VehicleDrawing.LIVE_HEIGHT
        return Camera3D(
            azimuth = THREE_QUARTERS + turn, elevation = 13.0, distance = 26.0,
            target = Vec3(0.0, mix(entry.middle, aim, asDrawn), 0.70), scale = scale,
            x = width / 2 + slideX * asDrawn * scale,
            y = height - (VehicleDrawing.HEIGHT / 2 - slideY * asDrawn) * scale
        )
    }

    internal companion object {
        /** D'où l'on voit les véhicules sur leurs dessins, en degrés. */
        const val THREE_QUARTERS = -38.0
        private const val LONGEST_STEP = 0.1

        /** Au bout de ce temps sans rien, en secondes, il fait un clin d'œil. */
        private const val WINK_AFTER = 6.0
        private val REACTIONS = listOf(Gesture.LAUGH, Gesture.JOY, Gesture.WINK, Gesture.SURPRISE, Gesture.DANCE, Gesture.GREET)
    }
}
