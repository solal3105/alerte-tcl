package com.alertetcl.shared.vehicle3d

/** Le repère de position tel qu'on le dessine : sa taille, de 0 à 1, sa hauteur au-dessus du sol, son étirement et son tour, en degrés. */
internal class PinPose(val size: Double = 1.0, val height: Double = 0.0, val stretch: Double = 0.0, val turn: Double = 0.0)

/**
 * Le repère de position ([PinMesh]). Il tombe du ciel à côté du véhicule quand l'accueil demande où l'on est, et joue avec
 * lui ([Pose]). Si l'on donne sa position, il bondit et s'enfonce là où la carte s'ouvre ([land]) ; sinon il disparaît
 * ([leave]).
 */
internal class Pin {
    private enum class State { HERE, LANDING, LEAVING }

    private var state = State.HERE
    private var elapsed = 0.0

    val isHere: Boolean get() = state == State.HERE

    fun advance(dt: Double) {
        elapsed += dt
    }

    fun land() = become(State.LANDING)

    fun leave() = become(State.LEAVING)

    private fun become(next: State) {
        if (!isHere) return
        state = next
        elapsed = 0.0
    }

    fun placed(pose: Pose): PinPose = when (state) {
        State.HERE -> PinPose(1.0, pose.pinHeight + falling(), pose.pinStretch, pose.pinTurn)
        State.LEAVING -> PinPose(1 - smooth(elapsed / 0.25), pose.pinHeight, pose.pinStretch, pose.pinTurn)
        State.LANDING -> PinPose(
            size = 1 - smooth((elapsed - SINKS) / 0.14),
            height = pose.pinHeight + hop(elapsed, 0.10, SINKS, 0.75),
            stretch = pose.pinStretch + keys(elapsed, 0.0, 0.0,  0.09, -0.20,  0.18, 0.18,  0.42, 0.0,  0.66, 0.14,  0.76, -0.45),
            turn = pose.pinTurn + 360 * smooth((elapsed - 0.10) / (SINKS - 0.10))
        )
    }

    private fun falling(): Double = (elapsed / FALL).let { if (it < 1) SKY * (1 - it * it) else 0.0 }

    companion object {
        /** Il tombe pendant ce temps, en secondes, de cette hauteur : le véhicule le suit des yeux ([Channels.locate]). */
        private const val FALL = 0.60
        private const val SKY = 4.2

        /** Il s'enfonce à l'instant où la carte s'ouvre. */
        private const val SINKS = WelcomeStage.MAP_OPENS_AFTER

        /** L'instant de son geste où le véhicule lève les yeux pour le voir tomber. */
        const val FALLS_AT = PIN_LANDS - FALL
    }
}
