package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.MiniatureView

/**
 * Le véhicule qu'on suit sur la carte, en 3D ([MapMiniature]) : il tourne et s'incline avec elle, salue quand on le choisit et réagit
 * quand on le touche.
 *
 * @param line le numéro écrit sur sa girouette.
 * @param isStill « Réduire les animations » : il ne fait que suivre la carte.
 */
class LiveMiniature(model: Model3D, line: String, isStill: Boolean) : Performer(model, isStill, isClose = false) {
    private val middle = model.vehicle.middle

    /** La vue d'où il vient, celle où il va, et quand il l'a quittée. */
    private var start: Sight? = null
    private var goal: Sight? = null
    private var leftAt = 0.0
    private var glide = 0.0
    private var light = StageLight.DAY
    private var pixels = 0

    init {
        vehicle.display = LedSign(line, destination = null).still(vehicle.displayColumns)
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

    /** L'image de l'instant [now], en secondes ; `null` si on ne verrait pas la différence avec la dernière. */
    fun frame(now: Double): Frame? {
        val sight = sight(now) ?: return null
        return next(step(now), sight) { pose ->
            vehicle.frame(pose, sight.camera(pixels, middle), if (light == StageLight.DAY) BY_DAY else AT_NIGHT, pixels, pixels)
        }
    }

    private fun sight(now: Double): Sight? = goal?.let { start?.toward(it, (now - leftAt) / glide) ?: it }

    private companion object {
        /** La lumière des rues. */
        val BY_DAY = Lighting(night = 0.0, shadow = 0.8, edge = 0.30, ground = Vec3(0.10, 0.105, 0.115))
        val AT_NIGHT = Lighting(night = 0.62, shadow = 0.8, edge = 0.0, ground = Vec3.ZERO)
    }
}
