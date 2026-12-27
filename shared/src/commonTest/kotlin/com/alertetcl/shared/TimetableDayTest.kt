package com.alertetcl.shared

import com.alertetcl.shared.models.LineTimetable
import com.alertetcl.shared.models.TimetableDay
import com.alertetcl.shared.models.TimetableMark
import com.alertetcl.shared.models.TimetableStop
import com.alertetcl.shared.models.TimetableTime
import com.alertetcl.shared.models.TimetableTrip
import com.alertetcl.shared.models.TimetableTrips
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TimetableDayTest {
    /**
     * Charpennes → La Doua → Croix-Luizet → IUT : des courses s'arrêtent à La Doua, une à Croix-Luizet, la dernière part après minuit. Le
     * 21 septembre, aucune ne va jusqu'à l'IUT.
     */
    private val timetable = LineTimetable(
        line = "T4", key = "T4", dir = "R", headsign = "IUT Feyssine", validFrom = "2026-09-14", validTo = "2026-12-01",
        stops = listOf("Charpennes", "La Doua", "Croix-Luizet", "IUT Feyssine").mapIndexed { id, name -> TimetableStop(id, name) },
        patterns = listOf(listOf(0, 1, 2, 3), listOf(0, 1), listOf(0, 1, 2)),
        services = listOf(listOf(0, 1, 2, 3, 4, 5, 6), listOf(7)),
        trips = TimetableTrips(
            listOf(
                TimetableTrip(p = 0, s = 0, t = intArrayOf(485, 490, 492, 495)),
                TimetableTrip(p = 1, s = 0, t = intArrayOf(500, 505)),
                TimetableTrip(p = 2, s = 0, t = intArrayOf(535, 540, 542)),
                TimetableTrip(p = 1, s = 0, t = intArrayOf(545, 550)),
                TimetableTrip(p = 0, s = 0, t = intArrayOf(1440, 1445, 1447, 1450)),
                TimetableTrip(p = 2, s = 1, t = intArrayOf(500, 505, 507)),
                TimetableTrip(p = 1, s = 1, t = intArrayOf(515, 520)),
                TimetableTrip(p = 1, s = 1, t = intArrayOf(545, 550))
            )
        )
    )

    private fun day(stopIndex: Int, isoDate: String = "2026-09-15") = TimetableDay(timetable, listOf(stopIndex), isoDate)

    @Test
    fun aDayReadsLikeThePaperTimetable() {
        val day = day(0)
        assertEquals("IUT Feyssine", day.terminus)
        assertEquals(listOf("8 h", "9 h", "0 h +1"), day.hours.map { it.label })
        assertEquals(listOf(listOf("05", "20", "55"), listOf("05"), listOf("00")), day.hours.map { hour -> hour.entries.map { it.minute } })
        assertEquals(listOf(null, "a", "b", "a", null), day.hours.flatMap { hour -> hour.entries.map { it.mark } })
        assertEquals(listOf(TimetableMark("a", "vers La Doua"), TimetableMark("b", "vers Croix-Luizet")), day.legend)
        assertTrue(day.hasAfterMidnight)
    }

    @Test
    fun anArrivalHasItsOwnMark() {
        // À La Doua, deux courses finissent : leur terminus est l'arrêt lui-même, il n'a pas de lettre.
        val day = day(1)
        assertEquals(listOf(null, "†", "a", "†", null), day.hours.flatMap { hour -> hour.entries.map { it.mark } })
        assertEquals(listOf(TimetableMark("a", "vers Croix-Luizet"), TimetableMark("†", "heure d'arrivée, cet arrêt est le terminus")), day.legend)
    }

    @Test
    fun aDayWithoutAnyRunToTheEndOfTheLineIsNamedAfterWhereTheyGo() {
        val day = day(0, "2026-09-21")
        assertEquals("La Doua", day.terminus)
        assertEquals(listOf("a", null, null), day.hours.flatMap { hour -> hour.entries.map { it.mark } })
        assertEquals(listOf(TimetableMark("a", "vers Croix-Luizet")), day.legend)
        // Le tram de 8 h 35 y va : il n'a rien à ajouter à ce titre
        val now = TimetableTime.epochSeconds("2026-09-21", 510) * 1000
        assertEquals(listOf(null, null), day.upcoming(emptyList(), emptyList(), now).filterNot { it.isTomorrow }.map { it.shortDestination })
        // À La Doua, un seul tram repart
        assertEquals("Croix-Luizet", day(1, "2026-09-21").terminus)
    }

    @Test
    fun onlyTheHourOfTheDepartureThatLeavesChanges() {
        val (eight, nine, midnight) = day(0).hours
        fun gone(nextIndex: Int) = listOf(eight, nine, midnight).map { it.gone(nextIndex) }
        fun next(nextIndex: Int) = listOf(eight, nine, midnight).map { it.hasNext(nextIndex) }
        assertEquals(listOf(0, 0, 0), gone(0))
        assertEquals(listOf(true, false, false), next(0))
        assertEquals(listOf(2, 0, 0), gone(2))
        assertEquals(listOf(true, false, false), next(2))
        assertEquals(listOf(3, 0, 0), gone(3))
        assertEquals(listOf(false, true, false), next(3))
        // La journée est finie : tout est passé, rien n'est à mettre en avant.
        assertEquals(listOf(3, 1, 1), gone(-1))
        assertFalse(next(-1).any { it })
    }

    @Test
    fun aStopWithoutAnyRunHasNothingToWrite() {
        val day = TimetableDay(timetable, emptyList(), "2026-09-15")
        assertEquals("IUT Feyssine", day.terminus)
        assertTrue(day.hours.isEmpty())
        assertTrue(day.legend.isEmpty())
        assertFalse(day.hasAfterMidnight)
    }
}
