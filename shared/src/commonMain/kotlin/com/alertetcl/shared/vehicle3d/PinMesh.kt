package com.alertetcl.shared.vehicle3d

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * La forme du repère de position : une goutte bleue debout sur sa pointe, un rond blanc devant et un derrière. Elle tient
 * dans un cube d'une unité de côté, la pointe au milieu du dessous.
 */
object PinMesh {
    private const val HEAD = 0.235
    private const val HEAD_HEIGHT = 0.555
    private const val TIP = 0.0135
    private const val AROUND = 56
    private const val BLUE = 0x1272E8
    private const val WHITE = 0xFFFFFF

    /** Un tour de la surface : à quelle distance de l'axe, à quelle hauteur, et vers où elle regarde, en radians au-dessus de l'horizontale. */
    private class Ring(val radius: Double, val height: Double, val slope: Double)

    /** Un arc de cercle, de la pente [from] à la pente [to], en degrés. */
    private fun arc(radius: Double, from: Double, to: Double, count: Int, centerRadius: Double = 0.0, centerHeight: Double = 0.0) = List(count) { i ->
        val slope = mix(from, to, i / (count - 1.0)) * RADIANS
        Ring(centerRadius + radius * cos(slope), centerHeight + radius * sin(slope), slope)
    }

    /** La boule, puis la pointe : le côté droit de la goutte les relie, tangent aux deux. */
    private val drop = run {
        val side = -asin((HEAD - TIP) / (HEAD_HEIGHT - TIP)) / RADIANS
        arc(HEAD, 90.0, side, 26, centerHeight = HEAD_HEIGHT) + arc(TIP, side, -90.0, 5, centerHeight = TIP)
    }

    /** Un bouton qui épouse la boule, le bord arrondi, le pied enfoncé dedans ; sa hauteur part du centre de la boule. */
    private val disc = run {
        val edge = 66.5
        val (x, y) = cos(edge * RADIANS) to sin(edge * RADIANS)
        val rim = arc(HEAD + 0.0075, 90.0, edge, 9) + arc(0.0065, edge, edge - 90, 6, (HEAD + 0.001) * x, (HEAD + 0.001) * y).drop(1)
        rim + rim.last().let { Ring(it.radius - 0.012 * x, it.height - 0.012 * y, it.slope) }
    }

    private val pieces = listOf(drop, disc, disc)

    val vertices: ByteArray = VertexWriter(pieces.sumOf { it.size } * AROUND).apply {
        var vertex = 0
        pieces.forEachIndexed { piece, rings ->
            for (ring in rings) for (step in 0 until AROUND) {
                val turn = 2 * PI * step / AROUND
                val across = Vec3(cos(turn), sin(turn))
                write(vertex++, piece, across * ring.radius, ring.height, across * cos(ring.slope), sin(ring.slope))
            }
        }
    }.bytes

    val indices: ByteArray = TriangleWriter().apply {
        var first = 0
        for (rings in pieces) {
            rings(first, rings.size, AROUND)
            first += rings.size * AROUND
        }
    }.bytes

    /** La goutte est debout ; l'axe d'un rond est couché, vers nous puis, d'un demi-tour, vers l'arrière. */
    private fun VertexWriter.write(vertex: Int, piece: Int, at: Vec3, height: Double, normal: Vec3, rise: Double) {
        fun turned(across: Vec3, along: Double) = when (piece) {
            0 -> Vec3(across.x, across.y, along)
            1 -> Vec3(across.x, -along, across.y)
            else -> Vec3(-across.x, along, across.y)
        }
        val point = turned(at, height) + Vec3(0.5, 0.5, if (piece == 0) 0.0 else HEAD_HEIGHT)
        val facing = turned(normal, rise)
        listOf(point.x, point.y, point.z).forEachIndexed { axis, value -> position(vertex, axis, (value * 65535).roundToInt()) }
        listOf(facing.x, facing.y, facing.z).forEachIndexed { axis, value -> normal(vertex, axis, (value * 511).roundToInt()) }
        val color = if (piece == 0) BLUE else WHITE
        for (channel in 0 until 3) byte(vertex, VertexFormat.COLOR + channel, color shr (16 - 8 * channel) and 255)
    }
}
