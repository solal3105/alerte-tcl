package com.alertetcl.shared.vehicle3d

/**
 * Un véhicule en 3D que l'écran peint image par image : il salue en arrivant, réagit quand on le touche, puis se repose. Il ne fait
 * plus alors que cligner des yeux, et son image n'est repeinte que si elle change.
 *
 * @param isStill « Réduire les animations » : il ne bouge pas de lui-même.
 * @param isClose on le voit de près : il respire encore un moment avant de se reposer, puis fait un clin d'œil de temps en temps.
 */
abstract class Performer internal constructor(model: Model3D, internal val isStill: Boolean, private val isClose: Boolean) {
    internal val vehicle = Vehicle3D(model)
    private val actor = Actor(Gesture.REST, model.vehicle.floats)
    private var touches = 0
    private var blinks = 0

    /** Quand l'écran lui a demandé une image pour la dernière fois, et depuis combien de temps elle n'a pas changé, en secondes. */
    private var last: Double? = null
    private var quiet = 0.0

    /** D'où l'on voyait la dernière image calculée ; les données de la dernière image peinte, et la version de sa bouche. */
    private var seen: Any? = null
    private var painted: FloatArray? = null
    private var mouth = 0

    /** Les triangles de sa bouche ; ses sommets sont dans [Frame.mouth]. */
    val mouthIndices: ByteArray get() = vehicle.mouthIndices

    init {
        if (!isStill) actor.play(Gesture.GREET, fade = 0.35)
    }

    /** On le touche : il réagit, chaque fois autrement. */
    open fun touch() {
        if (isStill) return
        actor.play(Gesture.REACTIONS[touches++ % Gesture.REACTIONS.size], fade = 0.2)
        quiet = 0.0
    }

    /** Son image a pu se perdre : la prochaine sera peinte quoi qu'il arrive. */
    fun refresh() {
        painted = null
    }

    /** Le temps à avancer pour l'image de l'instant [now], en secondes. Après une pause, il reprend où il en était au lieu de sauter. */
    internal fun step(now: Double): Double {
        val elapsed = now - (last ?: now)
        last = now
        if (elapsed > PAUSE) refresh()
        return minOf(elapsed, LONGEST_STEP)
    }

    /**
     * Son image [elapsed] secondes après la précédente ; `null` si on ne verrait pas la différence avec la dernière peinte.
     *
     * @param view d'où on le voit : tant qu'elle ne change pas et qu'il se repose, rien n'est calculé.
     */
    internal fun next(elapsed: Double, view: Any, draw: (Pose) -> Frame): Frame? {
        quiet += elapsed
        if (painted != null && view == seen && isSettled) return null
        seen = view
        if (!isStill) advance(elapsed)
        val frame = draw(actor.pose())
        if (frame.looksLike(painted) && frame.mouthVersion == mouth) return null
        quiet = 0.0
        painted = frame.uniforms.copyOf(frame.uniformCount)
        mouth = frame.mouthVersion
        return frame
    }

    /** Plus rien ne bouge : son image serait la même. */
    private val isSettled: Boolean get() = isStill || actor.gesture == Gesture.REST && quiet in SETTLED_AFTER..BLINK_AFTER

    private fun advance(dt: Double) {
        if (quiet > BLINK_AFTER) {
            quiet = 0.0
            actor.react(if (++blinks % 3 == 0 && isClose) Gesture.WINK else Gesture.BLINK, Side.BOTH[blinks % 2])
        }
        if (actor.isOver) actor.play(if (isClose && actor.gesture != Gesture.IDLE) Gesture.IDLE else Gesture.REST, fade = 0.22)
        actor.advance(dt)
    }

    private companion object {
        const val LONGEST_STEP = 0.1

        /** Une seconde sans rien demander : l'application n'était plus à l'écran, et la toile a pu perdre son image. */
        const val PAUSE = 1.0

        /** Au repos, sans que son image change : au bout de ces temps, en secondes, il ne bouge plus du tout, puis il cligne des yeux. */
        const val SETTLED_AFTER = 0.5
        const val BLINK_AFTER = 4.0
    }
}
