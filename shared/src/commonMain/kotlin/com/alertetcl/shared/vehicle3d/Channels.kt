package com.alertetcl.shared.vehicle3d

import kotlin.math.abs
import kotlin.reflect.KProperty

/** Ce qu'un geste peut bouger, avec sa valeur au repos. */
internal enum class Channel(val rest: Double = 0.0, val isFace: Boolean = false, val isBlended: Boolean = true) {
    X, Y, Z, TURN, PITCH, LEAN, SQUASH, TOP_PITCH, TOP_LEAN, TOP_TURN, TRAILER_TURN, TRAILER_PITCH, TRAILER_LEAN,
    MAST_PITCH, MAST_LEAN, MAST_STRETCH(1.0), MAST_X, MAST_Z, MAST_TILT, FOLD, WIPER,
    WHEELS(isBlended = false), NIGHTCAP(isBlended = false), HAT_LIFT, HAT_TILT,
    LOOK_X(isFace = true), LOOK_Y(isFace = true), LAMP(1.0, isFace = true),
    UPPER_LEFT(74.0, isFace = true), UPPER_RIGHT(74.0, isFace = true), LOWER_LEFT(-74.0, isFace = true), LOWER_RIGHT(-74.0, isFace = true),
    UPPER_DOME_LEFT(88.0, isFace = true), UPPER_DOME_RIGHT(88.0, isFace = true),
    LOWER_DOME_LEFT(88.0, isFace = true), LOWER_DOME_RIGHT(88.0, isFace = true),
    SLANT_LEFT(isFace = true), SLANT_RIGHT(isFace = true),
}

/** Des paupières qui disent quelque chose. */
internal enum class EyeShape(val upper: Double, val lower: Double, val upperDome: Double, val lowerDome: Double) {
    HAPPY(24.0, 13.0, 128.0, 52.0), ASLEEP(-9.0, -20.0, 52.0, 128.0), CLOSED(-10.0, -19.0, 88.0, 88.0), SQUINT(38.0, -4.0, 100.0, 70.0)
}

/** La posture d'un instant : les gestes y ajoutent leurs mouvements. Angles en degrés, longueurs en largeurs de véhicule. */
internal class Channels {
    private val values = DoubleArray(Channel.entries.size) { Channel.entries[it].rest }
    var mouth = DoubleArray(Mouth.SHAPES.size)
        private set

    var x by Channel.X
    var y by Channel.Y
    var z by Channel.Z
    var turn by Channel.TURN
    var pitch by Channel.PITCH
    var lean by Channel.LEAN
    var squash by Channel.SQUASH
    var topPitch by Channel.TOP_PITCH
    var topLean by Channel.TOP_LEAN
    var topTurn by Channel.TOP_TURN
    var trailerTurn by Channel.TRAILER_TURN
    var trailerPitch by Channel.TRAILER_PITCH
    var trailerLean by Channel.TRAILER_LEAN
    var mastPitch by Channel.MAST_PITCH
    var mastLean by Channel.MAST_LEAN
    var mastStretch by Channel.MAST_STRETCH
    var mastX by Channel.MAST_X
    var mastZ by Channel.MAST_Z
    var mastTilt by Channel.MAST_TILT
    var fold by Channel.FOLD
    var wiper by Channel.WIPER
    var wheels by Channel.WHEELS
    var nightcap by Channel.NIGHTCAP
    var hatLift by Channel.HAT_LIFT
    var hatTilt by Channel.HAT_TILT
    var lookX by Channel.LOOK_X
    var lookY by Channel.LOOK_Y
    var lamp by Channel.LAMP

    private operator fun Channel.getValue(owner: Channels, property: KProperty<*>) = values[ordinal]
    private operator fun Channel.setValue(owner: Channels, property: KProperty<*>, value: Double) {
        values[ordinal] = value
    }

    private fun mixTo(channel: Channel, value: Double, k: Double) {
        values[channel.ordinal] = mix(values[channel.ordinal], value, k)
    }

    fun lids(side: Side): Eyelids {
        fun of(left: Channel, right: Channel) = values[(if (side == Side.LEFT) left else right).ordinal]
        return Eyelids(
            upper = of(Channel.UPPER_LEFT, Channel.UPPER_RIGHT), lower = of(Channel.LOWER_LEFT, Channel.LOWER_RIGHT),
            upperDome = of(Channel.UPPER_DOME_LEFT, Channel.UPPER_DOME_RIGHT), lowerDome = of(Channel.LOWER_DOME_LEFT, Channel.LOWER_DOME_RIGHT),
            slant = of(Channel.SLANT_LEFT, Channel.SLANT_RIGHT)
        )
    }

    // ---- Les mots des gestes

