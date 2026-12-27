package com.alertetcl.shared

import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.MapOpening
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MapOpeningTest {
    private val bellecour = LatLng(45.7578, 4.8320)
    private val nextStreet = LatLng(45.7590, 4.8330)
    private val vaise = LatLng(45.7805, 4.8045)
    private val yesterday = 86_400.0

    /** Rouverte au même endroit : elle y est tout de suite, et n'en bouge plus. */
    @Test
    fun aMapOpenedWhereItWasLeftNeverMoves() {
        val opening = MapOpening()
        assertTrue(opening.goesTo(bellecour, yesterday))
        // iOS redonne d'abord la position qu'il gardait
        assertFalse(opening.goesTo(bellecour, yesterday))
        assertFalse(opening.isSettled)
        assertFalse(opening.goesTo(nextStreet, 1.0))
        assertTrue(opening.isSettled)
    }

    /** Rouverte ailleurs : elle part de l'ancienne position, va à la vraie, une fois. */
    @Test
    fun aMapOpenedElsewhereGoesThereOnce() {
        val opening = MapOpening()
        assertTrue(opening.goesTo(bellecour, yesterday))
        assertTrue(opening.goesTo(vaise, 2.0))
        assertTrue(opening.isSettled)
        assertFalse(opening.goesTo(bellecour, 1.0))
    }

    /** À Paris, il n'y a rien à montrer : la ville reste. De retour, la position d'hier à Paris ne compte pas. */
    @Test
    fun awayFromTheNetworkTheCityStays() {
        val paris = LatLng(48.8443, 2.3736)
        val roanne = LatLng(46.0390, 4.0620)
        assertFalse(MapOpening().goesTo(paris, 1.0))
        assertTrue(MapOpening().goesTo(roanne, 1.0))
        val opening = MapOpening()
        assertFalse(opening.goesTo(paris, yesterday))
        assertTrue(opening.goesTo(bellecour, 1.0))
    }

    /** Une position récente suffit ; se promener ensuite ne déplace pas la carte. */
    @Test
    fun aRecentPositionIsEnough() {
        val opening = MapOpening()
        assertTrue(opening.goesTo(vaise, 30.0))
        assertTrue(opening.isSettled)
        assertFalse(opening.goesTo(bellecour, 0.0))
    }
}
