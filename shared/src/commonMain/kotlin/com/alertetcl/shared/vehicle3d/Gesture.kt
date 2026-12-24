package com.alertetcl.shared.vehicle3d

/** Les gestes du personnage, écrits comme un animateur les écrirait : un élan, une action, un rebond. [duration] en secondes. */
internal enum class Gesture(
    val duration: Double,
    val loops: Boolean = false,
    /** La coiffe qu'il porte le temps du geste. */
    val hat: Prop? = null,
    val props: (t: Double) -> List<PropPose> = { emptyList() },
    private val play: Channels.(t: Double, side: Side) -> Unit,
) {
    IDLE(6.8, loops = true, play = { t, _ -> idle(t) }),
    GREET(3.1, play = { t, _ -> greet(t) }),
    JOY(2.4, play = { t, _ -> joy(t) }),
    LAUGH(1.75, play = { t, side -> laugh(t, side) }),
    WINK(1.7, play = { t, side -> wink(t, side) }),
    WAG(1.7, play = { t, _ -> wag(t) }),
    MAST_TOUCHED(1.5, play = { t, _ -> mastTouched(t) }),
    WAKE(3.0, play = { t, _ -> wake(t) }),
    SURPRISE(2.2, play = { t, _ -> surprise(t) }),
    DANCE(2.0, loops = true, play = { t, _ -> dance(t) }),
    ARRIVE(2.9, play = { t, _ -> arrive(t) }),
    FALL_ASLEEP(4.3, play = { t, _ -> fallAsleep(t) }),
    SLEEP(4.4, loops = true, play = { t, _ -> sleep(t) }),
    WAKE_UP(2.7, play = { t, _ -> wakeUp(t) }),
    SEARCH(5.2, loops = true, play = { t, _ -> search(t) }),
    LOST(5.0, loops = true, play = { t, _ -> lost(t) }),
    LOCATE(5.0, loops = true, props = ::locateProps, play = { t, _ -> locate(t) }),
    PARK(5.2, loops = true, props = ::parkProps, play = { t, _ -> park(t) }),
    BIKES(5.6, loops = true, props = ::bikesProps, play = { t, _ -> bikes(t) }),
    SCOOTER(5.6, loops = true, props = ::scooterProps, play = { t, _ -> scooter(t) }),
    ROADWORKS(5.6, loops = true, hat = Prop.HARD_HAT, props = ::roadworksProps, play = { t, _ -> roadworks(t) }),
    BELL(5.4, loops = true, props = ::bellProps, play = { t, _ -> bell(t) }),
    VELOV(5.0, loops = true, hat = Prop.BIKE_HELMET, play = { t, _ -> velov(t) }),
    LIGHTS(6.6, loops = true, props = ::lightsProps, play = { t, _ -> lights(t) }),
    CHRISTMAS(5.6, loops = true, hat = Prop.SANTA_HAT, play = { t, _ -> christmas(t) }),
    MAY_DAY(6.6, loops = true, props = ::mayDayProps, play = { t, _ -> mayDay(t) });

    /** L'instant du geste, [elapsed] secondes après son début. */
    fun clock(elapsed: Double) = if (loops) elapsed.mod(duration) else minOf(elapsed, duration)

    fun at(elapsed: Double, side: Side) = Channels().also { it.play(clock(elapsed), side) }
}
