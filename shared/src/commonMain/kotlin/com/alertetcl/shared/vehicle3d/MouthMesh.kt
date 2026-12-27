package com.alertetcl.shared.vehicle3d

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * La bouche, creusée dans la face : une ouverture au bord arrondi, un fond et une langue. Ses sommets se recalculent
 * quand elle change de forme.
 */
internal class MouthMesh(model: Model3D) {
    /** Une suite de triangles de [indices]. */
    class Part(val start: Int, val count: Int)

    /** Un anneau du bord : son écart au contour, sa profondeur, l'inclinaison de sa surface et sa lumière. */
    private class Ring(val out: Double, val depth: Double, val tilt: Double, val light: Double)

    private val shapes = model.mouthShapes
    private val columns = model.vehicle.mouthColumns
    private val rows = model.vehicle.mouthRows
    private val grid = columns * rows
    private val low = model.header.low
    private val scale = 65535 / model.header.extent

    private val holeAt = 0
    private val lipAt = holeAt + 2 * AROUND + grid
    private val insideAt = lipAt + LIP.size * AROUND
    private val tongueAt = insideAt + INSIDE.size * AROUND + grid
    private val writer = VertexWriter(tongueAt + TONGUE_RINGS * TONGUE_AROUND)

    val vertices: ByteArray get() = writer.bytes
    val indices: ByteArray
    val hole: Part
    val lip: Part
    val inside: Part
    val tongue: Part

    /** Augmente à chaque nouvelle forme : il faut alors renvoyer les sommets à la carte graphique. */
    var version = 0
        private set

    /** Assez ouverte pour qu'on voie la langue. */
    var isOpen = false
        private set

    private var shown: DoubleArray? = null
    private val points = FloatArray(grid * 3)
    private val normals = FloatArray(grid * 3)

    /** Le contour, en points régulièrement espacés : place, direction de la face, direction du dehors de la bouche. */
    private var edge = DoubleArray(AROUND * 3)
    private val face = DoubleArray(AROUND * 3)
    private val outward = DoubleArray(AROUND * 3)

    /** Les points de la grille qui font le tour : le bord du haut, puis celui du bas en revenant. */
    private val border = IntArray(2 * columns - 2) { if (it < columns) it * rows else (2 * columns - 2 - it) * rows + rows - 1 }

    init {
        val triangles = TriangleWriter()
        fun part(write: TriangleWriter.() -> Unit): Part {
            val start = triangles.count
            triangles.write()
            return Part(start, triangles.count - start)
        }
        hole = part { rings(holeAt, 2, AROUND); grid(holeAt + 2 * AROUND) }
        lip = part { rings(lipAt, LIP.size, AROUND) }
        inside = part { rings(insideAt, INSIDE.size, AROUND); grid(insideAt + INSIDE.size * AROUND) }
        tongue = part { rings(tongueAt, TONGUE_RINGS, TONGUE_AROUND) }
        indices = triangles.bytes
        for (vertex in 0 until tongueAt + TONGUE_RINGS * TONGUE_AROUND) for (channel in 0 until 3) writer.byte(vertex, VertexFormat.COLOR + channel, 255)
    }

    private fun TriangleWriter.grid(first: Int) {
        for (column in 0 until columns - 1) for (row in 0 until rows - 1) {
            val a = first + column * rows + row
            triangle(a, a + 1, a + rows + 1)
            triangle(a, a + rows + 1, a + rows)
        }
    }

    fun show(mouth: Mouth) {
        val weights = mouth.weights
        shown?.let { before -> if (weights.indices.all { abs(weights[it] - before[it]) < 1e-4 }) return }
        shown = weights.copyOf()
        version++
        blend(weights)
        traceEdge()
        writeRings(holeAt, HOLE)
        for (i in 0 until grid) writeGrid(holeAt + 2 * AROUND + i, i, LIFT - ABOVE_SKIN, 1.0)
        writeRings(lipAt, LIP, facesOut = true)
        writeRings(insideAt, INSIDE)
        for (i in 0 until grid) {
            // Le fond : sombre sous la lèvre du haut, plus clair vers le bas
            val down = (i % rows) / (rows - 1.0)
            val aside = abs((i / rows) / (columns - 1.0) * 2 - 1)
            writeGrid(insideAt + INSIDE.size * AROUND + i, i, DEPTH + LIFT, 0.34 + 0.62 * down * down * (3 - 2 * down) * (1 - 0.45 * aside * aside * aside))
        }
        writeTongue()
    }

