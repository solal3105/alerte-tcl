package com.alertetcl.shared

import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.Frame
import com.alertetcl.shared.vehicle3d.LiveVehicle
import com.alertetcl.shared.vehicle3d.MascotMood
import com.alertetcl.shared.vehicle3d.MascotVehicle
import com.alertetcl.shared.vehicle3d.Mesh
import com.alertetcl.shared.vehicle3d.Model3D
import com.alertetcl.shared.vehicle3d.SheetVehicle
import com.alertetcl.shared.vehicle3d.StageLight
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Un modèle 3D embarqué dans les deux applications, lu comme sur le téléphone. */
internal fun embeddedModel(of: VehicleModel) = Model3D.read(File("../modeles3d/${of.key}.l3d").readBytes())

/** Ce que [LiveVehicle] donne à la carte graphique à l'instant [now]. */
internal fun LiveVehicle.numbers(now: Double) = frame(now, StageLight.DAY, width = 1194, height = 1020).let { it.uniforms.copyOf(it.uniformCount) }

/** Laisse passer le temps, au rythme d'un téléphone. */
internal fun LiveVehicle.play(from: Double, to: Double) = repeat(((to - from) * 60).toInt() + 1) { numbers(from + it / 60.0) }

class LiveVehicleTest {
    private fun vehicle(of: VehicleModel, isStill: Boolean = false) = SheetVehicle(embeddedModel(of), "C3", "Gare Saint-Paul", isStill)

    @Test
    fun everyVehicleHasItsModelAndCanBeDrawn() {
        for (of in VehicleModel.entries) {
            val model = embeddedModel(of)
            val vehicle = SheetVehicle(model, "C3", "Gare Saint-Paul", isStill = false)
            val triangles = mapOf(Mesh.MODEL to model.indices.size / 2, Mesh.MOUTH to vehicle.mouthIndices.size / 2)
            repeat(40) { step ->
                val frame = vehicle.frame(step * 0.1, if (step % 2 == 0) StageLight.DAY else StageLight.NIGHT, width = 1194, height = 1020)
                assertTrue(frame.numbers().all { it.isFinite() }, "${of.key} : un nombre qui n'en est pas un")
                assertEquals(frame.uniformCount, frame.blockOf(frame.draws.size + 1), "${of.key} : un bloc par dessin, puis l'ombre")
                for (draw in frame.draws) triangles[draw.mesh]?.let { assertTrue(draw.start + draw.count <= it, "${of.key} : des triangles qui n'existent pas") }
            }
        }
    }

    @Test
    fun itAnswersWhenTouched() {
        val touched = vehicle(VehicleModel.TRAM)
        val left = vehicle(VehicleModel.TRAM)
        for (vehicle in listOf(touched, left)) vehicle.play(0.0, 4.0)
        assertContentEquals(left.numbers(4.1), touched.numbers(4.1))
        touched.touch()
        for (vehicle in listOf(touched, left)) vehicle.play(4.1, 4.7)
        assertFalse(left.numbers(4.8).contentEquals(touched.numbers(4.8)))
    }

    @Test
    fun theFingerTurnsItAndItStopsByItself() {
        val vehicle = vehicle(VehicleModel.BUS, isStill = true)
        val before = vehicle.numbers(0.0)
        vehicle.drag(0.25)
        assertFalse(before.contentEquals(vehicle.numbers(0.0)))
        vehicle.drag(-0.25)
        assertContentEquals(before, vehicle.numbers(0.0), "ramené au même endroit, il est cadré pareil")

        val thrown = vehicle(VehicleModel.BUS)
        thrown.numbers(0.0)
        thrown.letGo(2.0)
        val turning = thrown.camera(0.0, 1194.0, 1020.0).azimuth
        thrown.play(0.0, 3.0)
        val stopped = thrown.camera(3.0, 1194.0, 1020.0).azimuth
        assertTrue(stopped < turning - 50, "lancé, il continue sur son élan")
        thrown.play(3.0, 4.0)
        assertEquals(stopped, thrown.camera(4.0, 1194.0, 1020.0).azimuth, 0.1)
    }

    @Test
    fun nothingMovesWithoutTheFingerWhenAnimationsAreReduced() {
        val vehicle = vehicle(VehicleModel.TROLLEYBUS, isStill = true)
        val before = vehicle.numbers(0.0)
        vehicle.touch()
        vehicle.letGo(2.0)
        vehicle.play(0.0, 5.0)
        assertContentEquals(before, vehicle.numbers(5.0))
    }

    private fun Frame.numbers() = uniforms.copyOf(uniformCount)

    @Test
    fun theMascotOfAnEmptyScreenLoopsAndGoesBackToItsMood() {
        for (mood in MascotMood.entries) {
            val mascot = MascotVehicle(embeddedModel(VehicleModel.TRAM), mood, isStill = false)
            mascot.play(0.0, 7.0)
            assertEquals(mood.gesture, mascot.actor.gesture)
            mascot.touch()
            assertFalse(mood.gesture == mascot.actor.gesture)
            mascot.play(7.0, 12.0)
            assertEquals(mood.gesture, mascot.actor.gesture)
        }
    }
}
