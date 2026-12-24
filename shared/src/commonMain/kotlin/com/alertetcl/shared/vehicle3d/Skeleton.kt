package com.alertetcl.shared.vehicle3d

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** Place chaque os d'un modèle d'après une [Pose]. */
internal class Skeleton(bones: List<BoneRest>, private val sizes: ModelSizes, private val axles: List<Axle>) {
    /** Un os au repos : sa place dans le véhicule, et l'os qui le porte. */
    class BoneRest(val bone: Bone, val parent: Bone?, val rest: Matrix4)

    /** Une paire de roues, à la distance [y] du milieu, portée par [bone]. */
    class Axle(val bone: Bone, val y: Double)

    /** Une roue placée ; à droite c'est la même, en miroir. */
    class Wheel(val matrix: Matrix4, val isMirrored: Boolean)

    private val ordered = bones
    private val rest = bones.associate { it.bone to it.rest }
    private val inverseRest = rest.mapValues { it.value.inverse() }
    private val local = bones.associate { it.bone to (it.parent?.let { p -> inverseRest.getValue(p) * it.rest } ?: it.rest) }
    private val ground = Matrix4.of(translation = Vec3(0.0, 0.0, -sizes.ground))

    fun restOf(bone: Bone): Matrix4 = rest.getValue(bone)

    /** La matrice de chaque os. */
    fun place(pose: Pose): Map<Bone, Matrix4> {
        val moves = pose.bones.toMutableMap()
        if (pose.fold != 0.0) {
            val bow = moves[Bone.BOW] ?: BoneMove()
            moves[Bone.BOW] = bow.copy(translation = bow.translation - Vec3(0.0, 0.0, 0.180 * sign(pose.fold) * abs(pose.fold).pow(1.1)))
        }
        val moved = HashMap<Bone, Matrix4>()
        for (bone in ordered) {
            val at = local.getValue(bone.bone)
            moved[bone.bone] = moves[bone.bone]?.let { at * Matrix4.of(it.rotation, it.translation, it.scale) } ?: at
        }
        placeMastArms(moves[Bone.BOW] ?: BoneMove(), pose.fold, moved)
        for (side in Side.entries) placeEye(pose, side, moved)
        val placed = HashMap<Bone, Matrix4>()
        for (bone in ordered) placed[bone.bone] = (bone.parent?.let(placed::getValue) ?: ground) * moved.getValue(bone.bone)
        return placed
    }

    /**
     * L'archet traîne derrière ses bras : chacun s'allonge ou se raccourcit, comme un piston, pour que sa rotule
     * reste dedans.
     */
    private fun placeMastArms(bow: BoneMove, fold: Double, moved: MutableMap<Bone, Matrix4>) {
        val tilt = bow.rotation.y * RADIANS
        if (fold == 0.0 && tilt == 0.0) return
        for ((bone, s) in listOf(Bone.ARM_LEFT to 1, Bone.ARM_RIGHT to -1)) {
            val a = 0.44202 * s
            val b = 0.89700
            val angle = 46 * s * fold * RADIANS
            val reach = ARM_LENGTH * (1 - 0.185 * fold.coerceIn(0.0, 1.2))
            val arm = local.getValue(bone)
            val top = local.getValue(Bone.BOW)
            val cx = top[3] + bow.translation.x
            val cz = top[11] + bow.translation.z
            val x = s * minOf(s * (arm[3] + reach * (a * cos(angle) + b * sin(angle)) - cx), 0.243)
            val z = arm[11] + ARM_LENGTH * b - top[11]
            val u = cx + x * cos(tilt) + z * sin(tilt) - arm[3]
            val v = cz + z * cos(tilt) - x * sin(tilt) - arm[11]
            val k = 1 - hypot(u, v) / ARM_LENGTH
            val stretch = Matrix4(
                doubleArrayOf(
                    1 - k * a * a, 0.0, -k * a * b, 0.0,
                    0.0, 1.0, 0.0, 0.0,
                    -k * a * b, 0.0, 1 - k * b * b, 0.0,
                    0.0, 0.0, 0.0, 1.0
                )
            )
            moved[bone] = arm * (Matrix4.of(rotation = Vec3(0.0, (atan2(u, v) - atan2(a, b)) / RADIANS, 0.0)) * stretch)
        }
    }

