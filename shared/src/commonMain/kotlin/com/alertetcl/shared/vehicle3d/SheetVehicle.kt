package com.alertetcl.shared.vehicle3d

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

    override fun camera(now: Double, width: Double, height: Double) = drawnCamera(turn, width, height)

    private companion object {
        const val DEGREES_PER_SCREEN = 220.0

        /** Lancé, il perd les deux tiers de sa vitesse en un tiers de seconde. */
        const val FRICTION = 3.2
    }
}
