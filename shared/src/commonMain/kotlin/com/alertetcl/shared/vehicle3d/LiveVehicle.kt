package com.alertetcl.shared.vehicle3d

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
        return vehicle.frame(actor.pose(), camera(now, width.toDouble(), height.toDouble()), lighting(now, light), width, height)
    }

    internal open fun advance(dt: Double) {
        time += dt
        actor.advance(dt)
        if (actor.isOver) next()?.let { actor.play(it, fade = 0.22) }
        if (actor.gesture != Gesture.IDLE) return
        quiet += dt
        if (quiet > WINK_AFTER) {
            quiet = 0.0
            actor.react(Gesture.WINK, Side.BOTH[touches % 2])
        }
    }

    /** Faux quand il fait quelque chose qu'on n'interrompt pas. */
    internal open val isFree: Boolean get() = true

    /** Ce qu'il fait après un geste fini ; nul : il en garde la dernière posture. */
    internal open fun next(): Gesture? = Gesture.IDLE

    internal abstract fun camera(now: Double, width: Double, height: Double): Camera3D

    internal abstract fun lighting(now: Double, light: StageLight): Lighting

    private companion object {
        const val LONGEST_STEP = 0.1

        /** Au bout de ce temps sans rien, en secondes, il fait un clin d'œil. */
        const val WINK_AFTER = 6.0
        val REACTIONS = listOf(Gesture.LAUGH, Gesture.JOY, Gesture.WINK, Gesture.SURPRISE, Gesture.DANCE, Gesture.GREET)
    }
}
