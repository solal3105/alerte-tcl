package com.alertetcl.shared

import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.Frame
import com.alertetcl.shared.vehicle3d.LiveVehicle
import com.alertetcl.shared.vehicle3d.Mesh
import com.alertetcl.shared.vehicle3d.Model3D
import com.alertetcl.shared.vehicle3d.StageLight
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Un modèle 3D embarqué dans les deux applications, lu comme sur le téléphone. */
internal fun embeddedModel(of: VehicleModel) = Model3D.read(File("../modeles3d/${of.key}.l3d").readBytes())

class LiveVehicleTest {
    private fun vehicle(of: VehicleModel, isStill: Boolean = false) = LiveVehicle(embeddedModel(of), "C3", "Gare Saint-Paul", isStill)

    private fun LiveVehicle.show(now: Double) = frame(now, StageLight.DAY, width = 1194, height = 1020)

    /** Ce qu'il donne à la carte graphique à l'instant [now], même si rien n'a changé. */
    private fun LiveVehicle.numbers(now: Double): FloatArray {
        refresh()
        return assertNotNull(show(now)).numbers()
    }

    /** Les instants où il se fait peindre entre [from] et [to], au rythme d'un téléphone. */
    private fun LiveVehicle.play(from: Double, to: Double): List<Double> = List(((to - from) * 60).toInt()) { from + (it + 1) / 60.0 }.filter { show(it) != null }

    @Test
    fun everyVehicleHasItsModelAndCanBeDrawn() {
        for (of in VehicleModel.entries) {
            val model = embeddedModel(of)
            val vehicle = LiveVehicle(model, "C3", "Gare Saint-Paul", isStill = false)
            val triangles = mapOf(Mesh.MODEL to model.indices.size / 2, Mesh.MOUTH to vehicle.mouthIndices.size / 2)
            repeat(40) { step ->
                val frame = assertNotNull(vehicle.frame(step * 0.1, if (step % 2 == 0) StageLight.DAY else StageLight.NIGHT, width = 1194, height = 1020))
                assertTrue(frame.numbers().all { it.isFinite() }, "${of.key} : un nombre qui n'en est pas un")
                assertEquals(frame.uniformCount, frame.blockOf(frame.draws.size + 1), "${of.key} : un bloc par dessin, puis l'ombre")
                for (draw in frame.draws) triangles[draw.mesh]?.let { assertTrue(draw.start + draw.count <= it, "${of.key} : des triangles qui n'existent pas") }
            }
        }
    }

    @Test
    fun itGreetsThenRestsAndIsPaintedOnlyWhenItBlinks() {
        for (of in listOf(VehicleModel.TRAM, VehicleModel.NAVIGONE)) {
            val vehicle = vehicle(of)
            assertTrue(vehicle.play(0.0, 3.0).size > 170, "${of.key} salue")
            val breathing = vehicle.play(3.0, 9.0).size
            assertTrue(breathing > 150, "${of.key} respire, et sa destination défile : $breathing images")
            vehicle.play(9.0, 15.0)
            val painted = vehicle.play(15.0, 45.0)
            assertTrue(painted.size in 1..500, "${of.key} se repose : ${painted.size} images en trente secondes")
            assertTrue(painted.zipWithNext { a, b -> b - a }.max() > 3, "${of.key} : rien à peindre entre deux clins d'œil")
        }
    }

    @Test
    fun itIsPaintedAgainWhenTheScreenComesBack() {
        val vehicle = vehicle(VehicleModel.BUS, isStill = true)
        assertNotNull(vehicle.show(0.0))
        assertNull(vehicle.show(0.1), "la même image")
        assertNotNull(vehicle.show(60.0), "l'application revient : la toile a pu perdre son image")
        assertNull(vehicle.show(60.1))
        assertNotNull(vehicle.frame(60.2, StageLight.NIGHT, width = 1194, height = 1020))
        assertNotNull(vehicle.frame(60.3, StageLight.NIGHT, width = 836, height = 714))
        vehicle.refresh()
        assertNotNull(vehicle.frame(60.4, StageLight.NIGHT, width = 836, height = 714))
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
        val turning = thrown.camera(1194.0, 1020.0).azimuth
        thrown.play(0.0, 3.0)
        val stopped = thrown.camera(1194.0, 1020.0).azimuth
        assertTrue(stopped < turning - 50, "lancé, il continue sur son élan")
        thrown.play(3.0, 4.0)
        assertEquals(stopped, thrown.camera(1194.0, 1020.0).azimuth, 0.1)
    }

    @Test
    fun nothingMovesWithoutTheFingerWhenAnimationsAreReduced() {
        val vehicle = vehicle(VehicleModel.TROLLEYBUS, isStill = true)
        val before = vehicle.numbers(0.0)
        vehicle.touch()
        vehicle.letGo(2.0)
        assertEquals(emptyList(), vehicle.play(0.0, 5.0))
        assertContentEquals(before, vehicle.numbers(5.0))
    }

    private fun Frame.numbers() = uniforms.copyOf(uniformCount)
}
