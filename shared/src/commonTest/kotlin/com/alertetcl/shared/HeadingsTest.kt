package com.alertetcl.shared

import com.alertetcl.shared.geo.Headings
import com.alertetcl.shared.geo.LatLng
import kotlin.test.Test
import kotlin.test.assertEquals

class HeadingsTest {
    private val headings = Headings()

    /** À tant de mètres vers l'est et vers le nord de la place Bellecour. */
    private fun at(east: Double, north: Double) = LatLng(45.7578 + north / 111_320, 4.8320 + east / 77_680)

    private fun of(place: LatLng, vararg goals: LatLng) = headings.of("bus", place, goals.toList())

    @Test
    fun aVehicleSeenForTheFirstTimeFacesItsNextStop() {
        assertEquals(90.0, of(at(0.0, 0.0), at(300.0, 0.0), at(0.0, 900.0)), absoluteTolerance = 0.5)
    }

    @Test
    fun atAStopItFacesTheEndOfItsLine() {
        assertEquals(180.0, of(at(0.0, 0.0), at(15.0, 0.0), at(0.0, -900.0)), absoluteTolerance = 0.5)
    }

    @Test
    fun thenItFacesTheWayItMoved() {
        of(at(0.0, 0.0), at(300.0, 0.0))
        assertEquals(45.0, of(at(100.0, 100.0), at(300.0, 0.0)), absoluteTolerance = 0.5)
        assertEquals(270.0, of(at(20.0, 100.0), at(300.0, 0.0)), absoluteTolerance = 0.5)
    }

    @Test
    fun whileItStandsStillTheNoiseOfItsPositionsDoesNotTurnIt() {
        of(at(0.0, 0.0), at(300.0, 0.0))
        of(at(0.0, 200.0), at(300.0, 0.0))
        for (noise in listOf(-3.0, 4.0, -8.0, 12.0)) assertEquals(0.0, turnedFromNorth(of(at(noise, 200.0 - noise), at(300.0, 0.0))), absoluteTolerance = 0.5)
        // Il repart au pas : ses petits déplacements s'ajoutent
        of(at(0.0, 190.0), at(300.0, 0.0))
        assertEquals(180.0, of(at(0.0, 175.0), at(300.0, 0.0)), absoluteTolerance = 0.5)
    }

    @Test
    fun aPositionThatDatesFromAnotherRunSaysNothing() {
        of(at(0.0, 0.0), at(300.0, 0.0))
        assertEquals(180.0, of(at(0.0, 5000.0), at(0.0, 4500.0)), absoluteTolerance = 0.5)
    }

    @Test
    fun withNothingToGoByItStaysUnknown() {
        assertEquals(0.0, of(at(0.0, 0.0)))
        // Les arrêts du réseau viennent d'arriver
        assertEquals(90.0, of(at(2.0, 0.0), at(300.0, 0.0)), absoluteTolerance = 0.5)
    }

    @Test
    fun dueNorthIsAHeadingLikeAnother() {
        assertEquals(listOf(360.0, 360.0, 270.0, 90.0), listOf(0.0, 360.0, -90.0, 450.0).map { Headings.known(it) })
        assertEquals(360.0, of(at(0.0, 0.0), at(0.0, 300.0)))
    }

    /** 359,9 degrés est aussi près du nord que 0,1. */
    private fun turnedFromNorth(bearing: Double) = if (bearing > 180) bearing - 360 else bearing
}
