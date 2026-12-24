package com.alertetcl.shared

import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.MapStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MapMiniatureTest {
    @Test
    fun itGrowsWithTheStreetsButMoreSlowly() {
        val sides = listOf(0.0, 0.5, 1.0, 1.5, 2.0).map { MapMiniature.side(MapStyle.ZOOM_MINIATURES + it) }
        assertTrue(sides.zipWithNext().all { (near, nearer) -> nearer > near })
        assertTrue(sides.last() < 2 * sides.first(), "les rues, elles, sont quatre fois plus grandes")
        assertEquals(MapMiniature.side(20.0), MapMiniature.side(22.0))
    }

    @Test
    fun zoomingALittleDoesNotPaintItAgain() {
        assertEquals(300, MapMiniature.pixels(MapMiniature.side(16.0), 3.0))
        assertEquals(300, MapMiniature.pixels(MapMiniature.side(16.3), 3.0))
        assertTrue(MapMiniature.pixels(130.0, 3.0) >= 390, "jamais plus floue que l'écran")
    }

    @Test
    fun itPointsWhereTheVehicleGoes() {
        assertEquals(0, MapMiniature.direction(0.0, null))
        assertEquals(0, MapMiniature.direction(359.0, null))
        assertEquals(18, MapMiniature.direction(91.0, null))
        assertEquals(90.0, MapMiniature.bearing(18))
        assertEquals(54, MapMiniature.direction(-90.0, null), "la carte est tournée")
    }

    @Test
    fun itDoesNotTrembleBetweenTwoDirections() {
        assertEquals(18, MapMiniature.direction(92.6, 18))
        assertEquals(19, MapMiniature.direction(94.5, 18))
        assertEquals(0, MapMiniature.direction(357.0, 0))
        assertEquals(71, MapMiniature.direction(355.5, 0))
    }

    @Test
    fun theLineNumberStaysAtItsFeet() {
        assertTrue(MapMiniature.foot(0) > MapMiniature.foot(18), "vu de dos il descend plus bas que vu de côté")
        assertEquals(MapMiniature.foot(0), MapMiniature.foot(36), 0.001)
        assertTrue((0 until 72).all { MapMiniature.foot(it) in MapMiniature.GROUND..1.0 })
    }
}
