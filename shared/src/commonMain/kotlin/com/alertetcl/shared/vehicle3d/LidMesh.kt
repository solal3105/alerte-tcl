package com.alertetcl.shared.vehicle3d

import kotlin.math.roundToInt

/**
 * Une paupière : une calotte dont le bord est rond. Le programme de la carte graphique la courbe d'après son ouverture,
 * donc un sommet ne dit que sa place : le long de la calotte, puis autour du bord, et sur le tour.
 */
object LidMesh {
    private const val DOME = 14
    private const val RIM = 8
    private const val AROUND = 48
    private const val RINGS = DOME + RIM

    val vertices: ByteArray = VertexWriter(RINGS * AROUND).apply {
        for (ring in 0 until RINGS) for (step in 0 until AROUND) {
            val vertex = ring * AROUND + step
            position(vertex, 0, (minOf(ring / (DOME - 1.0), 1.0) * 65535).roundToInt())
            position(vertex, 1, (maxOf(0.0, (ring - DOME + 1.0) / (RIM + 1)) * 65535).roundToInt())
            position(vertex, 2, step * 65535 / AROUND)
            for (channel in 0 until 3) byte(vertex, VertexFormat.COLOR + channel, 255)
        }
    }.bytes

    val indices: ByteArray = TriangleWriter().apply { rings(0, RINGS, AROUND, isFlipped = true) }.bytes
}

/** Écrit des triangles, trois numéros de sommet à la fois. */
internal class TriangleWriter {
    private val values = mutableListOf<Int>()
    val count: Int get() = values.size
    val bytes: ByteArray get() = ByteArray(values.size * 2).also { out -> values.forEachIndexed { i, v -> out.putShort(i * 2, v) } }

    fun triangle(a: Int, b: Int, c: Int) {
        values += a
        values += b
        values += c
    }

    /** Relie [count] anneaux fermés de [around] sommets, rangés l'un après l'autre à partir de [first]. */
    fun rings(first: Int, count: Int, around: Int, isFlipped: Boolean = false) {
        for (ring in 0 until count - 1) for (step in 0 until around) {
            val a = first + ring * around + step
            val b = first + ring * around + (step + 1) % around
            if (isFlipped) {
                triangle(a, b + around, b)
                triangle(a, a + around, b + around)
            } else {
                triangle(a, a + around, b)
                triangle(b, a + around, b + around)
            }
        }
    }
}
