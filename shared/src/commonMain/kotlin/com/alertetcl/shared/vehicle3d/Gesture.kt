package com.alertetcl.shared.vehicle3d

/** Les gestes du personnage, écrits comme un animateur les écrirait : un élan, une action, un rebond. [duration] en secondes. */
internal enum class Gesture(val duration: Double, val loops: Boolean = false, private val play: Channels.(t: Double, side: Side) -> Unit) {
    IDLE(6.8, loops = true, play = { t, _ -> idle(t) }),
    GREET(3.1, play = { t, _ -> greet(t) }),
    JOY(2.4, play = { t, _ -> joy(t) }),
    LAUGH(1.75, play = { t, side -> laugh(t, side) }),
    WINK(1.7, play = { t, side -> wink(t, side) }),
    SURPRISE(2.2, play = { t, _ -> surprise(t) }),
    DANCE(4.0, play = { t, _ -> dance(t.mod(2.0)) }),
    WAKE(3.0, play = { t, _ -> wake(t) }),
    ARRIVE(2.9, play = { t, _ -> arrive(t) }),
    DEPART(1.2, play = { t, _ -> depart(t) }),
    LOCATE(5.0, loops = true, play = { t, _ -> locate(t) }),
    SEARCH(5.2, loops = true, play = { t, _ -> search(t) }),
    LOST(5.0, loops = true, play = { t, _ -> lost(t) }),
    SLEEP(4.4, loops = true, play = { t, _ -> sleep(t) });

    /** Sa posture, [elapsed] secondes après son début. */
    fun at(elapsed: Double, side: Side) = Channels().also { it.play(if (loops) elapsed.mod(duration) else minOf(elapsed, duration), side) }
}
