package com.alertetcl.shared

import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.WelcomeFace
import com.alertetcl.shared.models.IntroVehicle
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.Frame
import com.alertetcl.shared.vehicle3d.StageLight
import com.alertetcl.shared.vehicle3d.StillVehicle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StillVehicleTest {
    private fun Frame.numbers(): List<Number> = uniforms.take(uniformCount) + mouth.toList()

    @Test
    fun everyVehicleIsPaintedForTheMapAndTheWelcome() {
        for (of in VehicleModel.entries) {
            val still = StillVehicle(embeddedModel(of))
            val sign = IntroVehicle(of, "C3", "Gare Saint-Paul")
            for (light in StageLight.entries) {
                val faces = WelcomeFace.entries.map { still.drawing(sign, it, light, width = 1380).numbers() }
                assertTrue(faces.all { face -> face.all { it.toDouble().isFinite() } }, of.key)
                assertEquals(faces.size, faces.distinct().size, "${of.key} : ses visages sont différents")
                assertEquals(faces.first(), still.drawing(sign, WelcomeFace.CALM, light, width = 1380).numbers(), "${of.key} : la même demande donne la même image")
                val directions = List(24) { still.miniature(MapMiniature.direction(it * 15.0, shown = null), light, pixels = 192).numbers() }
                assertTrue(directions.all { direction -> direction.all { it.toDouble().isFinite() } }, of.key)
                assertEquals(directions.size, directions.distinct().size, of.key)
            }
        }
    }

    @Test
    fun itsSignSaysTheLine() {
        val bus = StillVehicle(embeddedModel(VehicleModel.BUS))
        val signs = listOf(IntroVehicle(VehicleModel.BUS, "38"), IntroVehicle(VehicleModel.BUS, "C5"), IntroVehicle(VehicleModel.BUS, "C5", "Rillieux"))
        assertEquals(signs.size, signs.map { bus.drawing(it, WelcomeFace.CALM, StageLight.DAY, width = 1380).numbers() }.distinct().size)
    }
}