    private fun placeEye(pose: Pose, side: Side, moved: MutableMap<Bone, Matrix4>) {
        val lids = pose.lids.getValue(side)
        moved[side.eye] = local.getValue(side.eye) * turned(pose.lookX, pose.lookY)
        moved[side.upperLid] = local.getValue(side.upperLid) * (
            Matrix4.of(rotation = Vec3(0.0, side.sign * lids.slant, 0.0)) *
                Matrix4.of(rotation = Vec3(-(lids.upper + lids.upperDome - 90), 0.0, 0.0))
            )
        moved[side.lowerLid] = local.getValue(side.lowerLid) * Matrix4.of(rotation = Vec3(180 - lids.lower + (lids.lowerDome - 90), 0.0, 0.0))
    }

    private fun turned(x: Double, y: Double) = Matrix4.of(rotation = Vec3(-y, 0.0, 0.0)) * Matrix4.of(rotation = Vec3(0.0, 0.0, x))

    /** Chaque phare se tourne un peu vers l'appareil photo : les deux convergent, et il regarde la personne. */
    fun lookAt(eye: Vec3, pose: Pose, placed: Map<Bone, Matrix4>): Map<Bone, Matrix4> {
        fun toward(rest: Double, slope: Double, limit: Double) = (rest + 10 * slope).coerceIn(-limit, limit) - rest
        return placed + Side.entries.associate { side ->
            val m = placed.getValue(side.eye)
            val d = eye - m.translation
            val x = m[0] * d.x + m[4] * d.y + m[8] * d.z
            val y = m[1] * d.x + m[5] * d.y + m[9] * d.z
            val z = m[2] * d.x + m[6] * d.y + m[10] * d.z
            val flat = hypot(x, y).takeIf { it > 0 } ?: 1.0
            side.eye to m * turned(toward(pose.lookX, x / flat, 24.0), toward(pose.lookY, z / hypot(flat, z), 18.0))
        }
    }

    /** Ce qui déplace un sommet rangé dans le repère du véhicule au repos. */
    fun skin(bone: Bone, placed: Map<Bone, Matrix4>): Matrix4 = placed.getValue(bone) * inverseRest.getValue(bone)

    /** Taille de la lampe d'un phare : elle s'éteint quand les paupières se ferment. */
    fun lampSize(pose: Pose, side: Side): Double {
        val lids = pose.lids.getValue(side)
        return smoothstep(13.0, 34.0, lids.upper - lids.lower) * pose.lamp
    }

    /** [Pose.wheels] compte en degrés des petites roues du tram, quel que soit le véhicule. */
    fun wheels(pose: Pose, placed: Map<Bone, Matrix4>): List<Wheel> {
        val turn = Vec3(pose.wheels * TRAM_WHEEL / sizes.wheel, 0.0, 0.0)
        return axles.flatMap { axle ->
            val carried = skin(axle.bone, placed)
            Side.entries.map { side ->
                val at = Vec3(-side.sign * sizes.wheelX, axle.y, sizes.axleZ)
                Wheel(carried * Matrix4.of(turn, at) * Matrix4.of(scale = Vec3(-side.sign.toDouble(), 1.0, 1.0)), side == Side.LEFT)
            }
        }
    }

    companion object {
        /** Du pied d'un bras de l'antenne à sa rotule, dans l'archet. */
        private const val ARM_LENGTH = 0.318
        internal const val TRAM_WHEEL = 0.084

        /** Degrés dont tournent les roues pour avancer de [distance]. */
        internal fun rolled(distance: Double) = distance / TRAM_WHEEL * 180 / PI
    }
}
