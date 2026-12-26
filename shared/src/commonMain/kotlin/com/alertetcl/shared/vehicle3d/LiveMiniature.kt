package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.MiniatureView

/**
 * Le véhicule qu'on suit sur la carte, en 3D ([MapMiniature]) : il tourne et s'incline avec elle, salue quand on le choisit et réagit
 * quand on le touche. Le reste du temps il ne fait que cligner des yeux, et son image n'est repeinte que si elle change ([frame]).
 *
 * @param line le numéro écrit sur sa girouette.
 * @param isStill « Réduire les animations » : il ne fait que suivre la carte.
 */
class LiveMiniature(model: Model3D, line: String, private val isStill: Boolean) : Performer {
    private val vehicle = Vehicle3D(model).apply { display = LedSign(line, destination = null).still(displayColumns) }
    private val middle = model.vehicle.middle
    private val actor = Actor(Gesture.REST)
    private var touches = 0

    /** Depuis combien de temps son image n'a pas changé, en secondes. */
    private var quiet = 0.0
    private var last: Double? = null

    /** La vue d'où il vient, celle où il va, et quand il l'a quittée. */
    private var start: Sight? = null
    private var goal: Sight? = null
    private var leftAt = 0.0
    private var glide = 0.0
    private var light = StageLight.DAY
    private var pixels = 0

    /** La vue de la dernière image calculée ; les données de la dernière image peinte, et la version de sa bouche. */
    private var seen: Sight? = null
    private var painted: FloatArray? = null
    private var mouth = 0

    override val mouthIndices: ByteArray get() = vehicle.mouthIndices

    init {
        if (!isStill) actor.play(Gesture.GREET, fade = 0.35)
    }

    /**
     * Comment la carte le montre à partir de l'instant [now], sur une image de [pixels] points de côté.
     *
     * @param glide le temps qu'il a pour y venir, en secondes ; 0 quand la carte bouge, il la suit alors sur-le-champ.
     */
    fun look(view: MiniatureView, light: StageLight, pixels: Int, now: Double, glide: Double) {
        start = if (glide > 0) sight(now) else null
        goal = view.sight
        leftAt = now
        this.glide = glide
        if (light != this.light || pixels != this.pixels) refresh()
        this.light = light
        this.pixels = pixels
    }

    /** On le touche : il réagit, chaque fois autrement. */
    fun touch() {
        if (isStill) return
        actor.play(Gesture.REACTIONS[touches++ % Gesture.REACTIONS.size], fade = 0.2)
        quiet = 0.0
    }

    /** Son image a pu se perdre, l'application étant en arrière-plan : la prochaine sera peinte quoi qu'il arrive. */
    fun refresh() {
        painted = null
    }

    /** L'image de l'instant [now], en secondes ; `null` si on ne verrait pas la différence avec la dernière. */
    fun frame(now: Double): Frame? {
        val sight = sight(now) ?: return null
        val elapsed = minOf(now - (last ?: now), LONGEST_STEP)
        last = now
        quiet += elapsed
        if (painted != null && sight == seen && isSettled) return null
        seen = sight
        if (!isStill) advance(elapsed)
        val frame = vehicle.frame(actor.pose(), camera(sight), lighting(light), pixels, pixels)
        if (frame.looksLike(painted) && frame.mouthVersion == mouth) return null
        quiet = 0.0
        painted = frame.uniforms.copyOf(frame.uniformCount)
        mouth = frame.mouthVersion
        return frame
    }

    /** Plus rien ne bouge : son image serait la même. */
    private val isSettled: Boolean get() = isStill || actor.gesture == Gesture.REST && quiet in SETTLED_AFTER..BLINK_AFTER

    private fun sight(now: Double): Sight? = goal?.let { start?.toward(it, (now - leftAt) / glide) ?: it }

    private fun advance(dt: Double) {
        if (quiet > BLINK_AFTER) {
            actor.react(Gesture.BLINK, Side.RIGHT)
            quiet = 0.0
        }
        if (actor.isOver) actor.play(Gesture.REST, fade = 0.22)
        actor.advance(dt)
    }

    /** Le sol à la place voulue par [MapMiniature]. */
    private fun camera(sight: Sight) = Camera3D(
        azimuth = sight.direction - 180, elevation = sight.elevation, distance = 24.0, target = Vec3(0.0, middle, 0.0),
        scale = pixels / MapMiniature.SIDE, x = pixels / 2.0, y = pixels * MapMiniature.GROUND, slant = sight.slant
    )

    internal companion object {
        private const val LONGEST_STEP = 0.1

        /** Au repos, sans que son image change : au bout de ces temps, en secondes, il ne bouge plus du tout, puis il cligne des yeux. */
        private const val SETTLED_AFTER = 0.5
        private const val BLINK_AFTER = 4.0

        private val BY_DAY = Lighting(night = 0.0, shadow = 0.8, edge = 0.30, ground = Vec3(0.10, 0.105, 0.115))
        private val AT_NIGHT = Lighting(night = 0.62, shadow = 0.8, edge = 0.0, ground = Vec3.ZERO)

        /** La lumière des rues. */
        fun lighting(light: StageLight) = if (light == StageLight.DAY) BY_DAY else AT_NIGHT
    }
}
