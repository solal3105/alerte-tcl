package com.alertetcl.shared

import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.StreetRoutes
import com.alertetcl.shared.geo.fastDistance2D
import com.alertetcl.shared.models.AnimatedVehicle
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.VehicleType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnimatedVehicleTest {
    private val start = LatLng(45.76, 4.84)

    /** Le bus reçu à tant de mètres du départ, vers l'est et vers le nord. */
    private fun bus(east: Double, north: Double = 0.0, bearing: Double = 90.0) = place(east, north).let { at ->
        Vehicle("ActIV:Vehicle:Bus:1512:LOC", at.latitude, at.longitude, bearing, "ActIV:Line::38:SYTRAL", "38", VehicleType.BUS, "Part-Dieu", delay = 0)
    }

    private fun place(east: Double, north: Double) = LatLng(start.latitude + north / 111_320, start.longitude + east / 77_670)

    private fun AnimatedVehicle.isAt(east: Double, north: Double, now: Double) = fastDistance2D(placeAt(now).position, place(east, north)) < 0.5

    @Test
    fun itSlidesStraightToItsNewPosition() {
        val vehicle = AnimatedVehicle(bus(0.0), now = 100.0)
        assertFalse(vehicle.isMoving(100.0), "il vient d'apparaître, à sa place")
        vehicle.updateWith(bus(80.0, bearing = 30.0), streets = null, now = 110.0)
        assertTrue(vehicle.isAt(0.0, 0.0, now = 110.0))
        assertTrue(vehicle.isMoving(114.0) && !vehicle.isAt(80.0, 0.0, now = 112.0))
        assertTrue(vehicle.isAt(80.0, 0.0, now = 115.0) && !vehicle.isMoving(115.0))
        assertEquals(30.0, vehicle.placeAt(115.0).bearing)
    }

    @Test
    fun aPositionReceivedOnTheWayTakesOverFromWhereItIs() {
        val vehicle = AnimatedVehicle(bus(0.0), now = 0.0)
        vehicle.updateWith(bus(80.0), streets = null, now = 0.0)
        val here = vehicle.placeAt(2.0).position
        vehicle.updateWith(bus(150.0), streets = null, now = 2.0)
        assertTrue(fastDistance2D(vehicle.placeAt(2.0).position, here) < 0.1, "il ne saute pas")
        assertTrue(vehicle.isAt(150.0, 0.0, now = 7.0))
    }

    @Test
    fun aTremblingGpsDoesNotMoveItAndAnImpossibleMoveIsNotShown() {
        val vehicle = AnimatedVehicle(bus(0.0), now = 0.0)
        vehicle.updateWith(bus(0.6), streets = null, now = 10.0)
        assertFalse(vehicle.isMoving(10.0))
        vehicle.updateWith(bus(900.0), streets = null, now = 20.0)
        assertTrue(vehicle.isAt(900.0, 0.0, now = 20.0), "il y est tout de suite")
    }

    @Test
    fun itFollowsTheStreetsWhenTheMapShowsThem() {
        val corner = StreetRoutes(listOf(listOf(place(-200.0, 0.0), place(0.0, 0.0), place(0.0, 200.0))))
        val vehicle = AnimatedVehicle(bus(-90.0), now = 0.0)
        vehicle.updateWith(bus(0.0, 90.0, bearing = 0.0), corner, now = 10.0)
        val passesTheCorner = generateSequence(10.0) { it + 0.1 }.takeWhile { vehicle.isMoving(it) }.any { vehicle.isAt(0.0, 0.0, it) }
        assertTrue(passesTheCorner)
        assertTrue(vehicle.isAt(0.0, 90.0, now = 30.0))
    }

    @Test
    fun itTurnsAroundQuickly() {
        val street = StreetRoutes(listOf(listOf(place(-200.0, 0.0), place(200.0, 0.0))))
        for (streets in listOf(null, street)) {
            val vehicle = AnimatedVehicle(bus(0.0, bearing = 80.0), now = 0.0)
            vehicle.updateWith(bus(-30.0, bearing = 270.0), streets, now = 10.0)
            assertEquals(80.0, vehicle.placeAt(10.0).bearing, 0.01, "il ne saute pas")
            val bearings = (0..8).map { vehicle.placeAt(10 + it / 10.0).bearing }
            assertTrue(bearings.zipWithNext().all { (before, after) -> after < before || after > 270 }, "au plus court : $bearings")
            assertEquals(270.0, vehicle.placeAt(11.0).bearing, 0.01)
        }
    }

    @Test
    fun aHeadingItDoesNotKnowIsNotReachedStepByStep() {
        val vehicle = AnimatedVehicle(bus(0.0, bearing = 0.0), now = 0.0)
        vehicle.updateWith(bus(30.0, bearing = 200.0), streets = null, now = 10.0)
        assertEquals(200.0, vehicle.placeAt(10.0).bearing)
        vehicle.updateWith(bus(60.0, bearing = 0.0), streets = null, now = 20.0)
        assertEquals(0.0, vehicle.placeAt(20.0).bearing)
        // À quai, son cap n'est parfois connu qu'une fois les arrêts chargés : il le prend sans attendre d'avancer
        vehicle.updateWith(bus(60.0, bearing = 120.0), streets = null, now = 40.0)
        assertEquals(120.0, vehicle.placeAt(40.0).bearing)
    }

    @Test
    fun itStaysAWhileWithoutNews() {
        val vehicle = AnimatedVehicle(bus(0.0), now = 0.0)
        vehicle.updateWith(bus(40.0), streets = null, now = 10.0)
        assertFalse(vehicle.isStale(34.0))
        assertTrue(vehicle.isStale(36.0))
    }
}
