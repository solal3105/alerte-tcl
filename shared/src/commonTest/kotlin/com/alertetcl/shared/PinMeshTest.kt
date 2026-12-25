package com.alertetcl.shared

import com.alertetcl.shared.vehicle3d.PinMesh
import com.alertetcl.shared.vehicle3d.VertexFormat
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PinMeshTest {
    private fun ByteArray.short(at: Int) = (this[at].toInt() and 255) or ((this[at + 1].toInt() and 255) shl 8)

    private fun position(vertex: Int) = List(3) { PinMesh.vertices.short(vertex * VertexFormat.STRIDE + VertexFormat.POSITION + 2 * it) / 65535.0 }

    private fun normal(vertex: Int): List<Double> {
        val at = vertex * VertexFormat.STRIDE + VertexFormat.NORMAL
        val bits = PinMesh.vertices.short(at) or (PinMesh.vertices.short(at + 2) shl 16)
        return List(3) { ((bits shr (10 * it) and 1023) shl 22 shr 22) / 511.0 }
    }

    private val triangles = List(PinMesh.indices.size / 6) { t -> List(3) { PinMesh.indices.short(6 * t + 2 * it) } }

    @Test
    fun itStandsOnItsTipInTheMiddleOfItsBox() {
        val points = List(PinMesh.vertices.size / VertexFormat.STRIDE) { position(it) }
        val lowest = points.minBy { it[2] }
        assertEquals(0.0, lowest[2], 1e-4)
        assertTrue(abs(lowest[0] - 0.5) < 0.02 && abs(lowest[1] - 0.5) < 0.02)
        assertEquals(0.79, points.maxOf { it[2] }, 0.01)
        assertTrue(triangles.flatten().all { it < points.size })
    }

    @Test
    fun allItsTrianglesLookOutwards() {
        for (triangle in triangles) {
            val (a, b, c) = triangle.map(::position)
            val u = List(3) { b[it] - a[it] }
            val v = List(3) { c[it] - a[it] }
            val facing = List(3) { u[(it + 1) % 3] * v[(it + 2) % 3] - u[(it + 2) % 3] * v[(it + 1) % 3] }
            val normals = triangle.map(::normal)
            val agreement = facing.indices.sumOf { i -> facing[i] * normals.sumOf { it[i] } }
            // Au sommet et à la pointe, un tour n'est qu'un point : le triangle est plat
            assertTrue(agreement > -1e-9, "$triangle : $agreement")
        }
    }
}
