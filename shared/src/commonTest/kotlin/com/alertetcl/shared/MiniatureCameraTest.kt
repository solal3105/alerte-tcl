package com.alertetcl.shared

import com.alertetcl.shared.design.MiniatureCamera
import com.alertetcl.shared.design.MiniaturePicture
import com.alertetcl.shared.design.MiniatureView
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.StageLight
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MiniatureCameraTest {
    /** Un écran de 800 points de haut, vu par un appareil dont la distance au sol vaut une fois et demie sa hauteur. */
    private fun camera(pitch: Double, heading: Double = 0.0) = MiniatureCamera(heading, pitch, shrink = tan(pitch * PI / 180) / 1200)

    private fun MiniatureView.picture(shown: MiniaturePicture? = null) = picture(VehicleModel.BUS, StageLight.DAY, side = 91.0, density = 3.0, shown = shown)

    /** Où tombe, à l'écran, un point de l'image de ce véhicule, y vers le bas. */
    private fun MiniatureView.place(picture: MiniaturePicture, x: Double, y: Double) = stretch(picture).let { it.a * x + it.c * y to it.b * x + it.d * y }

    /** Où tombe l'avant du véhicule, à une largeur de son milieu. */
    private fun MiniatureView.front(picture: MiniaturePicture): Pair<Double, Double> {
        val direction = picture.direction * PI / 180
        return place(picture, sin(direction), -cos(direction) * sin(picture.elevation * PI / 180))
    }

    private fun assertClose(expected: Pair<Double, Double>, actual: Pair<Double, Double>, tolerance: Double, message: String? = null) =
        assertTrue(hypot(expected.first - actual.first, expected.second - actual.second) < tolerance, "${message.orEmpty()} : $actual au lieu de $expected")

    @Test
    fun onAFlatMapTheyAreAllSeenTheSameWay() {
        val flat = camera(pitch = 0.0)
        for ((right, up) in listOf(0.0 to 0.0, 180.0 to 390.0, -180.0 to -390.0)) {
            val view = flat.view(bearing = 90.0, right, up)
            val picture = view.picture()
            assertEquals(90 to 45, picture.direction to picture.elevation)
            assertEquals(1.0, view.size)
            assertClose(1.0 to 0.0, view.place(picture, 1.0, 0.0), 0.001)
            assertClose(0.0 to 1.0, view.place(picture, 0.0, 1.0), 0.001)
        }
    }

    @Test
    fun theyTurnWithTheMap() {
        assertEquals(270, camera(pitch = 0.0, heading = 90.0).view(bearing = 0.0, 0.0, 0.0).picture().direction)
        assertEquals(0, camera(pitch = 0.0, heading = 359.0).view(bearing = 359.0, 0.0, 0.0).picture().direction)
        assertEquals(0, camera(pitch = 0.0).view(bearing = 359.0, 0.0, 0.0).picture().direction)
    }

    @Test
    fun theyLieDownWithTheGroundOnceItIsAsLowAsThem() {
        val heights = (0..70 step 5).map { camera(it.toDouble()).view(0.0, 0.0, 0.0).flatness }
        assertTrue(heights.zipWithNext().all { (before, after) -> after <= before + 1e-9 }, "jamais vus de plus haut qu'à plat")
        assertEquals(sin(45 * PI / 180), heights[4], 0.01, "à vingt degrés, comme à plat")
        assertEquals(sin(30 * PI / 180), heights[12], 0.01, "à soixante, comme la chaussée")
        assertEquals(30, camera(60.0).view(0.0, 0.0, 0.0).picture().elevation)
    }

    @Test
    fun farAwayTheyAreSmallerAndSeenFromLower() {
        val tilted = camera(pitch = 60.0)
        val (near, middle, far) = listOf(-350.0, 0.0, 350.0).map { tilted.view(0.0, 0.0, it) }
        assertTrue(near.size > 1.4 && middle.size == 1.0 && far.size < 0.6)
        assertTrue(near.picture().elevation > middle.picture().elevation && middle.picture().elevation > far.picture().elevation)
        assertTrue(near.picture().pixels > far.picture().pixels, "une image de loin est plus petite")
        assertEquals(tilted.view(0.0, 0.0, 5_000.0).size, tilted.view(0.0, 0.0, 50_000.0).size, "au-delà de l'horizon, ils ne disparaissent pas")
    }

    @Test
    fun theyFollowTheStreetUnderThem() {
        // Deux points d'une rue, vus par la carte inclinée : la miniature qui y roule est dans leur alignement
        val pitch = 60 * PI / 180
        fun onScreen(east: Double, north: Double): Pair<Double, Double> {
            val away = 1200 + north * sin(pitch)
            return 1200 * east / away to 1200 * north * cos(pitch) / away
        }
        for (east in listOf(-150.0, 0.0, 150.0)) for (north in listOf(-300.0, 0.0, 600.0)) for (bearing in 0 until 360 step 30) {
            val (x, y) = onScreen(east, north)
            val (nextX, nextY) = onScreen(east + 0.01 * sin(bearing * PI / 180), north + 0.01 * cos(bearing * PI / 180))
            val view = camera(60.0).view(bearing.toDouble(), x, y)
            val picture = view.picture()
            assertClose((nextX - x) * 100 to -(nextY - y) * 100, view.front(picture), 0.05, "$bearing° en ($east, $north)")
        }
    }

    @Test
    fun turningAndTiltingAreSmooth() {
        var shown: MiniaturePicture? = null
        var before: Pair<Double, Double>? = null
        val pictures = mutableSetOf<MiniaturePicture>()
        for (step in 0..720) {
            val view = camera(pitch = step / 12.0, heading = step / 2.0).view(bearing = 20.0, right = 100.0, up = 200.0)
            val picture = view.picture(shown)
            val front = view.front(picture)
            before?.let { assertClose(it, front, 0.06, "au pas $step") }
            before = front
            shown = picture
            pictures += picture
        }
        assertTrue(pictures.size < 100, "peu d'images suffisent")
    }

    @Test
    fun withoutStretchingTheImageAtLeastTurns() {
        for (bearing in 0..90) for ((right, up) in listOf(0.0 to 0.0, -150.0 to 300.0, 150.0 to -300.0)) {
            val view = camera(pitch = 50.0).view(bearing.toDouble(), right, up)
            val picture = view.picture()
            val stretch = view.stretch(picture)
            val turn = stretch.turn * PI / 180
            val direction = picture.direction * PI / 180
            val (x, y) = sin(direction) to -cos(direction) * sin(picture.elevation * PI / 180)
            val front = stretch.scale * (cos(turn) * x - sin(turn) * y) to stretch.scale * (sin(turn) * x + cos(turn) * y)
            assertClose(view.front(picture), front, 0.09, "$bearing° en ($right, $up)")
        }
    }

    @Test
    fun aPictureFarFromTheViewStaysNice() {
        for (pitch in listOf(0.0, 30.0, 60.0)) for (bearing in 0 until 360 step 10) {
            val view = camera(pitch).view(bearing.toDouble(), 80.0, 100.0)
            val exact = view.picture()
            fun thinness(gap: Int) = view.stretch(exact.copy(direction = (exact.direction + gap).mod(360))).run {
                // Le plus court des deux axes de l'ellipse que devient un cercle
                val (sum, area) = (a * a + b * b + c * c + d * d) to abs(a * d - b * c)
                (sqrt(sum + 2 * area) - sqrt((sum - 2 * area).coerceAtLeast(0.0))) / 2 / view.size
            }
            assertTrue((-180..180 step 5).all { thinness(it) > 0.4 }, "$bearing° sur une carte inclinée à $pitch° : ${(-180..180 step 5).minOf(::thinness)}")
        }
    }

    @Test
    fun aVehicleWaitsForItsNextPictureWithoutAJolt() {
        val flat = camera(pitch = 0.0)
        val shown = flat.view(90.0, 0.0, 0.0).picture()
        val fronts = (90..260).map { flat.view(it.toDouble(), 0.0, 0.0).front(shown) }
        fronts.zipWithNext().forEach { (before, after) -> assertClose(before, after, 0.03) }
        assertClose(fronts[25], fronts[90], 0.01, "il ne tourne plus")
    }

    @Test
    fun whereTheMapCannotPlaceThemTheyAreSeenAsInTheMiddle() {
        val tilted = camera(pitch = 60.0)
        val middle = tilted.view(30.0, 0.0, 0.0).picture()
        assertEquals(middle, tilted.view(30.0, Double.NaN, 10.0).picture())
        assertEquals(middle, tilted.view(30.0, 10.0, Double.NEGATIVE_INFINITY).picture())
    }

    @Test
    fun anImageKeepsUntilTheNextOneIsClearlyBetter() {
        val flat = camera(pitch = 0.0)
        val shown = flat.view(90.0, 0.0, 0.0).picture()
        assertEquals(90, flat.view(93.5, 0.0, 0.0).picture(shown).direction)
        assertEquals(95, flat.view(93.5, 0.0, 0.0).picture().direction)
        assertEquals(95, flat.view(94.5, 0.0, 0.0).picture(shown).direction)
        assertEquals(4.5, flat.view(94.5, 0.0, 0.0).gap(shown), 0.01)
        assertEquals(10.0, flat.view(350.0, 0.0, 0.0).gap(flat.view(0.0, 0.0, 0.0).picture()), 0.01)
    }

    @Test
    fun theLineNumberStaysAtTheirFeet() {
        val flat = camera(pitch = 0.0)
        assertTrue(flat.view(0.0, 0.0, 0.0).foot > flat.view(90.0, 0.0, 0.0).foot, "vu de dos il descend plus bas que vu de côté")
        assertEquals(flat.view(0.0, 0.0, 0.0).foot, flat.view(180.0, 0.0, 0.0).foot, 0.001)
        assertTrue(camera(60.0).view(0.0, 0.0, 300.0).foot < flat.view(0.0, 0.0, 0.0).foot / 2, "au loin, il est petit et couché")
        assertTrue((0 until 360 step 5).all { abs(flat.view(it.toDouble(), 0.0, 0.0).foot - 0.17) < 0.1 })
    }
}
