package com.alertetcl.shared

import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.MiniatureCamera
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.Frame
import com.alertetcl.shared.vehicle3d.LiveMiniature
import com.alertetcl.shared.vehicle3d.Model3D
import com.alertetcl.shared.vehicle3d.StageLight
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveMiniatureTest {
    private fun file(of: VehicleModel) = File("../modeles3d/${MapMiniature.file(of)}.l3d")
    private fun miniature(of: VehicleModel = VehicleModel.BUS, isStill: Boolean = false) = LiveMiniature(Model3D.read(file(of).readBytes()), "C3", isStill)

    private fun view(bearing: Double, pitch: Double = 0.0) = MiniatureCamera(heading = 0.0, pitch, shrink = pitch / 50_000).view(bearing, 60.0, 120.0)
    private fun LiveMiniature.look(bearing: Double, now: Double, glide: Double = 0.0, light: StageLight = StageLight.DAY) =
        look(view(bearing), light, pixels = 300, now, glide)

    /** Les images qu'il fait peindre d'un instant à l'autre, au rythme d'un téléphone. */
    private fun LiveMiniature.play(from: Double, to: Double): List<Frame> = (1..((to - from) * 60).toInt()).mapNotNull { frame(from + it / 60.0) }

    private fun Frame.numbers() = uniforms.copyOf(uniformCount)

    @Test
    fun everyVehicleHasAModelLightEnoughForTheMap() {
        for (of in VehicleModel.entries) {
            val light = Model3D.read(file(of).readBytes())
            assertTrue(light.indices.size < 0.45 * embeddedModel(of).indices.size, "${of.key} : plus de deux fois moins de triangles")
            val miniature = LiveMiniature(light, "C3", isStill = false)
            for ((step, pitch) in listOf(0.0, 30.0, 70.0).withIndex()) {
                miniature.look(view(bearing = 40.0 * step, pitch), StageLight.entries[step % 2], pixels = 300, now = step.toDouble(), glide = 0.0)
                assertTrue(assertNotNull(miniature.frame(step.toDouble())).numbers().all { it.isFinite() }, of.key)
            }
        }
    }

    @Test
    fun itGreetsThenRestsAndOnlyBlinks() {
        for (of in listOf(VehicleModel.BUS, VehicleModel.NAVIGONE)) {
            val miniature = miniature(of)
            miniature.look(bearing = 90.0, now = 0.0)
            assertTrue(miniature.play(0.0, 3.0).size > 170, "${of.key} salue")
            miniature.play(3.0, 7.0)
            val still = miniature.play(7.0, 37.0).size
            assertTrue(still in 1..300, "au repos, ${of.key} ne se repeint que pour cligner des yeux : $still images en trente secondes")
        }
    }

    @Test
    fun itFollowsTheMapWithoutBeingPaintedForNothing() {
        val miniature = miniature(isStill = true)
        assertNull(miniature.frame(0.0), "rien à montrer tant que la carte n'a rien dit")
        miniature.look(bearing = 90.0, now = 0.0)
        assertNotNull(miniature.frame(0.0))
        assertNull(miniature.frame(0.1), "la même image")
        miniature.look(bearing = 90.02, now = 0.2)
        assertNull(miniature.frame(0.2), "à peine tourné : on ne verrait pas la différence")
        miniature.look(bearing = 92.0, now = 0.3)
        assertNotNull(miniature.frame(0.3))
        miniature.look(bearing = 92.0, now = 0.4, light = StageLight.NIGHT)
        assertNotNull(miniature.frame(0.4))
        miniature.refresh()
        assertNotNull(miniature.frame(0.5))
        miniature.touch()
        assertEquals(emptyList(), miniature.play(0.5, 6.0), "« Réduire les animations » : il ne fait que suivre la carte")
    }

    @Test
    fun betweenTwoStepsOfTheMapItTurnsSmoothly() {
        val miniature = miniature(isStill = true)
        miniature.look(bearing = 358.0, now = 0.0)
        miniature.frame(0.0)
        // Six degrés plus loin, en passant par le nord
        miniature.look(bearing = 4.0, now = 1.0, glide = 0.1)
        val turning = List(6) { assertNotNull(miniature.frame(1.0 + (it + 1) / 60.0)).numbers() }
        val steps = (listOf(first(358.0)) + turning).zipWithNext { a, b -> a.indices.maxOf { kotlin.math.abs(a[it] - b[it]) } }
        assertTrue(steps.max() < 1.5 * steps.min(), "à la même vitesse tout du long : $steps")
        assertTrue(turning.last().contentEquals(first(4.0)), "arrivé exactement où la carte le veut")
        assertNull(miniature.frame(1.2))
    }

    private fun first(bearing: Double) = miniature(isStill = true).run {
        look(bearing, now = 0.0)
        assertNotNull(frame(0.0)).numbers()
    }
}
