package com.alertetcl.shared

import com.alertetcl.shared.design.JourneyTrack
import com.alertetcl.shared.design.TrackStop
import com.alertetcl.shared.models.LineTimetable
import com.alertetcl.shared.models.StopApproach
import com.alertetcl.shared.models.StopInfo
import com.alertetcl.shared.models.TimetableStop
import com.alertetcl.shared.models.TimetableTime
import com.alertetcl.shared.models.TimetableTrip
import com.alertetcl.shared.models.TimetableTrips
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.VehicleJourney
import com.alertetcl.shared.models.VehicleType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VehicleJourneyTest {
    // Mardi 15 septembre 2026, 14:00:00 à Paris (12:00 UTC).
    private val nowMs = 1_789_473_600_000L
    private val nowSec = nowMs / 1000

    /** Dix arrêts, de A (1) à J (10). Trois courses : 14:05 et 14:35 de A à J, 14:06 de A à D seulement. Deux minutes d'un arrêt au suivant. */
    private val timetable = LineTimetable(
        line = "49", key = "49", dir = "A", validFrom = "2026-09-14", validTo = "2026-12-01",
        stops = ('A'..'J').mapIndexed { index, name -> TimetableStop(index + 1, "Arrêt $name") },
        patterns = listOf((0..9).toList(), (0..3).toList()),
        services = listOf(listOf(0, 1, 2, 3, 4, 5, 6)),
        trips = TimetableTrips(
            listOf(
                TimetableTrip(p = 0, s = 0, t = IntArray(10) { 845 + 2 * it }),
                TimetableTrip(p = 1, s = 0, t = IntArray(4) { 846 + 2 * it }),
                TimetableTrip(p = 0, s = 0, t = IntArray(10) { 875 + 2 * it })
            )
        )
    )

    /** Le véhicule dont TCL donne l'arrêt [stop], prévu [aimed] minutes après 14:00. */
    private fun vehicle(stop: Int, aimed: Int, delay: Int = 0, isAhead: Boolean = false, destination: String? = "Arrêt J") = Vehicle(
        id = "ActIV:Vehicle:Bus:1503:LOC", latitude = 45.75, longitude = 4.83, bearing = 0.0, lineRef = "", lineName = "49", vehicleType = VehicleType.BUS,
        destination = destination, direction = "A", delay = delay, recordedAtEpoch = nowSec - 40,
        knownStop = StopInfo("ActIV:StopArea:SP:$stop:SYTRAL", "Arrêt ${'A' + stop - 1}", nowSec + aimed * 60, isAhead, isStart = stop == 1)
    )

    private fun journey(vehicle: Vehicle, at: Long = nowMs) = VehicleJourney.of(vehicle, timetable, at)

    @Test
    fun itGoesFromTheLastStopToTheEndOfItsRunWithTheHoursOfTheStopSheet() {
        // Vu à D (prévu à 14:11), trois minutes de retard : il est à E vers 14:16, et au bout vers 14:26
        val bus = vehicle(stop = 4, aimed = 11, delay = 180)
        val now = nowMs + 14 * 60_000
        val journey = journey(bus, now)
        assertEquals("Arrêt D", journey.last)
        assertEquals("Dernier arrêt atteint", journey.lastTitle(now))
        assertEquals("Arrêt E", journey.next?.name)
        assertEquals("Prochain arrêt à 14:16", journey.nextTitle(now))
        assertEquals(listOf("Arrêt F", "Arrêt G", "Arrêt H", "Arrêt I"), journey.nearest.map { it.name })
        assertEquals("Arrêt J", journey.terminus?.name)
        assertEquals("14:26", journey.terminus?.time(now))
        val onStopSheet = StopApproach.approaching(listOf(bus), timetable, listOf(7), "Arrêt G", now).single().estimatedArrivalEpoch!!
        assertEquals(TimetableTime.format(TimetableTime.serviceMinutes(onStopSheet * 1000)), journey.nearest[1].time(now))
    }

    @Test
    fun aLongRunShowsItsFirstStopsAndItsEnd() {
        val journey = journey(vehicle(stop = 2, aimed = 7))
        assertEquals(listOf("Arrêt D", "Arrêt E", "Arrêt F"), journey.nearest.map { it.name })
        assertEquals(listOf("Arrêt G", "Arrêt H", "Arrêt I"), journey.folded.map { it.name })
        assertEquals("3 autres arrêts", journey.foldedTitle)
        assertEquals("Arrêt J", journey.terminus?.name)
        // Un arrêt de moins, et tout tient
        assertEquals(emptyList(), journey(vehicle(stop = 3, aimed = 9)).folded)
    }

    @Test
    fun anHourAlreadyPastIsNotWritten() {
        val now = nowMs + 14 * 60_000
        val journey = journey(vehicle(stop = 4, aimed = 11), now)
        assertEquals("Prochain arrêt", journey.nextTitle(now))
        assertEquals("14:15", journey.nearest.first().time(now))
        assertNull(journey.nearest.first().time(now + 60_000))
    }

    @Test
    fun beforeLeavingItSaysWhenItWill() {
        // Garé au départ, quatre minutes « en avance » : il part à l'heure de sa fiche
        val bus = vehicle(stop = 1, aimed = 5, delay = -240)
        assertEquals("À l'heure", bus.delayText)
        assertEquals("4 min d'avance", vehicle(stop = 2, aimed = 7, delay = -240).delayText)
        val journey = journey(bus)
        assertEquals("Arrêt A", journey.last)
        assertEquals("Départ prévu à 14:05", journey.lastTitle(nowMs))
        assertFalse(journey.hasLeft(nowMs))
        assertEquals("Prochain arrêt à 14:07", journey.nextTitle(nowMs))
        assertEquals("Dernier arrêt atteint", journey.lastTitle(nowMs + 6 * 60_000))
        assertTrue(journey.hasLeft(nowMs + 6 * 60_000))
        // Le Navigône donne aussi son point de départ, comme l'arrêt où il va
        val boat = journey(vehicle(stop = 1, aimed = 5, isAhead = true))
        assertEquals("Arrêt A", boat.last)
        assertEquals("Arrêt B", boat.next?.name)
    }

    @Test
    fun aVehicleThatGivesTheStopItGoesToHasLeftTheOneBefore() {
        val journey = journey(vehicle(stop = 4, aimed = 11, isAhead = true))
        assertEquals("Arrêt C", journey.last)
        assertEquals("Prochain arrêt à 14:11", journey.nextTitle(nowMs))
        assertEquals("Arrêt D", journey.next?.name)
    }

    @Test
    fun theEndOfTheRunIsNamed() {
        val lastLeg = journey(vehicle(stop = 9, aimed = 21))
        assertEquals("Terminus à 14:23", lastLeg.nextTitle(nowMs))
        assertEquals("Arrêt J", lastLeg.next?.name)
        assertNull(lastLeg.terminus)
        val arrived = journey(vehicle(stop = 10, aimed = 23))
        assertEquals("Arrêt J", arrived.last)
        assertNull(arrived.next)
    }

    @Test
    fun theRunIsTheOneThatEndsWhereItGoes() {
        // À la même minute près, la course qui s'arrête à D et celle qui va au bout
        assertEquals("Arrêt D", journey(vehicle(stop = 2, aimed = 8, destination = "Arrêt D")).terminus?.name)
        assertEquals("Arrêt J", journey(vehicle(stop = 2, aimed = 8)).terminus?.name)
        assertEquals("Arrêt D", journey(vehicle(stop = 2, aimed = 8, destination = null)).terminus?.name)
    }

    @Test
    fun theLineMovesUnderTheVehicleWhenItPassesAStop() {
        val before = journey(vehicle(stop = 4, aimed = 11))
        val after = journey(vehicle(stop = 5, aimed = 13))
        assertTrue(after.follows(before))
        assertFalse(after.follows(after))
        assertFalse(journey(vehicle(stop = 6, aimed = 15)).follows(before))
        fun rings(slide: Double) = JourneyTrack(width = 400.0, after, slide).rings.map { it.x }
        // Au début, les arrêts sont là où on les voyait : le nouveau attend au-delà du bord. À la fin, celui d'avant est sorti
        assertEquals(rings(0.0), rings(1.0).take(2))
        assertTrue(rings(1.0).last() > 400)
        assertEquals(2, rings(0.0).size)
        val (behind, ahead) = JourneyTrack(width = 400.0, after, slide = 0.0).rings
        assertEquals(listOf(TrackStop.BEHIND.size, TrackStop.AHEAD.size), listOf(behind.size, ahead.size))
        assertEquals(1.0, ahead.opacity)
    }

    @Test
    fun theLineStopsWhereTheRunDoes() {
        fun track(journey: VehicleJourney) = JourneyTrack(width = 400.0, journey, slide = 0.0)
        val onItsWay = track(journey(vehicle(stop = 4, aimed = 11)))
        assertEquals(listOf(0.0, 400.0), listOf(onItsWay.start, onItsWay.end))
        val leaving = track(journey(vehicle(stop = 1, aimed = 5)))
        assertEquals(leaving.rings.first().x, leaving.start)
        val lastLeg = track(journey(vehicle(stop = 9, aimed = 21)))
        assertEquals(lastLeg.rings.last().x, lastLeg.end)
        // On ne sait pas où il va
        val unknown = track(VehicleJourney.of(vehicle(stop = 4, aimed = 11), null, nowMs))
        assertTrue(unknown.fadesAhead)
        assertEquals(1, unknown.rings.size)
    }

    @Test
    fun withoutARecognisedRunOnlyTheGivenStopIsShown() {
        fun assertOnlyTheLastStop(journey: VehicleJourney) {
            assertEquals("Arrêt D", journey.last)
            assertEquals("Dernier arrêt atteint", journey.lastTitle(nowMs))
            assertNull(journey.next)
            assertNull(journey.terminus)
            assertEquals(emptyList(), journey.nearest)
        }
        assertOnlyTheLastStop(VehicleJourney.of(vehicle(stop = 4, aimed = 11), null, nowMs))
        assertOnlyTheLastStop(journey(vehicle(stop = 4, aimed = 15)))
        assertOnlyTheLastStop(journey(vehicle(stop = 4, aimed = 11, destination = "Tarare Gare")))
        // Prévu dans plus d'une heure : ce n'est pas la course qu'il fait
        assertOnlyTheLastStop(journey(vehicle(stop = 4, aimed = 11, delay = 3600)))
        val ahead = VehicleJourney.of(vehicle(stop = 4, aimed = 11, isAhead = true), null, nowMs)
        assertNull(ahead.last)
        assertEquals("Arrêt D", ahead.next?.name)
        assertEquals("Prochain arrêt", ahead.nextTitle(nowMs))
        val unknown = VehicleJourney.of(vehicle(stop = 4, aimed = 11).copy(knownStop = null), timetable, nowMs)
        assertNull(unknown.last)
        assertNull(unknown.next)
    }
}
