package com.alertetcl.shared.vehicle3d

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Joue des gestes l'un après l'autre et ajoute une petite physique : le wagon, l'antenne, le bonnet et la caisse suivent
 * avec leur propre retard.
 *
 * @param floats c'est un bateau : l'eau le berce sous chacun de ses gestes.
 */
internal class Actor(gesture: Gesture = Gesture.IDLE, elapsed: Double = 0.0, private val floats: Boolean = false) {
    private class Playing(val gesture: Gesture, var elapsed: Double, val side: Side, val popsIn: Boolean) {
        /** Une réaction que la suivante chasse : de 0 (encore là) à 1 (partie). */
        var leaving: Double? = null

        fun read() = gesture.at(elapsed, side)
    }

    /** Une coiffe : elle tombe sur sa tête de 0 à 1, puis s'envole de 1 à 2. */
    private class WornHat(val prop: Prop, var course: Double)

    private class Tremor(var position: Vec3) {
        private var before = position

        fun acceleration(next: Vec3): Vec3 {
            fun of(a: Double, b: Double, c: Double) = ((a - 2 * b + c) / (STEP * STEP)).coerceIn(-60.0, 60.0)
            val result = Vec3(of(next.x, position.x, before.x), of(next.y, position.y, before.y), of(next.z, position.z, before.z))
            before = position
            position = next
            return result
        }
    }

    private var playing = Playing(gesture, elapsed, Side.RIGHT, popsIn = false)
    private var previous: Playing? = null
    private var fade = 1.0
    private var fadeDuration = 0.0
    private val reactions = mutableListOf<Playing>()
    private var worn = gesture.hat?.let { WornHat(it, 1.0) }
    private var time = 0.0
    private var pending = 0.0
    private var now = playing.read()

    private val trailerTurn = Spring(1.55, 0.26)
    private val trailerLean = Spring(1.9, 0.30)
    private val hitch = Spring(3.2, 0.30)
    private val mastLean = Spring(3.1, 0.15)
    private val mastPitch = Spring(3.4, 0.15)
    private val mastFold = Spring(4.2, 0.35)
    private val hatLean = Spring(2.6, 0.22)
    private val hatPitch = Spring(2.8, 0.22)
    private val bow = Spring(3.6, 0.22)
    private val tipX = Spring(1.7, 0.16)
    private val tipY = Spring(1.8, 0.16)
    private val flexX = Spring(2.9, 0.20)
    private val flexY = Spring(3.2, 0.22)
    private var roof: Tremor? = null
    private var coupling: Tremor? = null

    /** Vers où il regarde en plus de ce que dit le geste, en degrés ; il tourne aussi un peu la tête. */
    var glanceX = 0.0
    var glanceY = 0.0

    /** La coiffe d'un jour de fête, portée par-dessus tous les gestes. */
    var festiveHat: Prop? = null

    val gesture: Gesture get() = playing.gesture
    val elapsed: Double get() = playing.elapsed
    val isOver: Boolean get() = !gesture.loops && elapsed >= gesture.duration

    init {
        mastFold.position = now.fold
        mastPitch.position = now.mastPitch
        mastLean.position = now.mastLean
        trailerTurn.position = now.trailerTurn
    }

    /** Lance un geste, à partir de l'instant [elapsed] ; il se fond avec le précédent. [popsIn] : ses objets jaillissent du sol. */
    fun play(gesture: Gesture, fade: Double = 0.16, elapsed: Double = 0.0, side: Side = Side.RIGHT, popsIn: Boolean = false) {
        previous = playing
        fadeDuration = fade
        this.fade = 0.0
        playing = Playing(gesture, elapsed, side, popsIn)
    }

    /** Une réaction courte par-dessus le geste en cours. */
    fun react(gesture: Gesture, side: Side = Side.RIGHT) {
        for (reaction in reactions) if (reaction.leaving == null) reaction.leaving = 0.0
        reactions += Playing(gesture, 0.0, side, popsIn = false)
    }

    fun advance(dt: Double) {
        pending += minOf(dt, 0.1)
        while (pending >= STEP) {
            step()
            pending -= STEP
        }
    }

    private fun read(): Channels {
        val channels = playing.read()
        previous?.takeIf { fade < 1 }?.let { channels.fadeFrom(it.read(), smooth(fade)) }
        for (reaction in reactions) {
            val left = 1 - smooth(reaction.leaving ?: 0.0)
            channels.react(reaction.read(), body = left, face = window(reaction.elapsed, 0.0, reaction.gesture.duration, 0.05, 0.28) * left)
        }
        return channels
    }