    private fun blend(weights: DoubleArray) {
        val total = weights.sum()
        points.fill(0f)
        normals.fill(0f)
        shapes.forEachIndexed { s, shape ->
            val weight = (weights[s] / total).toFloat()
            if (abs(weight) > 1e-4f) for (i in points.indices) {
                points[i] += weight * shape.points[i]
                normals[i] += weight * shape.normals[i]
            }
        }
        for (i in normals.indices step 3) {
            val k = 1 / sqrt(normals[i] * normals[i] + normals[i + 1] * normals[i + 1] + normals[i + 2] * normals[i + 2])
            for (axis in 0 until 3) normals[i + axis] *= k
        }
    }

    /** Le contour, adouci pour que ses coins soient ronds dans toutes les formes. */
    private fun traceEdge() {
        val lengths = DoubleArray(border.size + 1)
        for (k in border.indices) {
            val a = border[k] * 3
            val b = border[(k + 1) % border.size] * 3
            lengths[k + 1] = lengths[k] + norm((points[a] - points[b]).toDouble(), (points[a + 1] - points[b + 1]).toDouble(), (points[a + 2] - points[b + 2]).toDouble())
        }
        var from = 0
        for (k in 0 until AROUND) {
            val at = k * lengths.last() / AROUND
            while (lengths[from + 1] < at) from++
            val w = (at - lengths[from]) / (lengths[from + 1] - lengths[from]).let { if (it == 0.0) 1.0 else it }
            val a = border[from] * 3
            val b = border[(from + 1) % border.size] * 3
            for (axis in 0 until 3) {
                edge[k * 3 + axis] = points[a + axis] * (1 - w) + points[b + axis] * w
                face[k * 3 + axis] = normals[a + axis] * (1 - w) + normals[b + axis] * w
            }
        }
        repeat(2) {
            val rough = edge
            edge = DoubleArray(rough.size) { i -> (rough[(i + rough.size - 3) % rough.size] + 2 * rough[i] + rough[(i + 3) % rough.size]) / 4 }
        }
        for (k in 0 until AROUND) {
            val g = k * 3
            val next = (k + 1) % AROUND * 3
            val before = (k + AROUND - 1) % AROUND * 3
            val x = edge[next] - edge[before]
            val y = edge[next + 1] - edge[before + 1]
            val z = edge[next + 2] - edge[before + 2]
            outward[g] = face[g + 1] * z - face[g + 2] * y
            outward[g + 1] = face[g + 2] * x - face[g] * z
            outward[g + 2] = face[g] * y - face[g + 1] * x
            val length = norm(outward[g], outward[g + 1], outward[g + 2])
            for (axis in 0 until 3) outward[g + axis] /= length
        }
    }

    /** [facesOut] : au lieu de sa lumière, le bord dit de quel côté regarde la face où il est creusé. */
    private fun writeRings(first: Int, rings: List<Ring>, facesOut: Boolean = false) = rings.forEachIndexed { i, ring ->
        val c = cos(ring.tilt)
        val s = sin(ring.tilt)
        for (k in 0 until AROUND) for (axis in 0 until 3) {
            val g = k * 3 + axis
            write(
                first + i * AROUND + k, axis,
                edge[g] + outward[g] * ring.out - face[g] * (ring.depth + LIFT),
                face[g] * c - outward[g] * s,
                if (facesOut) (face[g] + 1) / 2 else ring.light
            )
        }
    }

    private fun writeGrid(vertex: Int, from: Int, depth: Double, light: Double) {
        for (axis in 0 until 3) {
            val normal = normals[from * 3 + axis].toDouble()
            write(vertex, axis, points[from * 3 + axis] - normal * depth, normal, light)
        }
    }

