package com.alertetcl.shared

import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.MapStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MapMiniatureTest {
    @Test
    fun itCanBeRecognizedFromAnywhereInTheCity() {
        assertEquals(MapMiniature.side(10.0), MapMiniature.side(14.0))
        assertTrue(MapMiniature.side(10.0) > 0.8 * MapMiniature.side(MapStyle.ZOOM_MINIATURES), "de loin, à peine plus petite que dans les rues")
    }

    @Test
    fun itGrowsWithTheStreetsButMoreSlowly() {
        val sides = listOf(0.0, 0.5, 1.0, 1.5, 2.0).map { MapMiniature.side(MapStyle.ZOOM_MINIATURES + it) }
        assertTrue(sides.zipWithNext().all { (near, nearer) -> nearer > near })
        assertTrue(sides.last() < 2 * sides.first(), "les rues, elles, sont quatre fois plus grandes")
        assertEquals(MapMiniature.side(20.0), MapMiniature.side(22.0))
    }

    @Test
    fun itsPictureIsAlwaysSharpEnough() {
        assertEquals(300, MapMiniature.pixels(MapMiniature.side(15.9), 3.0))
        assertEquals(300, MapMiniature.pixels(MapMiniature.side(16.0), 3.0), "sa netteté ne change pas à chaque cran de zoom")
        assertTrue(MapMiniature.pixels(130.0, 3.0) >= 390, "jamais plus floue que l'écran")
        assertEquals(MapMiniature.pixels(300.0, 3.0), MapMiniature.pixels(400.0, 3.0), "tout près, elle ne pèse pas plus lourd")
    }
}