    private fun step() {
        time += STEP
        playing.elapsed += STEP
        for (reaction in reactions) {
            reaction.elapsed += STEP
            reaction.leaving = reaction.leaving?.plus(STEP / 0.16)
        }
        reactions.removeAll { it.elapsed >= it.gesture.duration || (it.leaving ?: 0.0) >= 1 }
        if (fade < 1) {
            previous?.let { it.elapsed += STEP }
            fade = minOf(1.0, fade + STEP / fadeDuration)
        }
        moveHat()
        now = read()
        if (floats) {
            now.lean += 1.5 * wave(time, 0.31) + 0.5 * wave(time, 0.53, 0.3)
            now.pitch += 0.9 * wave(time, 0.23, 0.2)
            now.z += 0.014 * wave(time, 0.27, 0.4) - 0.006
        }
        now.lookX += glanceX
        now.lookY += glanceY
        now.turn += glanceX * 0.28
        now.topPitch -= glanceY * 0.10
        shake(now)
    }

    private fun moveHat() {
        val wanted = playing.gesture.hat ?: festiveHat.takeUnless { now.nightcap > 0 }
        val hat = worn
        when {
            hat == null -> worn = wanted?.let { WornHat(it, 0.0) }
            hat.prop == wanted -> hat.course = if (hat.course > 1) maxOf(1.0, hat.course - STEP / 0.3) else minOf(1.0, hat.course + STEP / 0.62)
            else -> {
                hat.course = maxOf(1.0, hat.course) + STEP / 0.45
                if (hat.course >= 2) worn = null
            }
        }
    }

    /** Où sont passés le toit et l'attelage depuis la dernière fois : ce qui balance en reçoit la secousse. */
    private fun shake(a: Channels) {
        val lean = (a.lean + a.topLean) * RADIANS
        val turn = a.turn * RADIANS
        val roofAt = Vec3(
            a.x + 1.15 * sin(lean) + 0.25 * sin(turn),
            a.y - 1.15 * sin(a.pitch * RADIANS + a.topPitch * RADIANS),
            a.z + 1.3 * a.squash
        )
        val couplingAt = Vec3(a.x - 0.55 * sin(turn), 0.0, a.z + 0.9 * maxOf(sin(a.pitch * RADIANS), 0.0))
        val push = (roof ?: Tremor(roofAt).also { roof = it }).acceleration(roofAt)
        val pull = (coupling ?: Tremor(couplingAt).also { coupling = it }).acceleration(couplingAt)
        val d = 1 / RADIANS

        trailerTurn.step(a.turn * 0.22 + a.trailerTurn, pull.x * d * 0.55, STEP)
        trailerLean.step(a.lean * 0.28 + a.trailerLean, dt = STEP)
        hitch.step(couplingAt.z + 0.95 * sin(a.trailerPitch * RADIANS), dt = STEP)
        if (hitch.position < 0) {
            hitch.position = 0.0
            if (hitch.speed < 0) hitch.speed *= -0.28
        }
        mastLean.step(a.mastLean, -push.x * d * 0.62, STEP)
        mastPitch.step(a.mastPitch, push.y * d * 0.62 + push.z * d * 0.10, STEP)
        flexX.step(0.0040 * (a.lean + a.topLean), -push.x * 0.30, STEP)
        flexY.step(-0.0034 * a.pitch, -push.y * 0.22, STEP)
        bow.step((-mastLean.speed * 0.055).coerceIn(-30.0, 30.0), dt = STEP)
        if (a.mastPitch > 30 && mastPitch.position > 66) {
            mastPitch.position = 66.0
            mastPitch.speed *= -0.3
        }
        mastFold.step(a.fold, -push.z * 0.35, STEP)
        hatLean.step(0.0, -push.x * d * 0.30, STEP)
        hatPitch.step(0.0, push.y * d * 0.30, STEP)
        tipX.step(hatLean.position * 0.8, -push.x * d * 0.9 - a.lean * 2, STEP)
        tipY.step(-a.squash * 90, push.y * d * 0.8 - push.z * d * 0.28, STEP)
    }

