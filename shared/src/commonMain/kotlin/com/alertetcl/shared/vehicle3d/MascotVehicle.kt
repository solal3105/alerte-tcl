package com.alertetcl.shared.vehicle3d

/** Ce que fait la mascotte sur un écran qui n'a rien à montrer. */
enum class MascotMood(internal val gesture: Gesture) {
    /** La recherche ne trouve rien. */
    SEARCHING(Gesture.SEARCH),

    /** Les données n'arrivent pas. */
    LOST(Gesture.LOST),

    /** La nuit, Grand Lyon coupe ses serveurs. */
    ASLEEP(Gesture.SLEEP)
}

/** La mascotte d'un écran vide, cadrée comme sur son dessin : elle ne fait qu'une chose, [mood], en boucle. */
class MascotVehicle(model: Model3D, private val mood: MascotMood, isStill: Boolean) :
    LiveVehicle(model, line = "", destination = null, isStill, Actor(mood.gesture)) {
    override fun carryOn(fade: Double) = actor.play(mood.gesture, fade)

    override fun camera(now: Double, width: Double, height: Double) = drawnCamera(turn = 0.0, width, height)
}
