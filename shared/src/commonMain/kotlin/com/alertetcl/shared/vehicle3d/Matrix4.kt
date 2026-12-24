package com.alertetcl.shared.vehicle3d

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal const val RADIANS = PI / 180

/** Un point, un déplacement, une échelle ou trois angles en degrés. */
internal data class Vec3(val x: Double = 0.0, val y: Double = 0.0, val z: Double = 0.0) {
    val length: Double get() = sqrt(dot(this))

    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Double) = Vec3(x * k, y * k, z * k)
    operator fun unaryMinus() = this * -1.0
    fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun normalized() = this * (1 / length)

    companion object {
        val ZERO = Vec3()
        val ONE = Vec3(1.0, 1.0, 1.0)
    }
}

/** Matrice 4 × 4 rangée par lignes, affine sauf pour l'appareil photo ([Camera3D]). */
internal class Matrix4(val values: DoubleArray) {
    val translation: Vec3 get() = Vec3(values[3], values[7], values[11])

    operator fun get(index: Int) = values[index]

    operator fun times(o: Matrix4): Matrix4 {
        val out = DoubleArray(16)
        for (i in 0 until 4) for (j in 0 until 4) {
            var sum = 0.0
            for (k in 0 until 4) sum += values[i * 4 + k] * o.values[k * 4 + j]
            out[i * 4 + j] = sum
        }
        return Matrix4(out)
    }

    fun transform(p: Vec3) = Vec3(
        values[0] * p.x + values[1] * p.y + values[2] * p.z + values[3],
        values[4] * p.x + values[5] * p.y + values[6] * p.z + values[7],
        values[8] * p.x + values[9] * p.y + values[10] * p.z + values[11]
    )

    /** L'inverse d'une matrice affine. */
    fun inverse(): Matrix4 {
        val (a, b, c, tx) = values
        val d = values[4]; val e = values[5]; val f = values[6]; val ty = values[7]
        val g = values[8]; val h = values[9]; val i = values[10]; val tz = values[11]
        val k = 1 / (a * (e * i - f * h) + b * (f * g - d * i) + c * (d * h - e * g))
        val r = doubleArrayOf(
            (e * i - f * h) * k, (c * h - b * i) * k, (b * f - c * e) * k,
            (f * g - d * i) * k, (a * i - c * g) * k, (c * d - a * f) * k,
            (d * h - e * g) * k, (b * g - a * h) * k, (a * e - b * d) * k
        )
        return Matrix4(
            doubleArrayOf(
                r[0], r[1], r[2], -(r[0] * tx + r[1] * ty + r[2] * tz),
                r[3], r[4], r[5], -(r[3] * tx + r[4] * ty + r[5] * tz),
                r[6], r[7], r[8], -(r[6] * tx + r[7] * ty + r[8] * tz),
                0.0, 0.0, 0.0, 1.0
            )
        )
    }

    companion object {
        /** Mise à l'échelle, puis rotation (degrés, autour de x, puis de y, puis de z), puis déplacement. */
        fun of(rotation: Vec3 = Vec3.ZERO, translation: Vec3 = Vec3.ZERO, scale: Vec3 = Vec3.ONE): Matrix4 {
            val ca = cos(rotation.x * RADIANS); val sa = sin(rotation.x * RADIANS)
            val cb = cos(rotation.y * RADIANS); val sb = sin(rotation.y * RADIANS)
            val cc = cos(rotation.z * RADIANS); val sc = sin(rotation.z * RADIANS)
            return Matrix4(
                doubleArrayOf(
                    cc * cb * scale.x, (cc * sb * sa - sc * ca) * scale.y, (cc * sb * ca + sc * sa) * scale.z, translation.x,
                    sc * cb * scale.x, (sc * sb * sa + cc * ca) * scale.y, (sc * sb * ca - cc * sa) * scale.z, translation.y,
                    -sb * scale.x, cb * sa * scale.y, cb * ca * scale.z, translation.z,
                    0.0, 0.0, 0.0, 1.0
                )
            )
        }
    }
}

/** 0 avant [from], 1 après [to], en S entre les deux. */
internal fun smoothstep(from: Double, to: Double, x: Double): Double {
    val t = ((x - from) / (to - from)).coerceIn(0.0, 1.0)
    return t * t * (3 - 2 * t)
}

internal fun mix(a: Double, b: Double, k: Double) = a + (b - a) * k
