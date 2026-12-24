package com.alertetcl.shared

import com.alertetcl.shared.models.IntroStep
import com.alertetcl.shared.models.IntroVehicle
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.Bone
import com.alertetcl.shared.vehicle3d.Gesture
import com.alertetcl.shared.vehicle3d.IconBackdrop
import com.alertetcl.shared.vehicle3d.StageArea
import com.alertetcl.shared.vehicle3d.Vec3
import com.alertetcl.shared.vehicle3d.WelcomeStage
import com.alertetcl.shared.vehicle3d.WelcomeVehicle
import com.alertetcl.shared.vehicle3d.WelcomeVehicle.Entrance
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WelcomeVehicleTest {
    private val phone = StageArea(width = 430.0, height = 932.0, top = 110.0, bottom = 560.0)

    private fun stage(step: IntroStep = IntroStep.WELCOME, area: StageArea = phone, startsInIcon: Boolean = false, isStill: Boolean = false) =
        WelcomeStage(step, area, startsInIcon, isStill)

    private fun WelcomeStage.vehicle(entrance: Entrance = Entrance.ROAD, of: VehicleModel = VehicleModel.TRAM) =
        WelcomeVehicle(embeddedModel(of), IntroVehicle(of, "C3", "Gare Saint-Paul"), entrance, this)

    /** Où tombe un point du véhicule à l'instant [now], là où il en est, en points d'écran. */
    private fun WelcomeVehicle.onScreen(point: Vec3, now: Double, area: StageArea = phone): Pair<Double, Double> {
        val camera = camera(now, area.width, area.canvasHeight)
        val (dx, dy) = camera.offset(point + actor.pose().bones.getValue(Bone.ROOT).translation)
        return camera.x + dx to camera.y + dy
    }

    private fun WelcomeVehicle.nose(now: Double, area: StageArea = phone) = onScreen(Vec3(0.0, entry.middle - 1.58, 0.8), now, area).first

    private fun WelcomeVehicle.back(now: Double, area: StageArea = phone) = onScreen(Vec3(0.0, entry.middle + 1.58, 0.8), now, area).first

    @Test
    fun itComesOutOfTheIconGreetsAndRests() {
        val stage = stage(startsInIcon = true)
        val vehicle = stage.vehicle(Entrance.ICON)
        val icon = IconBackdrop(phone.width, phone.height)
        val (x, y) = vehicle.onScreen(Vec3(0.0, 0.10, 0.80), now = 0.0)
        assertTrue(abs(x - icon.centerX) < icon.size / 20 && abs(y - icon.centerY) < icon.size / 20, "au départ, il est sur son icône")
        assertEquals(0.0, stage.opening(60.0), "l'icône attend que le tram soit à l'écran")

        stage.open(0.0)
        vehicle.play(0.0, 0.5)
        vehicle.touch()
        assertEquals(Gesture.WAKE, vehicle.actor.gesture, "on n'interrompt pas son réveil")
        assertEquals(0.0, stage.opening(WelcomeStage.OPENS_AFTER))
        vehicle.play(0.5, 2.2)
        assertEquals(1.0, stage.opening(2.2))
        assertEquals(Gesture.GREET, vehicle.actor.gesture)
        vehicle.play(2.2, 5.4)
        assertEquals(Gesture.IDLE, vehicle.actor.gesture)
        assertTrue(!stage.isSettled(2.0) && stage.isSettled(5.4))
    }

    @Test
    fun itDrivesInFromOutsideAndDrivesAway() {
        for (area in listOf(phone, StageArea(width = 1024.0, height = 1366.0, top = 60.0, bottom = 1000.0))) for (of in VehicleModel.entries) {
            val vehicle = stage(IntroStep.LINES, area).vehicle(of = of)
            assertTrue(vehicle.nose(0.0, area) < 0, "$of est hors de l'image avant d'entrer")
            vehicle.play(0.0, 4.0)
            assertTrue(vehicle.nose(4.0, area) < area.width && vehicle.back(4.0, area) > 0, "$of est arrivé : on le voit en entier")
            vehicle.leave()
            vehicle.play(4.0, 4.0 + WelcomeVehicle.GONE_AFTER)
            assertTrue(vehicle.back(5.2, area) > area.width, "$of est parti")
        }
    }

    @Test
    fun itsWheelsAreNeverCutAsItDrivesAway() {
        val screens = listOf(430.0 to 932.0, 375.0 to 667.0, 320.0 to 568.0, 840.0 to 900.0, 1024.0 to 1366.0)
        // Plus la carte du bas est petite, plus le véhicule est bas : elle ne fait jamais moins de 270 points
        val areas = screens.map { (width, height) -> StageArea(width, height, top = 40.0, bottom = height - 270) }
        for (area in areas) for (step in listOf(IntroStep.POSITION, IntroStep.NEWS)) for (of in VehicleModel.entries) {
            val vehicle = stage(step, area).vehicle(of = of)
            vehicle.play(0.0, 4.0)
            vehicle.leave()
            for (image in 0..(60 * WelcomeVehicle.GONE_AFTER).toInt()) {
                val now = 4.0 + image / 60.0
                vehicle.numbers(now)
                for (side in listOf(-0.5, 0.5)) for (along in -15..15) {
                    val (x, y) = vehicle.onScreen(Vec3(side, vehicle.entry.middle + along / 10.0, 0.0), now, area)
                    assertTrue(x > area.width || y < area.canvasHeight, "$of, $step, $area : ($x, $y)")
                }
            }
        }
    }

    @Test
    fun aVehicleSentAwayAsItComesInIsNotSeen() {
        val vehicle = stage(IntroStep.LINES).vehicle()
        vehicle.play(0.0, 0.05)
        vehicle.leave()
        vehicle.play(0.05, 0.1)
        assertTrue(vehicle.back(0.1) > phone.width)
    }

    @Test
    fun itFitsInItsPlaceOnEveryScreen() {
        val small = StageArea(width = 320.0, height = 568.0, top = 40.0, bottom = 250.0)
        for (area in listOf(phone, small)) for (step in IntroStep.entries) for (of in VehicleModel.entries) {
            val vehicle = stage(step, area, isStill = true).vehicle(of = of)
            for (side in listOf(-0.5, 0.5)) for (end in listOf(-1.3, 1.3)) for (top in listOf(0.0, 1.6)) {
                val (x, y) = vehicle.onScreen(Vec3(side, vehicle.entry.middle + end, top), 0.0, area)
                assertTrue(x in 0.0..area.width && y in area.top..area.bottom, "$of, $step : ($x, $y)")
            }
        }
    }

    @Test
    fun itFollowsTheScreensThenLooksAroundForThePosition() {
        val stage = stage()
        val vehicle = stage.vehicle()
        vehicle.play(0.0, 4.0)
        stage.show(IntroStep.LINES, phone, 4.0)
        vehicle.follow("D", null)
        assertEquals(Gesture.JOY, vehicle.actor.gesture)
        vehicle.play(4.0, 7.0)
        assertEquals(Gesture.IDLE, vehicle.actor.gesture)
        stage.show(IntroStep.POSITION, phone, 7.0)
        vehicle.play(7.0, 7.1)
        assertEquals(Gesture.SEARCH, vehicle.actor.gesture)

        val before = stage.camera(7.0, phone.width, middle = 0.0)
        val goal = stage(IntroStep.POSITION).camera(0.0, phone.width, middle = 0.0)
        assertEquals(stage(IntroStep.LINES).camera(0.0, phone.width, middle = 0.0).scale, before.scale, 0.01, "l'appareil photo part d'où il est")
        assertEquals(goal.azimuth, stage.camera(10.0, phone.width, middle = 0.0).azimuth, 0.01, "et rejoint le plan")
    }

    @Test
    fun nothingMovesWhenAnimationsAreReduced() {
        val stage = stage(startsInIcon = true, isStill = true)
        val vehicle = stage.vehicle(Entrance.ICON)
        assertEquals(1.0, stage.opening(0.0))
        assertTrue(stage.isSettled(0.0))
        val before = vehicle.numbers(0.0)
        vehicle.touch()
        assertContentEquals(before, vehicle.numbers(2.0))
    }
}
