package com.alertetcl.shared

import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.StreetRoutes
import com.alertetcl.shared.geo.fastDistance2D
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StreetRoutesTest {
    private val corner = LatLng(45.76, 4.84)

    /** Un point à tant de mètres du coin de la rue, vers l'est et vers le nord. */
    private fun place(east: Double, north: Double) = LatLng(corner.latitude + north / 111_320, corner.longitude + east / 77_670)

    private fun street(vararg points: Pair<Double, Double>) = points.map { (east, north) -> place(east, north) }

    /** Une rue qui arrive de l'ouest, puis tourne vers le nord. */
    private val turning = StreetRoutes(listOf(street(-400.0 to 0.0, 0.0 to 0.0, 0.0 to 400.0)))

    @Test
    fun aVehicleTurnsAtTheCornerInsteadOfCuttingThroughTheBlock() {
        val ride = turning.ride(place(-90.0, 0.0), place(0.0, 90.0), heading = 0.0)
        val halfway = ride.at(ride.duration / 2)
        assertTrue(fastDistance2D(halfway.position, corner) < 3, "au coin de la rue à mi-chemin")
        assertEquals(45.0, halfway.bearing, 8.0)
        assertEquals(90.0, ride.at(0.0).bearing, 1.0)
        assertEquals(0.0, ride.at(ride.duration).bearing.let { minOf(it, 360 - it) }, 1.0)
    }

    @Test
    fun itNeverGoesPastTheLastKnownPosition() {
        val known = place(0.0, 90.0)
        val ride = turning.ride(place(-90.0, 0.0), known, heading = 0.0)
        assertTrue(fastDistance2D(ride.at(ride.duration).position, known) < 0.5)
        assertTrue(fastDistance2D(ride.at(1000.0).position, known) < 0.5)
        val distances = (0..40).map { fastDistance2D(ride.at(ride.duration * it / 40).position, known) }
        assertTrue(distances.zipWithNext().all { (before, after) -> after <= before + 0.01 }, "il s'en approche tout le temps")
    }

    @Test
    fun aPositionBesideTheStreetIsBroughtBackOntoIt() {
        val ride = turning.ride(place(-200.0, 12.0), place(-60.0, -9.0), heading = 0.0)
        assertTrue(fastDistance2D(ride.at(0.0).position, place(-200.0, 12.0)) < 0.5, "il part d'où on le voyait")
        assertTrue(fastDistance2D(ride.at(ride.duration).position, place(-60.0, 0.0)) < 0.5, "il finit dans la rue")
    }

    @Test
    fun itArrivesLongBeforeTheNextPosition() {
        assertEquals(10.0, turning.ride(place(-300.0, 0.0), place(-160.0, 0.0), heading = 0.0).duration, 0.1)
        assertEquals(2.0, turning.ride(place(-300.0, 0.0), place(-295.0, 0.0), heading = 0.0).duration, 0.1)
        assertEquals(12.0, turning.ride(place(-390.0, 0.0), place(0.0, 90.0), heading = 0.0).duration, 0.1)
    }

    @Test
    fun farFromItsStreetOrAfterADetourItGoesStraight() {
        val ride = turning.ride(place(-300.0, 200.0), place(-200.0, 200.0), heading = 0.0)
        assertTrue(fastDistance2D(ride.at(ride.duration / 2).position, place(-250.0, 200.0)) < 1)
        // La rue passe aux deux endroits, mais en faisant un très grand tour entre les deux
        val loop = StreetRoutes(listOf(street(0.0 to 0.0, 1000.0 to 0.0, 1000.0 to 60.0, 0.0 to 60.0)))
        val across = loop.ride(place(200.0, 0.0), place(200.0, 60.0), heading = 0.0)
        assertTrue(fastDistance2D(across.at(across.duration / 2).position, place(200.0, 30.0)) < 1)
    }

    @Test
    fun theTrackGoingItsWayIsPreferred() {
        val bothWays = StreetRoutes(listOf(street(0.0 to 0.0, 400.0 to 0.0), street(400.0 to 10.0, 0.0 to 10.0)))
        val back = bothWays.ride(place(300.0, 5.0), place(100.0, 5.0), heading = 0.0)
        assertTrue(fastDistance2D(back.at(back.duration).position, place(100.0, 10.0)) < 0.5)
        assertEquals(270.0, back.at(back.duration / 2).bearing, 1.0)
    }

    @Test
    fun theHeadingSaysWhichSideOfTheStreetItIsOn() {
        val bothWays = StreetRoutes(listOf(street(0.0 to 0.0, 400.0 to 0.0), street(400.0 to 10.0, 0.0 to 10.0)))
        val corrected = bothWays.ride(place(300.0, 5.0), place(240.0, 5.0), heading = 88.0)
        assertTrue(fastDistance2D(corrected.at(corrected.duration).position, place(240.0, 0.0)) < 0.5)
        assertEquals(90.0, corrected.at(corrected.duration / 2).bearing, 1.0, "il recule sans se retourner")
    }

    @Test
    fun aTinyMoveDoesNotTurnItAround() {
        val ride = turning.ride(place(-200.0, 3.0), place(-201.0, -4.0), heading = 90.0)
        assertTrue((0..10).all { abs(ride.at(ride.duration * it / 10).bearing - 90) < 1 })
    }

    @Test
    fun offItsStreetItFacesWhereTclSays() {
        val ride = turning.ride(place(-300.0, 200.0), place(-200.0, 200.0), heading = 60.0)
        assertEquals(60.0, ride.at(ride.duration / 2).bearing, 0.1)
    }

    @Test
    fun thePiecesOfATrackArePutBackEndToEnd() {
        val pieces = listOf(street(0.0 to 0.0, 100.0 to 0.0), street(110.0 to 0.0, 110.0 to 100.0))
        val ride = StreetRoutes(pieces).ride(place(50.0, 0.0), place(110.0, 60.0), heading = 0.0)
        assertTrue(fastDistance2D(ride.at(ride.duration / 2).position, place(110.0, 0.0)) < 0.5)
        assertTrue(fastDistance2D(ride.at(ride.duration).position, place(110.0, 60.0)) < 0.5)
    }

    @Test
    fun aLineWithoutAnyTrackGoesStraight() {
        val ride = StreetRoutes(emptyList()).ride(place(0.0, 0.0), place(100.0, 0.0), heading = 0.0)
        assertTrue(fastDistance2D(ride.at(ride.duration / 2).position, place(50.0, 0.0)) < 0.5)
    }
}