    /** Donne aux paupières une forme, de 0 (comme avant) à 1. */
    fun eyes(shape: EyeShape, k: Double, vararg sides: Side = Side.BOTH) {
        if (k <= 0) return
        for (side in sides) {
            val isLeft = side == Side.LEFT
            mixTo(if (isLeft) Channel.UPPER_LEFT else Channel.UPPER_RIGHT, shape.upper, k)
            mixTo(if (isLeft) Channel.LOWER_LEFT else Channel.LOWER_RIGHT, shape.lower, k)
            mixTo(if (isLeft) Channel.UPPER_DOME_LEFT else Channel.UPPER_DOME_RIGHT, shape.upperDome, k)
            mixTo(if (isLeft) Channel.LOWER_DOME_LEFT else Channel.LOWER_DOME_RIGHT, shape.lowerDome, k)
        }
    }

    /** Un clignement commencé à [from] : il ferme vite et rouvre plus lentement. */
    fun blink(t: Double, from: Double, duration: Double = 1.0) {
        val u = (t - from) / duration
        eyes(EyeShape.CLOSED, if (u < 0) 0.0 else if (u < 0.075) smooth(u / 0.075) else if (u < 0.105) 1.0 else 1 - smooth((u - 0.105) / 0.135))
    }

    /** Ouvre plus grand les yeux, ou les ferme un peu si [amount] est négatif. */
    fun raiseLids(amount: Double, vararg sides: Side = Side.BOTH) {
        for (side in sides) values[(if (side == Side.LEFT) Channel.UPPER_LEFT else Channel.UPPER_RIGHT).ordinal] += amount
    }

    /** Baisse la paupière du haut jusqu'à [upper], de 0 (comme avant) à 1. */
    fun lowerLid(side: Side, upper: Double, k: Double) = mixTo(if (side == Side.LEFT) Channel.UPPER_LEFT else Channel.UPPER_RIGHT, upper, k)

    /** Incline la paupière du haut, comme un sourcil. */
    fun slantLid(side: Side, amount: Double) {
        values[(if (side == Side.LEFT) Channel.SLANT_LEFT else Channel.SLANT_RIGHT).ordinal] += amount
    }

    /** Ajoute une bouche au mélange. */
    fun say(shape: Mouth, k: Double) {
        for (i in mouth.indices) mouth[i] += shape.weights[i] * k
    }

    /** Enchaîne des bouches « instant to bouche », chacune prenant la place de la précédente en [duration] secondes. */
    fun speak(t: Double, duration: Double, vararg steps: Pair<Double, Mouth>) {
        val i = steps.indexOfLast { t >= it.first }.coerceAtLeast(0)
        val k = if (i > 0) smooth((t - steps[i].first) / duration) else 1.0
        say(steps[i].second, k)
        if (k < 1) say(steps[i - 1].second, 1 - k)
    }

    /** Le regard saute d'un point à l'autre : « instant, vers sa droite, vers le haut ». */
    fun look(t: Double, vararg steps: Double) {
        var i = steps.size / 3 - 1
        while (i > 0 && t < steps[3 * i]) i--
        val k = if (i > 0) smooth((t - steps[3 * i]) / 0.085) else 1.0
        val before = maxOf(i - 1, 0)
        lookX += mix(steps[3 * before + 1], steps[3 * i + 1], k)
        lookY += mix(steps[3 * before + 2], steps[3 * i + 2], k)
    }

    fun breathe(t: Double, period: Double, amount: Double = 1.0) {
        squash += 0.010 * amount * wave(t, 1 / period)
        topPitch -= 0.55 * amount * wave(t - 0.16, 1 / period)
    }

    /** La posture où commence et finit chaque scène à deux : à côté de l'objet, un peu tourné vers lui. */
    fun together(t: Double, period: Double) {
        breathe(t, period)
        lean += 3
        turn += 3
        topTurn += 1
        mastLean -= 3
    }

    // ---- Les mélanges

    /** Vient d'un geste qui finit : à 0 on y est encore, à 1 on l'a quitté. */
    fun fadeFrom(previous: Channels, k: Double) {
        for (channel in Channel.entries) if (channel.isBlended) values[channel.ordinal] = mix(previous.values[channel.ordinal], values[channel.ordinal], k)
        mixMouth(previous.mouth, 1 - k)
    }

    /** Une réaction par-dessus le geste : le corps ajoute son mouvement, le visage prend le relais. */
    fun react(reaction: Channels, body: Double, face: Double) {
        for (channel in Channel.entries) {
            val i = channel.ordinal
            if (channel.isFace) values[i] = mix(values[i], reaction.values[i], face) else values[i] += (reaction.values[i] - channel.rest) * body
        }
        mixMouth(reaction.mouth, face)
    }

    private fun mixMouth(other: DoubleArray, k: Double) {
        mouth = DoubleArray(mouth.size) { i -> mix(mouth[i], other[i], k).takeIf { abs(it) > 1e-4 } ?: 0.0 }
    }

    companion object {
        /** Le sourire ouvert où chaque scène à deux commence et finit. */
        val OPEN_SMILE = Mouth(big = 0.55, smile = 0.45)
    }
}
