package com.alertetcl.shared

import com.alertetcl.shared.models.StopMergingEngine
import com.alertetcl.shared.models.TransitStop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class StopLinesTest {
    /** Un quai de Lyon, à tant de mètres au nord de Bellecour. */
    private fun quay(id: Int, desserte: String, north: Double = 0.0) =
        TransitStop(id, "Bellecour", "Lyon 2e", latitude = 45.7578 + north / 111_320, longitude = 4.8320, desserte = desserte, pmr = id == 2)

    @Test
    fun aStopShowsItsMainLinesFirstWithoutTheSchoolOnes() {
        val stop = StopMergingEngine.merge(listOf(quay(1, "121:A,61:A,JD125:R,C12:A,jd7:A,C12:R,T1:A,A:R"))).single()
        assertEquals(listOf("A", "T1", "C12", "61", "121"), stop.allLines)
    }

    @Test
    fun regleDesLignesAffichees() {
        assertFalse(TransitStop.isDisplayedLine("JD125"))
        assertFalse(TransitStop.isDisplayedLine("jd7"))
        assertTrue(TransitStop.isDisplayedLine("J1"))
        assertTrue(TransitStop.isDisplayedLine("C12"))
    }

    @Test
    fun theRiverShuttleHasOneName() {
        // « NAVI1 » dans les arrêts et les passages de Grand Lyon, « N1 » pour les voyageurs et dans les fiches horaires
        assertEquals("N1:R,N1:A", TransitStop.withPublicNames("NAVI1:R,NAVI1:A"))
        assertEquals("C12", TransitStop.withPublicNames("C12"))
    }

    @Test
    fun aStopServedBySchoolLinesOnlyIsNotOnTheMap() {
        assertTrue(StopMergingEngine.merge(listOf(quay(1, "JD125:R"), quay(2, ""))).isEmpty())
    }

    @Test
    fun neighbouringQuaysWithTheSameLinesAreOneStop() {
        // De proche en proche : le premier et le troisième sont à cinquante mètres
        val chain = StopMergingEngine.merge(listOf(quay(3, "C12:A,T1:A"), quay(2, "C12:R,JD125:A,T1:R", north = 25.0), quay(7, "T1:R,C12:R", north = 50.0)))
        assertEquals(listOf(3, 2, 7), chain.single().stops.map { it.id })
        assertEquals("2", chain.single().id)
        assertEquals(listOf("T1", "C12"), chain.single().allLines)
        assertTrue(chain.single().pmr)

        val apart = StopMergingEngine.merge(listOf(quay(1, "C12:A"), quay(2, "T1:A"), quay(3, "C12:R", north = 60.0)))
        assertEquals(listOf("1", "2", "3"), apart.map { it.id })
        assertSame(apart[0].allLines, apart[2].allLines, "la même liste, partagée par tous les arrêts que desservent les mêmes lignes")
    }
}
