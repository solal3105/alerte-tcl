package com.alertetcl.shared

import com.alertetcl.shared.vehicle3d.LedSign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LedSignTest {
    private val width = 40
    private val long = LedSign("C3", "Gare Saint-Paul")

    @Test
    fun aShortTextStaysStill() {
        val sign = LedSign("T1", "Debourg")
        assertEquals(sign.whole, sign.at(time = 30.0, width = sign.whole.size))
    }

    @Test
    fun theNumberStaysWhileALongDestinationScrolls() {
        val number = LedSign("C3", null).whole
        val start = long.at(0.0, width)
        assertEquals(long.whole.take(width), start, "d'abord le début du texte")
        for (tenth in 0..50) {
            val shown = long.at(tenth / 10.0, width)
            assertEquals(width, shown.size)
            assertEquals(number, shown.take(number.size))
        }
        assertNotEquals(start, long.at(4.0, width))
    }

    @Test
    fun theDestinationScrollsOnceThenLeavesTheNumberAlone() {
        val moments = List(200) { long.at(it / 26.0, width) }
        val over = moments.indexOf(long.still(width))
        assertEquals(LedSign("C3", null).whole, moments[over])
        assertTrue(moments[over - 2].drop(LedSign("C3", null).whole.size).count { it != 0 } <= 2, "la destination est partie avant que le numéro soit seul")
        assertEquals(1, moments.drop(over).distinct().size, "plus rien ne bouge")
    }

    @Test
    fun theLettersOfTheNetworkAreAllDrawn() {
        assertEquals(LedSign("38", "Ecully - Hopital").whole, LedSign("38", "Écully - Hôpital").whole)
        for (letter in ('A'..'Z') + ('0'..'9')) {
            assertNotEquals(LedSign(" ", null).whole, LedSign("$letter", null).whole, "« $letter » serait éteint")
        }
    }
}
