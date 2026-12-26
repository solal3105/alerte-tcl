package com.alertetcl.shared

import com.alertetcl.shared.design.MapStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MapStyleTest {
    @Test
    fun fromAfarVehiclesStepLessOftenButNeverByMoreThanHalfAPoint() {
        for (tenths in 90..135) {
            val zoom = tenths / 10.0
            val metersPerPoint = 78_271 * cos(45.76 * PI / 180) / 2.0.pow(zoom)
            // Un bus à 50 km/h
            assertTrue(14 * MapStyle.vehicleStep(zoom) < metersPerPoint / 2, "au zoom $zoom")
        }
        assertEquals(0.5, MapStyle.vehicleStep(10.0), "toute la ville à l'écran : deux pas par seconde suffisent")
        assertEquals(0.1, MapStyle.vehicleStep(MapStyle.ZOOM_STREETS))
    }
}
