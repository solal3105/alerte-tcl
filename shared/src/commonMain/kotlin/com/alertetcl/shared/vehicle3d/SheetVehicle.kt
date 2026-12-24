package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.design.VehicleDrawing
import kotlin.math.cos
import kotlin.math.exp

/** Le véhicule d'une fiche : il prend la place exacte de son dessin, salue, puis tourne sous le doigt. */
class SheetVehicle(model: Model3D, line: String, destination: String?, isStill: Boolean) :
    LiveVehicle(model, line, destination, isStill, Actor(floats = model.vehicle.floats)) {
    /** De combien on l'a tourné, en degrés, et sa vitesse quand le doigt l'a lancé. */
    private var turn = 0.0
    private var spin = 0.0

    init {
        if (!isStill) actor.play(Gesture.GREET, fade = 0.35)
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

    override fun advance(dt: Double) {
        super.advance(dt)
        turn += spin * dt
        spin *= exp(-FRICTION * dt)
    }

    /** L'image est haute de [VehicleDrawing.LIVE_HEIGHT] unités, et large de tout l'écran. */
    override fun camera(now: Double, width: Double, height: Double): Camera3D {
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

    override fun lighting(now: Double, light: StageLight) = when (light) {
        StageLight.DAY -> Lighting(night = 0.0, shadow = 0.6, edge = 0.30, ground = Vec3(0.10, 0.105, 0.115))
        StageLight.NIGHT -> Lighting(night = 0.66, shadow = 0.8, edge = 0.0, ground = Vec3.ZERO)
    }

    internal companion object {
        /** D'où l'on voit les véhicules sur leurs dessins. */
        const val THREE_QUARTERS = -38.0
        private const val DEGREES_PER_SCREEN = 220.0

        /** Lancé, il perd les deux tiers de sa vitesse en un tiers de seconde. */
        private const val FRICTION = 3.2
    }
}
