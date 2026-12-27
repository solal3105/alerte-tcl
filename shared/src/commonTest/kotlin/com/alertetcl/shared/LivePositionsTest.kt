package com.alertetcl.shared

import com.alertetcl.shared.models.StopFinder
import com.alertetcl.shared.models.TransitStop
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.network.dto.SIRIResponse
import com.alertetcl.shared.services.SiriLiteService
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ce que l'application lit des positions de TCL. */
class LivePositionsTest {
    /** Dans le désordre, comme Grand Lyon les donne. */
    private val stops = StopFinder(
        listOf(
            TransitStop(50455, "Perrache", "", 45.7485, 4.8260, "", false),
            TransitStop(17395, "Saint-Vincent", "", 45.7690, 4.8250, "", false),
            TransitStop(17396, "Vaise - Industrie", "", 45.7847, 4.8131, "", false),
            TransitStop(11518, "Bellecour A. Poncet", "", 45.7568, 4.8338, "", false),
            TransitStop(17397, "Confluence", "", 45.7385, 4.8155, "", false)
        )
    )
    private val service = SiriLiteService(HttpClient(MockEngine { respondError(HttpStatusCode.NotFound) }))

    /**
     * @param bearing son cap, que TCL ne donne pas pour toutes ses lignes.
     * @param order le rang de [stop] dans sa course.
     */
    private fun vehicle(
        line: String, stop: Int, destination: Int, bearing: Int? = null, latitude: Double = 45.76, longitude: Double = 4.83, order: Int = 6
    ): Vehicle {
        val answer = """{"Siri":{"ServiceDelivery":{"VehicleMonitoringDelivery":[{"VehicleActivity":[{
            "RecordedAtTime":"2026-12-27T09:48:20.4867579Z","MonitoredVehicleJourney":{
            "LineRef":{"value":"ActIV:Line::$line:SYTRAL"},"DirectionRef":{"value":"inbound"},
            "DestinationRef":{"value":"ActIV:StopArea:SP:$destination:SYTRAL"},"VehicleRef":{"value":"ActIV:Vehicle:Bus:113:LOC"},
            "VehicleLocation":{"Longitude":$longitude,"Latitude":$latitude},${bearing?.let { "\"Bearing\":$it," }.orEmpty()}"Delay":"PT2M",
            "MonitoredCall":{"StopPointRef":{"value":"ActIV:StopArea:SP:$stop:SYTRAL"},"Order":$order,"AimedDepartureTime":"2026-12-27T10:00:00Z"}}}]}]}}}"""
        return service.parseVehicles(Json.decodeFromString<SIRIResponse>(answer), mapOf("7601" to "N1", "3084" to "165"), stops).single()
    }

    @Test
    fun aVehicleNamesItsStopsAsGrandLyonDoesToday() {
        val bus = vehicle("C21", stop = 11518, destination = 50455, bearing = 200)
        assertEquals("Perrache", bus.destination)
        assertEquals("Dernier arrêt atteint : Bellecour A. Poncet", bus.knownStop?.line)
        assertEquals("2 min de retard", bus.delayText)
        assertEquals(200.0, bus.bearing)
        // TCL écrit 0 le plein nord : ce n'est pas un cap inconnu
        assertEquals(360.0, vehicle("C21", stop = 11518, destination = 50455, bearing = 0).bearing)
    }

    @Test
    fun aStopGrandLyonDoesNotKnowIsNeverShownAsANumber() {
        val bus = vehicle("C21", stop = 99999, destination = 1, bearing = 200)
        assertNull(bus.destination)
        assertNull(bus.knownStop?.line)
    }

    @Test
    fun aVehicleWithoutABearingGivesTheStopItGoesTo() {
        assertEquals("Prochain arrêt : Saint-Vincent", vehicle("7601", stop = 17395, destination = 17397).knownStop?.line)
        assertEquals("Prochain arrêt : Perrache", vehicle("3084", stop = 50455, destination = 50455).knownStop?.line)
        // Un cap de 0 est écrit : ce bus-là donne son dernier arrêt
        assertEquals("Dernier arrêt atteint : Perrache", vehicle("C21", stop = 50455, destination = 11518, bearing = 0).knownStop?.line)
    }

    @Test
    fun theFirstStopOfItsRunIsKnownByItsRank() {
        assertTrue(vehicle("C21", stop = 11518, destination = 50455, bearing = 200, order = 1).knownStop!!.isStart)
        assertFalse(vehicle("C21", stop = 11518, destination = 50455, bearing = 200, order = 2).knownStop!!.isStart)
    }

    @Test
    fun aBoatAtItsQuayFacesTheOtherEndOfItsLine() {
        val boat = vehicle("7601", stop = 17396, destination = 17397, latitude = 45.7848, longitude = 4.8132)
        assertEquals(178.0, boat.bearing, absoluteTolerance = 2.0)
    }
}
