package com.alertetcl.shared

import com.alertetcl.shared.vehicle3d.LedSign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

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
        for (tenth in 0..100) {
            val shown = long.at(tenth / 10.0, width)
            assertEquals(width, shown.size)
            assertEquals(number, shown.take(number.size))
        }
        assertNotEquals(start, long.at(4.0, width))
    }

    @Test
    fun theDestinationComesBackToItsStart() {
        val start = long.at(0.0, width)
        // Une pause, un tour complet, et la revoilà en place
        val back = (24..200).first { long.at(it / 10.0 + 2.0, width) == start && long.at(it / 10.0, width) != start }
        assertEquals(start, long.at(back / 10.0 + 2.3, width), "elle se repose à chaque tour")
    }

    @Test
    fun theLettersOfTheNetworkAreAllDrawn() {
        assertEquals(LedSign("38", "Ecully - Hopital").whole, LedSign("38", "Écully - Hôpital").whole)
        for (letter in ('A'..'Z') + ('0'..'9')) {
            assertNotEquals(LedSign(" ", null).whole, LedSign("$letter", null).whole, "« $letter » serait éteint")
        }
    }
}