    fun pose(): Pose {
        val a = now
        val pitch = a.pitch * RADIANS
        val wide = 1 / sqrt(maxOf(1 + a.squash, 0.5))
        // Le nez se lève autour des roues arrière et plonge autour des roues avant ; en se penchant, il se hausse sur un côté.
        val lift = 0.45 * maxOf(-sin(pitch), 0.0) + 0.20 * abs(sin(a.lean * RADIANS))
        val joint = 0.897 * sin(pitch) + 0.22 * (cos(pitch) * (1 + a.squash) - 1) + lift + a.z
        val trailerPitch = asin((hitch.position - joint).coerceIn(-0.4, 0.4)) / RADIANS
        return Pose(
            bones = mutableMapOf(
                Bone.ROOT to BoneMove(Vec3(0.0, 0.0, a.turn), Vec3(a.x, a.y, a.z)),
                Bone.BODY to BoneMove(Vec3(a.pitch, a.lean, 0.0), Vec3(0.0, 0.0, lift), Vec3(wide, wide, 1 + a.squash)),
                Bone.TOP to BoneMove(Vec3(a.topPitch, a.topLean, a.topTurn)),
                Bone.MAST_FOOT to BoneMove(Vec3(0.0, a.mastTilt, 0.0), Vec3(a.mastX, 0.0, a.mastZ)),
                Bone.TRAILER to BoneMove(Vec3(trailerPitch, trailerLean.position - a.lean, trailerTurn.position - a.turn)),
                Bone.MAST to BoneMove(Vec3(mastPitch.position, mastLean.position, 0.0), scale = Vec3(1.0, 1.0, a.mastStretch)),
                Bone.BOW to BoneMove(Vec3(0.0, bow.position, 0.0)),
                Bone.WIPER to BoneMove(Vec3(0.0, a.wiper, 0.0)),
            ),
            lids = Side.entries.associateWith(a::lids),
            lamp = a.lamp,
            lookX = a.lookX.coerceIn(-24.0, 24.0),
            lookY = a.lookY.coerceIn(-18.0, 18.0),
            mouth = Mouth(DoubleArray(a.mouth.size) { i -> a.mouth[i].takeIf { abs(it) > 1e-3 } ?: 0.0 }),
            flexX = soft(flexX.position, 0.10),
            flexY = soft(flexY.position, 0.09),
            fold = mastFold.position.coerceIn(-0.05, 1.08),
            wheels = a.wheels,
            hat = hat(a),
            props = props(),
        )
    }

    private fun hat(a: Channels): PropPose? {
        val isNight = a.nightcap > 0
        val prop = if (isNight) Prop.NIGHTCAP else worn?.prop ?: return null
        val course = if (isNight) a.nightcap else worn?.course ?: return null
        if (course <= 0 || course >= 2) return null
        val rotation = Vec3(hatPitch.position, hatLean.position + 60 * a.hatLift + a.hatTilt, 0.0)
        val tip = Vec3(0.0, (tipX.position + tipY.position).coerceIn(-34.0, 40.0), 0.0)
        val pose = when {
            course < 1 -> {
                val u = (course / 0.86).coerceIn(0.0, 1.0)
                val height = abs(cos(u.pow(1.6) * 2 * PI * 0.75)) * (1 - u).pow(1.5)
                PropPose(prop, rotation + Vec3(0.0, 14 * height, 0.0), Vec3(0.0, 0.0, 0.85 * height), (course * 7).coerceIn(0.0, 1.0), tip = tip)
            }
            course > 1 -> {
                val v = course - 1
                val at = Vec3(0.55 * v, -0.10 * v, 1.5 * v - 1.1 * v * v)
                PropPose(prop, Vec3(0.0, 260 * v, 0.0), at, 1 - smooth((v - 0.55) / 0.45), tip = tip)
            }
            else -> PropPose(prop, rotation, Vec3(0.0022 * a.hatTilt, 0.0, a.hatLift + 0.0030 * abs(a.hatTilt)), tip = tip)
        }
        return pose.takeIf { it.scale > 0.01 }
    }

    /** Les objets du geste, et ceux du geste précédent qui s'en vont. */
    private fun props(): List<PropPose> {
        val here = playing.gesture.props(playing.gesture.clock(playing.elapsed)).map { if (playing.popsIn) it.popping(playing.elapsed) else it }
        val before = previous?.takeIf { fade < 1 && it.gesture != playing.gesture } ?: return here
        val leaving = before.gesture.props(before.gesture.clock(before.elapsed)).filter { p -> here.none { it.prop == p.prop } }
        return here + leaving.map { it.scaled(1 - smooth(fade)) }
    }

    private fun PropPose.popping(age: Double) =
        if (age > 0.7) this else scaled(keys(age, 0.0, 0.001,  0.10, 0.02,  0.32, 1.12,  0.44, 0.95,  0.56, 1.02,  0.7, 1.0))

    private companion object {
        /** Le pas de la physique, en secondes. */
        const val STEP = 1.0 / 240

        fun soft(x: Double, limit: Double) = limit * tanh(x / limit)
    }
}