    /** Un coussin posé au fond, qui n'apparaît que bouche ouverte. */
    private fun writeTongue() {
        fun middle(row: Int, axis: Int, from: FloatArray) =
            (from[((columns - 1) / 2 * rows + row) * 3 + axis] + from[(columns / 2 * rows + row) * 3 + axis]) / 2.0
        val bottom = rows - 1
        val height = middle(0, 2, points) - middle(bottom, 2, points)
        val reach = (points[(columns - 1) * rows * 3] - points[0]) / 2
        val opening = ((height - 0.060) / 0.045).coerceIn(0.0, 1.0)
        isOpen = opening > 0.02
        val rx = min(0.80 * reach, 0.076) * (0.6 + 0.4 * opening)
        val ry = DEPTH * 0.74
        val rz = min(0.42 * height, 0.70 * rx) * opening + 1e-4
        val cx = (middle(0, 0, points) + middle(bottom, 0, points)) / 2
        val cy = middle(bottom, 1, points) - middle(bottom, 1, normals) * (DEPTH + LIFT)
        val cz = middle(bottom, 2, points) + 0.10 * rz
        for (ring in 0 until TONGUE_RINGS) for (step in 0 until TONGUE_AROUND) {
            val a = ring / (TONGUE_RINGS - 1.0) * PI / 2
            val b = step / TONGUE_AROUND.toDouble() * 2 * PI
            val x = sin(a) * cos(b)
            val z = sin(a) * sin(b)
            val y = cos(a)
            val s = x / 0.20
            val furrow = exp(-s * s) * y * y
            val nx = x / rx - 2 * s / 0.20 * furrow * FURROW / rx / ry
            val ny = -y / ry
            val nz = z / rz
            val length = norm(nx, ny, nz)
            val light = 0.60 + 0.46 * y - 0.16 * max(0.0, z) * max(0.0, z)
            val vertex = tongueAt + ring * TONGUE_AROUND + step
            write(vertex, 0, cx + x * rx, nx / length, light)
            write(vertex, 1, cy - y * ry + furrow * FURROW, ny / length, light)
            write(vertex, 2, cz + z * rz, nz / length, light)
        }
    }

    private fun write(vertex: Int, axis: Int, position: Double, normal: Double, light: Double) {
        writer.position(vertex, axis, ((position - low[axis]) * scale).roundToInt())
        writer.normal(vertex, axis, (normal * 511).roundToInt())
        writer.light(vertex, axis, (sqrt(min(light, 1.0)) * 1023).roundToInt())
    }

    private companion object {
        const val AROUND = 120
        const val DEPTH = 0.021
        const val ROUNDING = 0.0050

        /** Les formes sont rangées trois millimètres devant la peau ; l'ouverture se découpe un peu devant elle. */
        const val LIFT = 0.0032
        const val ABOVE_SKIN = 0.0018
        const val TONGUE_AROUND = 26
        const val TONGUE_RINGS = 18
        const val FURROW = 0.0022

        fun rounded(degrees: Int, light: Double) =
            Ring(ROUNDING * (1 - sin(degrees * RADIANS)), ROUNDING * (1 - cos(degrees * RADIANS)), degrees * RADIANS, light)

        val HOLE = listOf(Ring(ROUNDING, -ABOVE_SKIN, 0.0, 1.0), Ring(-0.004, -ABOVE_SKIN, 0.0, 1.0))
        val LIP = listOf(Ring(ROUNDING + 0.010, 0.0, 0.0, 1.0)) + listOf(0, 10, 20, 30, 40, 50, 60, 68).map { rounded(it, 1.0) }
        val INSIDE = listOf(68, 78, 90).map { rounded(it, 0.95) } + listOf(
            Ring(0.0, DEPTH * 0.40, 90 * RADIANS, 0.78), Ring(0.0, DEPTH * 0.66, 90 * RADIANS, 0.56),
            Ring(0.0, DEPTH * 0.88, 84 * RADIANS, 0.42), Ring(-0.0022, DEPTH, 40 * RADIANS, 0.40)
        )

        fun norm(x: Double, y: Double, z: Double) = hypot(hypot(x, y), z)
    }
}
