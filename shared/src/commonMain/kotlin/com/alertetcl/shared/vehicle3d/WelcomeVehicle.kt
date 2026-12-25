package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.models.IntroStep
import com.alertetcl.shared.models.IntroVehicle

/** Un véhicule de l'accueil : il sort de l'icône de l'application ou arrive en roulant, joue sur la [stage], puis s'en va. */
class WelcomeVehicle(model: Model3D, vehicle: IntroVehicle, entrance: Entrance, private val stage: WelcomeStage) :
    LiveVehicle(model, vehicle.line, vehicle.destination, stage.isStill, entrance.actor(stage, model.vehicle.floats)) {
    enum class Entrance {
        /** Il sort de l'icône, dont il a d'abord la posture. */
        ICON,

        /** Il arrive en roulant. */
        ROAD;

        internal fun actor(stage: WelcomeStage, floats: Boolean) = when {
            stage.isStill -> Actor(floats = floats)
            this == ICON -> Actor(Gesture.WAKE).apply { play(Gesture.WAKE, fade = 0.25, elapsed = TAKES_OFF - WelcomeStage.OPENS_AFTER) }
            else -> Actor(Gesture.ARRIVE, arrivalFrom(stage.entryDistance), floats)
        }
    }

    private val start = actor.elapsed
    private var step = stage.shot.step
    private var cheers = 0
    private var pin: Pin? = null

    /** Une autre ligne du même véhicule : sa girouette change, et il s'en réjouit. */
    fun follow(line: String, destination: String?) {
        sign = LedSign(line, destination)
        if (!isStill && isFree) actor.play(if (cheers++ % 2 == 0) Gesture.JOY else Gesture.LAUGH, fade = 0.14)
    }

    /** Il s'en va ; [GONE_AFTER] secondes plus tard, il n'est plus dans l'image. */
    fun leave() {
        if (isStill) return
        // À peine entré, il fait demi-tour : on ne le voit pas traverser l'écran d'un trait
        val isBarelyIn = actor.gesture == Gesture.ARRIVE && actor.elapsed < start + 0.25
        if (isBarelyIn) actor.play(Gesture.DEPART, fade = 0.0, elapsed = GONE_AFTER) else actor.play(Gesture.DEPART, fade = 0.3)
    }

    override fun advance(dt: Double) {
        super.advance(dt)
        val shot = stage.shot
        if (step != shot.step) {
            step = shot.step
            if (isFree) carryOn(fade = 0.35)
        }
        pin?.let {
            if (shot.opensOnPosition && it.isHere) {
                it.land()
                actor.play(Gesture.JOY, fade = 0.14)
            } else if (step != IntroStep.POSITION || actor.gesture == Gesture.DEPART) it.leave()
            it.advance(dt)
        }
    }

    override val isFree: Boolean get() = actor.gesture !in setOf(Gesture.WAKE, Gesture.ARRIVE, Gesture.DEPART)

    override fun carryOn(fade: Double) = when {
        actor.gesture == Gesture.WAKE -> actor.play(Gesture.GREET, fade)
        actor.gesture == Gesture.DEPART -> Unit
        step != IntroStep.POSITION || stage.shot.opensOnPosition -> actor.play(Gesture.IDLE, fade)
        pin?.isHere == true -> actor.play(Gesture.LOCATE, fade)
        else -> {
            pin = Pin()
            actor.play(Gesture.LOCATE, fade, elapsed = Pin.FALLS_AT)
        }
    }

    override fun pin(pose: Pose): PinPose? =
        if (isStill) PinPose().takeIf { stage.shot.step == IntroStep.POSITION } else pin?.placed(pose)

    override fun camera(now: Double, width: Double, height: Double): Camera3D = stage.camera(now, width, entry.middle)

    /** L'icône est toujours de jour ; la nuit tombe quand elle s'ouvre. */
    override fun lighting(now: Double, light: StageLight): Lighting {
        val opening = stage.opening(now)
        val night = if (light == StageLight.NIGHT) opening else 0.0
        return Lighting(night = 0.66 * night, shadow = mix(0.6, 0.8, night) * IconBackdrop.groundShadow(opening), edge = 0.0, ground = GRASS * (1 - 0.9 * night))
    }

    companion object {
        const val GONE_AFTER = 1.2

        /** L'instant de son réveil où il nous a vus et prend son élan. */
        private const val TAKES_OFF = 1.86

        /** Le vert du décor, que le sol renvoie sous le véhicule. */
        private val GRASS = Vec3(0.04, 0.42, 0.09)
    }
}
