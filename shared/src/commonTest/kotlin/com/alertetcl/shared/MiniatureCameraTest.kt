package com.alertetcl.shared

import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.MiniatureCamera
import com.alertetcl.shared.design.MiniatureView
import com.alertetcl.shared.geo.turn
import com.alertetcl.shared.vehicle3d.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MiniatureCameraTest {
    /** Un écran de 800 points de haut, vu par un appareil dont la distance au sol vaut une fois et demie sa hauteur. */
    private fun camera(pitch: Double, heading: Double = 0.0) = MiniatureCamera(heading, pitch, shrink = tan(pitch * PI / 180) / 1200)

    /**
     * Où l'on voit le bout d'une petite flèche partie du point où le véhicule est posé, à droite et en dessous, pour une longueur
     * d'une largeur de véhicule : [front] vers l'avant, [roof] vers le haut.
     */
    private fun MiniatureView.arrow(front: Double = 0.0, roof: Double = 0.0): Pair<Double, Double> {
        val seen = sight.camera(PIXELS, middle = 0.0).view(PIXELS.toDouble(), PIXELS.toDouble())
        val tip = Vec3(0.0, -front, roof) * TINY
        fun row(i: Int) = seen[4 * i] * tip.x + seen[4 * i + 1] * tip.y + seen[4 * i + 2] * tip.z + seen[4 * i + 3]
        val (x, y) = (1 + row(0) / row(3)) / 2 to (1 - row(1) / row(3)) / 2
        val unit = size * MapMiniature.SIDE / TINY
        return (x - 0.5) * unit to (y - MapMiniature.GROUND) * unit
    }

    private fun assertClose(expected: Pair<Double, Double>, actual: Pair<Double, Double>, tolerance: Double, message: String) =
        assertTrue(hypot(expected.first - actual.first, expected.second - actual.second) < tolerance, "$message : $actual au lieu de $expected")

    @Test
    fun onAFlatMapItIsSeenTheSameWayEverywhere() {
        val flat = camera(pitch = 0.0)
        val middle = flat.view(bearing = 90.0, 0.0, 0.0)
        assertEquals(1.0, middle.size)
        assertEquals(45.0, middle.sight.elevation, 0.1)
        assertClose(1.0 to 0.0, middle.arrow(front = 1.0), 0.001, "vers l'est, il va vers la droite de l'écran")
        assertClose(0.0 to -cos(45 * PI / 180), middle.arrow(roof = 1.0), 0.01, "son toit est au-dessus de lui")
        for ((right, up) in listOf(180.0 to 390.0, -180.0 to -390.0)) {
            val elsewhere = flat.view(bearing = 90.0, right, up)
            assertClose(middle.arrow(front = 1.0), elsewhere.arrow(front = 1.0), 1e-9, "la même image au bord de l'écran")
            assertClose(middle.arrow(roof = 1.0), elsewhere.arrow(roof = 1.0), 1e-9, "la même image au bord de l'écran")
        }
    }

    @Test
    fun itTurnsWithTheMap() {
        fun direction(bearing: Double, heading: Double) = camera(pitch = 0.0, heading).view(bearing, 0.0, 0.0).sight.direction.mod(360.0)
        assertEquals(270.0, direction(bearing = 0.0, heading = 90.0), 0.001)
        assertEquals(0.0, direction(bearing = 359.0, heading = 359.0), 0.001)
        assertEquals(2.0, direction(bearing = 1.0, heading = 359.0), 0.001)
    }

    @Test
    fun itLiesDownWithTheGroundOnceTheGroundIsAsLow() {
        val heights = (0..70 step 5).map { camera(it.toDouble()).view(0.0, 0.0, 0.0).flatness }
        assertTrue(heights.zipWithNext().all { (before, after) -> after <= before + 1e-9 }, "jamais vu de plus haut qu'à plat")
        assertEquals(sin(45 * PI / 180), heights[4], 0.01, "à vingt degrés, comme à plat")
        assertEquals(sin(30 * PI / 180), heights[12], 0.01, "à soixante, comme la chaussée")
    }

    @Test
    fun farAwayItIsSmallerAndSeenFromLower() {
        val tilted = camera(pitch = 60.0)
        val (near, middle, far) = listOf(-350.0, 0.0, 350.0).map { tilted.view(0.0, 0.0, it) }
        assertTrue(near.size > 1.4 && middle.size == 1.0 && far.size < 0.6)
        assertTrue(near.sight.elevation > middle.sight.elevation && middle.sight.elevation > far.sight.elevation)
        assertEquals(tilted.view(0.0, 0.0, 5_000.0).size, tilted.view(0.0, 0.0, 50_000.0).size, "au-delà de l'horizon, il ne disparaît pas")
    }

    @Test
    fun itStandsOnTheStreetUnderIt() {
        // Une flèche posée sur la chaussée et un poteau, vus par la carte inclinée : le véhicule est aligné sur l'une et sur l'autre
        val pitch = 60 * PI / 180
        fun onScreen(east: Double, north: Double, height: Double = 0.0): Pair<Double, Double> {
            val away = 1200 + north * sin(pitch) - height * cos(pitch)
            return 1200 * east / away to 1200 * (north * cos(pitch) + height * sin(pitch)) / away
        }
        for (east in listOf(-150.0, 0.0, 150.0)) for (north in listOf(-300.0, 0.0, 600.0)) for (bearing in 0 until 360 step 30) {
            val (x, y) = onScreen(east, north)
            fun seen(tip: Pair<Double, Double>) = (tip.first - x) / TINY to -(tip.second - y) / TINY
            val view = camera(60.0).view(bearing.toDouble(), x, y)
            val street = onScreen(east + TINY * sin(bearing * PI / 180), north + TINY * cos(bearing * PI / 180))
            assertClose(seen(street), view.arrow(front = 1.0), 0.02, "la rue vers $bearing° en ($east, $north)")
            assertClose(seen(onScreen(east, north, height = TINY)), view.arrow(roof = 1.0), 0.02, "le poteau en ($east, $north)")
        }
    }

    @Test
    fun turningAndTiltingAreSmooth() {
        val views = (0..720).map { camera(pitch = it / 12.0, heading = it / 2.0).view(bearing = 20.0, right = 100.0, up = 200.0) }
        views.zipWithNext().forEachIndexed { step, (before, after) ->
            assertClose(before.arrow(front = 1.0), after.arrow(front = 1.0), 0.02, "l'avant au pas $step")
            assertClose(before.arrow(roof = 1.0), after.arrow(roof = 1.0), 0.02, "le toit au pas $step")
            assertTrue(abs(turn(before.sight.direction, after.sight.direction)) < 1, "au pas $step")
        }
    }

    @Test
    fun whereTheMapCannotPlaceItItIsSeenAsInTheMiddle() {
        val tilted = camera(pitch = 60.0)
        val middle = tilted.view(30.0, 0.0, 0.0).sight
        assertEquals(middle, tilted.view(30.0, Double.NaN, 10.0).sight)
        assertEquals(middle, tilted.view(30.0, 10.0, Double.NEGATIVE_INFINITY).sight)
    }

    @Test
    fun theLineNumberStaysAtItsFeet() {
        val flat = camera(pitch = 0.0)
        assertTrue(flat.view(0.0, 0.0, 0.0).foot > flat.view(90.0, 0.0, 0.0).foot, "vu de dos il descend plus bas que vu de côté")
        assertEquals(flat.view(0.0, 0.0, 0.0).foot, flat.view(180.0, 0.0, 0.0).foot, 0.001)
        assertTrue(camera(60.0).view(0.0, 0.0, 300.0).foot < flat.view(0.0, 0.0, 0.0).foot / 2, "au loin, il est petit et couché")
        assertTrue((0 until 360 step 5).all { abs(flat.view(it.toDouble(), 0.0, 0.0).foot - 0.17) < 0.1 })
    }

    private companion object {
        const val PIXELS = 400
        const val TINY = 0.01
    }
}
