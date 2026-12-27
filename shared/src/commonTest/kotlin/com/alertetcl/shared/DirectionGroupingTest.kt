package com.alertetcl.shared

import com.alertetcl.shared.models.DirectionMatching
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DirectionGroupingTest {
    private val termini = mapOf("B|A" to "Charpennes Charles Hernu", "B|R" to "St-Genis-Laval Hôpital Lyon Sud")

    @Test
    fun deuxGraphiesDuMemeSensDonnentLeMemeNom() {
        assertEquals("Charpennes Charles Hernu", DirectionMatching.canonicalDestination("B", "Charpennes", termini))
        assertEquals("Charpennes Charles Hernu", DirectionMatching.canonicalDestination("B", "CHARPENNES CHARLES HERNU", termini))
        assertEquals("St-Genis-Laval Hôpital Lyon Sud", DirectionMatching.canonicalDestination("B", "Saint-Genis-Laval Hop. Lyon Sud", termini))
    }

    @Test
    fun destinationInconnueGardeeTelleQuelle() {
        assertEquals("Gare d'Oullins", DirectionMatching.canonicalDestination("B", "Gare d'Oullins", termini))
        assertEquals("Charpennes", DirectionMatching.canonicalDestination("B", "Charpennes", emptyMap()))
    }

    @Test
    fun recognisesTheEndsOfTramsUnderBothSpellings() {
        listOf(
            "H. Région Montrochet" to "Hôtel Région Montrochet",
            "La Doua - G.Berger" to "La Doua - Gaston Berger",
            "Vaulx La Soie." to "Vaulx-en-Velin La Soie",
            "Eurexpo" to "Eurexpo Entrée Princ."
        ).forEach { (live, timetable) ->
            assertTrue(DirectionMatching.namesMatch(live, timetable), live)
            assertTrue(DirectionMatching.namesMatch(timetable, live), live)
        }
        assertFalse(DirectionMatching.namesMatch("Debourg", "Hôtel Région Montrochet"))
        assertFalse(DirectionMatching.namesMatch("", "Debourg"))
    }

    @Test
    fun tellsApartTheStopsOfOneTown() {
        assertTrue(DirectionMatching.sameName("Marcy - INTEFP", "Marcy Intefp"))
        assertTrue(DirectionMatching.sameName("Soucieu En J. - Les Roches", "Soucieu-en-Jarrest Les Roches"))
        assertFalse(DirectionMatching.sameName("Champagne Lanessan", "Champagne Centre"))
        assertFalse(DirectionMatching.sameName("Gare de Givors Canal", "Gare de Givors Ville"))
        assertFalse(DirectionMatching.sameName("Genay", "Genay Gare"))
    }
}
