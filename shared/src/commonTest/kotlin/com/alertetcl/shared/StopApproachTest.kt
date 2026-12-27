package com.alertetcl.shared

import com.alertetcl.shared.models.LineTimetable
import com.alertetcl.shared.models.StopApproach
import com.alertetcl.shared.models.StopInfo
import com.alertetcl.shared.models.TimetableStop
import com.alertetcl.shared.models.TimetableTrip
import com.alertetcl.shared.models.TimetableTrips
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.VehicleType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StopApproachTest {
    // Mardi 15 septembre 2026, 14:00:00 à Paris (12:00 UTC).
    private val nowMs = 1_789_473_600_000L
    private val nowSec = nowMs / 1000

    /** Ligne C12 sens A : Perrache (10) → Bellecour (11, quais 11 et 12) → Guillotière (13) → Saxe (14). */
    private val timetable = LineTimetable(
        line = "C12", key = "C12", dir = "A", validFrom = "2026-09-14", validTo = "2026-12-01",
        stops = listOf(TimetableStop(10, "Perrache"), TimetableStop(11, "Bellecour"), TimetableStop(12, "Bellecour"),
            TimetableStop(13, "Guillotière"), TimetableStop(14, "Saxe")),
        patterns = listOf(listOf(0, 1, 3, 4), listOf(0, 2, 3, 4)),
        services = listOf(listOf(0, 1, 2, 3, 4, 5, 6)),
        // 14:05 à Perrache, 14:10 à Bellecour, 14:14 à Guillotière, 14:20 à Saxe ; puis une course à 14:35.
        trips = TimetableTrips(
            listOf(
                TimetableTrip(p = 0, s = 0, t = intArrayOf(845, 850, 854, 860)),
                TimetableTrip(p = 1, s = 0, t = intArrayOf(875, 880, 884, 890))
            )
        )
    )

    private fun vehicle(id: String, lastStopId: Int, aimedAtSec: Long?, delay: Int = 0, direction: String = "A", line: String = "C12", isAhead: Boolean = false) = Vehicle(
        id = id, latitude = 45.75, longitude = 4.83, bearing = 0.0, lineRef = "", lineName = line, vehicleType = VehicleType.BUS,
        destination = "Saxe", direction = direction, delay = delay, recordedAtEpoch = nowSec - 40,
        knownStop = StopInfo("ActIV:StopArea:SP:$lastStopId:SYTRAL", aimedTimeEpoch = aimedAtSec, isAhead = isAhead)
    )

    @Test
    fun aRecognisedTripGivesTheStopCountAndAnArrivalCorrectedByTheDelay() {
        // Dernier arrêt atteint Perrache (départ prévu 14:05), 2 min de retard : à Guillotière, 14:14 + 2 min,
        // Bellecour restant entre les deux.
        val bus = vehicle("bus-1", lastStopId = 10, aimedAtSec = nowSec + 5 * 60, delay = 120)
        val result = StopApproach.approaching(listOf(bus), timetable, stopIds = listOf(13), stopName = "Guillotière", nowEpochMs = nowMs)
        assertEquals(1, result.size)
        val approach = result[0]
        assertEquals(1, approach.stopsBefore)
        assertEquals("Perrache", approach.lastStopName)
        assertEquals(854, approach.scheduledMinutes)
        assertEquals(nowSec + 14 * 60 + 120, approach.estimatedArrivalEpoch)
    }

    @Test
    fun theStopBeforeCountsAsZeroAndAVehicleThatReachedTheStopIsIgnored() {
        // Le dernier arrêt atteint dit où le véhicule a été, jamais où il va : à Guillotière ou au-delà, il est passé.
        val arriving = vehicle("bus-2", lastStopId = 11, aimedAtSec = nowSec - 60)
        val there = vehicle("bus-3", lastStopId = 13, aimedAtSec = nowSec + 60)
        val gone = vehicle("bus-12", lastStopId = 14, aimedAtSec = nowSec + 6 * 60)
        val result = StopApproach.approaching(listOf(gone, there, arriving), timetable, listOf(13), "Guillotière", nowMs)
        assertEquals(listOf("bus-2"), result.map { it.vehicle.id })
        assertEquals(0, result[0].stopsBefore)
    }

    @Test
    fun aVehicleThatGivesTheStopItGoesToHasNotReachedIt() {
        // Il va à Bellecour, prévu à 14:10 : Perrache est derrière lui, et il lui reste Bellecour avant Guillotière
        val coming = vehicle("bus-17", lastStopId = 11, aimedAtSec = nowSec + 10 * 60, delay = 60, isAhead = true)
        val atGuillotiere = StopApproach.approaching(listOf(coming), timetable, listOf(13), "Guillotière", nowMs).single()
        assertEquals(1, atGuillotiere.stopsBefore)
        assertEquals("Perrache", atGuillotiere.lastStopName)
        assertEquals(nowSec + 14 * 60 + 60, atGuillotiere.estimatedArrivalEpoch)
        val atBellecour = StopApproach.approaching(listOf(coming), timetable, listOf(11, 12), "Bellecour", nowMs).single()
        assertEquals(0, atBellecour.stopsBefore)
        assertFalse(atBellecour.waitingAtStart)
        // À une heure que la fiche ne connaît pas, on compte encore les arrêts, sans dire d'où il vient
        val unknown = StopApproach.approaching(listOf(vehicle("bus-18", lastStopId = 11, aimedAtSec = nowSec + 7 * 60, isAhead = true)), timetable, listOf(13), "Guillotière", nowMs).single()
        assertEquals(1, unknown.stopsBefore)
        assertNull(unknown.lastStopName)
        // Et tant qu'il va à Perrache, d'où part sa course, il y attend
        val parked = vehicle("bus-19", lastStopId = 10, aimedAtSec = nowSec + 5 * 60, isAhead = true)
        assertTrue(StopApproach.approaching(listOf(parked), timetable, listOf(13), "Guillotière", nowMs).single().waitingAtStart)
    }

    @Test
    fun otherLinesAndTheOtherDirectionAreIgnored() {
        val otherLine = vehicle("bus-4", lastStopId = 10, aimedAtSec = nowSec + 5 * 60, line = "C13")
        val otherDirection = vehicle("bus-5", lastStopId = 10, aimedAtSec = nowSec + 5 * 60, direction = "R")
        val unknownDirection = vehicle("bus-6", lastStopId = 10, aimedAtSec = nowSec + 5 * 60, direction = "")
        val result = StopApproach.approaching(listOf(otherLine, otherDirection, unknownDirection), timetable, listOf(13), "Guillotière", nowMs)
        assertEquals(listOf("bus-6"), result.map { it.vehicle.id })
    }

    @Test
    fun anUnrecognisedTripStillCountsStopsButGivesNoTime() {
        // 14:07 prévu à Perrache : aucune course ne passe à cette minute.
        val bus = vehicle("bus-7", lastStopId = 10, aimedAtSec = nowSec + 7 * 60)
        val result = StopApproach.approaching(listOf(bus), timetable, listOf(13), "Guillotière", nowMs)
        assertEquals(1, result.size)
        assertEquals(1, result[0].stopsBefore)
        assertEquals("Perrache", result[0].lastStopName)
        assertNull(result[0].estimatedArrivalEpoch)
    }

    @Test
    fun platformsOfTheSameStopAreOneStopAndTheClosestVehicleComesFirst() {
        // Quai 12 de Bellecour desservi par le motif 1 (départ de Perrache à 14:35, Bellecour à 14:40), quai 11 par le motif 0.
        val far = vehicle("bus-8", lastStopId = 10, aimedAtSec = nowSec + 35 * 60)
        val near = vehicle("bus-9", lastStopId = 10, aimedAtSec = nowSec + 5 * 60)
        val result = StopApproach.approaching(listOf(far, near), timetable, stopIds = listOf(11, 12), stopName = "Bellecour", nowMs)
        assertEquals(listOf("bus-9", "bus-8"), result.map { it.vehicle.id })
        assertEquals(listOf(0, 0), result.map { it.stopsBefore })
        assertEquals(850, result[0].scheduledMinutes)
        assertEquals(880, result[1].scheduledMinutes)
    }

    @Test
    fun aBusWhoseLastStopIsHoursAheadIsNotComing() {
        // Dernier arrêt Perrache, mais prévu dans deux heures : sa course n'a pas commencé.
        val parked = vehicle("bus-10", lastStopId = 10, aimedAtSec = nowSec + 2 * 3600 + 5 * 60)
        assertTrue(StopApproach.approaching(listOf(parked), timetable, listOf(13), "Guillotière", nowMs).isEmpty())
        val late = vehicle("bus-11", lastStopId = 10, aimedAtSec = nowSec + 5 * 60, delay = 2 * 3600)
        assertTrue(StopApproach.approaching(listOf(late), timetable, listOf(13), "Guillotière", nowMs).isEmpty())
    }

    @Test
    fun aBusThatEndsItsRunHereIsNotComing() {
        // Une course de 14:07 s'arrête à Guillotière : on y descend, on n'y monte pas. Celle de 14:05 va jusqu'à Saxe.
        val shorter = timetable.copy(
            patterns = timetable.patterns + listOf(listOf(0, 1, 3)),
            trips = TimetableTrips(listOf(TimetableTrip(p = 0, s = 0, t = intArrayOf(845, 850, 854, 860)), TimetableTrip(p = 2, s = 0, t = intArrayOf(847, 852, 856))))
        )
        val ending = vehicle("bus-14", lastStopId = 11, aimedAtSec = nowSec + 12 * 60)
        val going = vehicle("bus-15", lastStopId = 11, aimedAtSec = nowSec + 10 * 60)
        assertEquals(listOf("bus-15"), StopApproach.approaching(listOf(ending, going), shorter, listOf(13), "Guillotière", nowMs).map { it.vehicle.id })
        // Sans course reconnue, rien ne dit laquelle des deux il fait
        val unknown = vehicle("bus-16", lastStopId = 11, aimedAtSec = nowSec + 30 * 60)
        assertTrue(StopApproach.approaching(listOf(unknown), shorter, listOf(13), "Guillotière", nowMs).isEmpty())
        // Et personne n'est en route pour repartir du terminus
        assertTrue(StopApproach.approaching(listOf(going), timetable, listOf(14), "Saxe", nowMs).isEmpty())
    }

    @Test
    fun aBusOfAnotherBranchIsNotComingEvenWithoutARecognisedTrip() {
        // La ligne se sépare après Bellecour : par Saxe jusqu'à Part-Dieu, ou par Guillotière jusqu'à Jean Macé. Un bus vu au quai 11,
        // sur la première branche, à une heure inconnue, ne vient pas à Guillotière mais passe bien à Saxe.
        val branchy = timetable.copy(
            stops = timetable.stops + listOf(TimetableStop(15, "Part-Dieu"), TimetableStop(16, "Jean Macé")),
            patterns = listOf(listOf(0, 1, 4, 5), listOf(0, 2, 3, 6))
        )
        val bus = vehicle("bus-13", lastStopId = 11, aimedAtSec = nowSec + 7 * 60)
        assertTrue(StopApproach.approaching(listOf(bus), branchy, listOf(13), "Guillotière", nowMs).isEmpty())
        assertEquals(listOf("bus-13"), StopApproach.approaching(listOf(bus), branchy, listOf(14), "Saxe", nowMs).map { it.vehicle.id })
    }
}
