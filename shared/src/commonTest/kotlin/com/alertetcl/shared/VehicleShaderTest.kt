package com.alertetcl.shared

import com.alertetcl.shared.vehicle3d.VehicleShader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VehicleShaderTest {
    /** Un programme qui peut renoncer à un point oblige la carte graphique à calculer aussi tout ce qui est caché : une image coûtait six fois plus. */
    @Test
    fun onlyTheLidsCanGiveUpAPixel() {
        assertFalse("discard" in VehicleShader.glslFragment)
        assertTrue("discard" in VehicleShader.glslLidFragment)
        assertEquals(1, VehicleShader.metal.split("discard").size - 1)
        assertTrue("discard" in VehicleShader.metal.substringAfter("fragment float4 lidFragment").substringBefore("\n}\n"))
    }
}
