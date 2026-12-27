package com.alertetcl.shared

import com.alertetcl.shared.design.ApproachTrack
import com.alertetcl.shared.design.VehicleDrawing
import com.alertetcl.shared.models.VehicleModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VehicleTracksTest {
    @Test
    fun theVehicleIsBetweenTheLastStopItReachedAndTheNext() {
        for (stopsBefore in 0..4) {
            val track = ApproachTrack(width = 285.0, stopsBefore)
            // Devant lui : autant d'arrêts qu'il lui en reste avant celui de l'usager, et aucun de plus
            assertEquals(stopsBefore, track.stops.count { it > track.front })
            assertFalse(track.isCut)
        }
    }

    @Test
    fun allTheLinesHaveTheSameScale() {
        val tracks = (0..9).map { ApproachTrack(width = 285.0, it) }
        assertEquals(1, tracks.map { it.stops }.distinct().size)
        assertTrue(tracks.zipWithNext().all { (near, far) -> far.front <= near.front })
        // Le plus loin est au début de la voie, sans en sortir : on ne dessine pas plus de quatre arrêts, la voie dit qu'il en manque
        assertEquals(tracks[4].front, tracks[9].front)
        assertEquals(ApproachTrack.VEHICLE_WIDTH, tracks[9].front, 0.001)
        assertEquals((5..9).toList(), tracks.indices.filter { tracks[it].isCut })
    }

    @Test
    fun inItsSheetAVehicleStandsWhollyUnderTheText() {
        val sheet = VehicleDrawing.Place.SHEET
        for (model in VehicleModel.entries) assertTrue(sheet.height(model) <= 170.0, model.key)
        assertEquals(88.0, sheet.scale(VehicleModel.BUS))
        // Ailleurs, tous sont à la même échelle : un trambus reste plus haut qu'un bus
        assertEquals(1, VehicleModel.entries.map { VehicleDrawing.Place.BANNER.scale(it) }.distinct().size)
    }
}
