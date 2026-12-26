package com.alertetcl.shared

import com.alertetcl.shared.design.WelcomePicture
import com.alertetcl.shared.models.IntroVehicle
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.models.WelcomeCast
import com.alertetcl.shared.models.WelcomeCast.Entrance
import com.alertetcl.shared.models.WelcomeCast.Role
import kotlin.test.Test
import kotlin.test.assertEquals

class WelcomeCastTest {
    private val tram = IntroVehicle(VehicleModel.TRAM)
    private val metro = IntroVehicle(VehicleModel.METRO, "D", "Gare de Vénissieux")
    private val bus = IntroVehicle(VehicleModel.BUS, "38")

    private fun WelcomeCast.roles() = members.map { it.vehicle.model to it.role }

    /** Les images de celui qu'on attend sont peintes. */
    private fun WelcomeCast.painted() = welcoming(members.last().id)

    @Test
    fun aVehicleLeavesOnlyWhenTheNextOneIsPainted() {
        val waiting = WelcomeCast(tram).bringing(metro)
        assertEquals(listOf(VehicleModel.TRAM to Role.PRESENT, VehicleModel.METRO to Role.EXPECTED), waiting.roles())
        assertEquals(VehicleModel.TRAM, waiting.leader?.vehicle?.model)

        val arrived = waiting.painted()
        assertEquals(listOf(VehicleModel.TRAM to Role.LEAVING, VehicleModel.METRO to Role.PRESENT), arrived.roles())
        assertEquals(VehicleModel.METRO, arrived.leader?.vehicle?.model)
        assertEquals(Entrance.ROAD, arrived.leader?.entrance)
        assertEquals(arrived, arrived.painted(), "sa girouette repeinte, il reste")
        assertEquals(listOf(VehicleModel.METRO to Role.PRESENT), arrived.without(arrived.members.first().id).roles())
    }

    @Test
    fun onlyTheLastOneAskedForComes() {
        val metroAsked = WelcomeCast(tram).bringing(metro)
        val busAsked = metroAsked.bringing(bus)
        assertEquals(listOf(VehicleModel.TRAM to Role.PRESENT, VehicleModel.BUS to Role.EXPECTED), busAsked.roles())
        assertEquals(busAsked, busAsked.welcoming(metroAsked.members.last().id), "le métro arrive trop tard")
        assertEquals(listOf(VehicleModel.TRAM to Role.PRESENT), busAsked.bringing(tram.copy(line = "T1")).roles(), "celui qui est là convient")
    }

    @Test
    fun aLineOfTheSameKindOnlyChangesTheSign() {
        val expected = WelcomeCast(tram).bringing(metro)
        for (cast in listOf(expected, expected.painted())) {
            val other = cast.bringing(metro.copy(line = "A"))
            assertEquals(cast.members.map { it.id to it.role }, other.members.map { it.id to it.role })
            assertEquals("A", other.members.last().vehicle.line)
        }
    }

    @Test
    fun nobodyComesOnceTheWelcomeIsOver() {
        val cast = WelcomeCast(tram).bringing(metro)
        assertEquals(listOf(VehicleModel.TRAM to Role.PRESENT), cast.closed().roles())
        assertEquals(listOf(VehicleModel.TRAM to Role.LEAVING), cast.leaving().roles())
        assertEquals(VehicleModel.TRAM, cast.leaving().leader?.vehicle?.model, "le repère reste à côté de lui jusqu'au bout")
    }

    @Test
    fun onlyTheTramOfTheIconIsAFilm() {
        val cast = WelcomeCast(tram).bringing(metro).painted()
        assertEquals(listOf(WelcomePicture.FILM, WelcomePicture.DRAWING), cast.members.map { it.picture(isStill = false) })
        assertEquals(listOf(WelcomePicture.DRAWING, WelcomePicture.DRAWING), cast.members.map { it.picture(isStill = true) }, "rien ne bouge")
        assertEquals(WelcomePicture.DRAWING, cast.bringing(tram).members.last().picture(isStill = false), "revenu par la route, il est comme les autres")
    }
}
