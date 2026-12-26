package com.alertetcl.shared

import com.alertetcl.shared.design.PicturePose
import com.alertetcl.shared.design.Placement
import com.alertetcl.shared.design.StageArea
import com.alertetcl.shared.design.StageShot
import com.alertetcl.shared.design.WelcomeFace
import com.alertetcl.shared.design.WelcomeMove
import com.alertetcl.shared.design.WelcomePicture
import com.alertetcl.shared.design.WelcomeStage
import com.alertetcl.shared.models.IntroEnding
import com.alertetcl.shared.models.IntroStep
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WelcomeStageTest {
    /** Du plus petit téléphone à la tablette. */
    private val areas = listOf(
        StageArea(320.0, 568.0, top = 20.0, bottom = 250.0, mapCenter = 290.0), StageArea(393.0, 852.0, top = 59.0, bottom = 560.0, mapCenter = 440.0),
        StageArea(430.0, 932.0, top = 85.0, bottom = 372.0, mapCenter = 480.0), StageArea(1024.0, 1366.0, top = 24.0, bottom = 1000.0, mapCenter = 700.0)
    )
    private val shots = areas.flatMap { area -> IntroStep.entries.map { StageShot(it, area) } }

    @Test
    fun theVehicleAndItsPinFitInTheFreeRoom() {
        for (shot in shots) for (picture in WelcomePicture.entries) {
            val place = shot.vehicle(picture)
            assertTrue(place.x - picture.body.halfWidth * place.scale >= 0 && place.x + picture.body.halfWidth * place.scale <= shot.area.width, "$shot $picture")
            assertTrue(place.y - picture.body.height * place.scale >= shot.area.top && place.y <= shot.area.bottom, "$shot $picture")
            if (shot.hasPin) assertTrue(shot.pin(picture).let { it.x + 0.27 * it.scale } <= shot.area.width, "$shot $picture")
        }
    }

    @Test
    fun onceThePositionIsGivenThePinSinksWhereTheMapOpens() {
        for (area in areas) for (picture in WelcomePicture.entries) {
            val shot = StageShot(IntroStep.POSITION, area)
            val located = shot.copy(ending = IntroEnding.LOCATED)
            val pin = located.pin(picture)
            assertEquals(area.width / 2, pin.x, 1e-9)
            assertEquals(area.mapCenter, pin.y, 1e-9)
            assertEquals(shot.pin(picture).x - shot.vehicle(picture).x, pin.x - located.vehicle(picture).x, 1e-9, "le véhicule reste à côté de lui")
            assertEquals(shot.vehicle(picture), shot.copy(ending = IntroEnding.AWAY).vehicle(picture))
        }
    }

    @Test
    fun aVehicleComesFromOutsideTheScreenAndGoesOutOfIt() {
        for (shot in shots) {
            val arrival = WelcomeMove.arrival(shot)
            assertTrue(right(arrival.at(0.0), WelcomePicture.DRAWING, shot) <= 1, "$shot")
            assertTrue(arrival.duration in 0.9..4.0, "$shot : ${arrival.duration} s")
            for (picture in WelcomePicture.entries) {
                val departure = WelcomeMove.departure(picture)
                assertTrue(left(departure.at(departure.duration), picture, shot) >= shot.area.width, "$shot $picture")
            }
        }
    }

    @Test
    fun thePinFallsFromAboveTheScreen() {
        for (shot in shots.filter { it.hasPin }) for (picture in WelcomePicture.entries) {
            val place = shot.pin(picture)
            assertTrue(place.y + WelcomeMove.pinFall(shot, picture).at(0.0).y * place.scale < 0, "$shot $picture")
        }
    }

    @Test
    fun everyMoveStartsOrEndsAtRest() {
        for (shot in shots) assertRest(WelcomeMove.arrival(shot).let { it.at(it.duration) })
        for (picture in WelcomePicture.entries) assertRest(WelcomeMove.departure(picture).at(0.0))
        for (move in listOf(WelcomeMove.JOY, WelcomeMove.PIN_WAITS)) {
            assertRest(move.at(0.0))
            assertRest(move.at(move.duration))
        }
        for (shot in shots.filter { it.hasPin }) for (picture in WelcomePicture.entries) assertRest(WelcomeMove.pinFall(shot, picture).let { it.at(it.duration) })
        for (move in listOf(WelcomeMove.PIN_SINKS, WelcomeMove.PIN_LEAVES)) {
            assertRest(move.at(0.0))
            assertTrue(move.at(move.duration).scaleY in 0.0..0.01, "il a disparu, mais garde une taille")
        }
        assertEquals(WelcomeStage.MAP_OPENS_AFTER, generateSequence(0.0) { it + 0.01 }.first { WelcomeMove.PIN_SINKS.at(it).scaleX < 0.6 }, 0.1)
    }

    @Test
    fun everyMoveIsSmooth() {
        val moves = shots.map { WelcomeMove.arrival(it) } + WelcomePicture.entries.map { WelcomeMove.departure(it) } +
            shots.map { WelcomeMove.pinFall(it, WelcomePicture.FILM) } + listOf(WelcomeMove.JOY, WelcomeMove.PIN_WAITS, WelcomeMove.PIN_LEAVES)
        for (move in moves) {
            val poses = generateSequence(0.0) { it + 1 / 120.0 }.takeWhile { it <= move.duration }.map { move.at(it) }.toList()
            for ((first, second, third) in poses.windowed(3)) for (of in listOf(PicturePose::x, PicturePose::y, PicturePose::scaleX, PicturePose::scaleY)) {
                assertEquals(of(second) - of(first), of(third) - of(second), 0.2, "${of.name} : $first $second $third")
            }
        }
    }

    @Test
    fun theBlueSectorStartsBehindTheVehicle() {
        for (shot in shots) assertTrue(shot.tipY in shot.area.top..shot.vehicle(WelcomePicture.FILM).y, "$shot")
    }

    @Test
    fun itBlinksWithoutOverlap() {
        val blinks = WelcomeFace.BLINKS
        for ((one, next) in blinks.zipWithNext()) assertTrue(next > one + WelcomeFace.BLINK)
        assertTrue(blinks.last() + WelcomeFace.BLINK < WelcomeFace.PERIOD)
    }

    private fun assertRest(pose: PicturePose) {
        val away = listOf(pose.x, pose.y, pose.tilt, pose.scaleX - 1, pose.scaleY - 1, pose.shadow.scaleX - 1, pose.shadow.alpha - 1)
        assertTrue(away.all { abs(it) < 0.002 }, "$pose")
    }

    /** Les bords gauche et droit de l'image à l'écran, sans compter sa bascule. */
    private fun left(pose: PicturePose, picture: WelcomePicture, shot: StageShot) = edge(pose, shot.vehicle(picture), -picture.frame.baseX)

    private fun right(pose: PicturePose, picture: WelcomePicture, shot: StageShot) = edge(pose, shot.vehicle(picture), picture.frame.width - picture.frame.baseX)

    private fun edge(pose: PicturePose, place: Placement, side: Double) = place.x + (pose.x + side * pose.scaleX) * place.scale
}
