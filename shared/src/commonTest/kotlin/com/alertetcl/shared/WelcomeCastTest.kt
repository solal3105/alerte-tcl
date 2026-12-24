package com.alertetcl.shared

import com.alertetcl.shared.models.IntroVehicle
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.WelcomeCast
import com.alertetcl.shared.vehicle3d.WelcomeVehicle.Entrance
import kotlin.test.Test
import kotlin.test.assertEquals

class WelcomeCastTest {
    private val tram = IntroVehicle(VehicleModel.TRAM)
    private val metro = IntroVehicle(VehicleModel.METRO, "D", "Gare de Vénissieux")
    private val bus = IntroVehicle(VehicleModel.BUS, "38")

    private fun WelcomeCast.models() = members.map { it.vehicle.model to it.isLeaving }

    @Test
    fun aNewVehicleComesInWhileTheOtherLeaves() {
        val cast = WelcomeCast(tram, Entrance.ICON).bringing(metro)
        assertEquals(listOf(VehicleModel.TRAM to true, VehicleModel.METRO to false), cast.models())
        assertEquals(Entrance.ROAD, cast.members.last().entrance)
        assertEquals(listOf(VehicleModel.METRO to false), cast.without(cast.members.first().id).models())
        assertEquals(listOf(VehicleModel.METRO to true, VehicleModel.BUS to false), cast.bringing(bus).models(), "jamais plus de deux")
    }

    @Test
    fun aLineOfTheSameKindOnlyChangesTheSign() {
        val cast = WelcomeCast(tram, Entrance.ICON).bringing(metro)
        val other = cast.bringing(metro.copy(line = "A"))
        assertEquals(cast.members.map { it.id }, other.members.map { it.id })
        assertEquals("A", other.members.last().vehicle.line)
    }

    @Test
    fun everybodyLeavesAtTheEnd() = assertEquals(listOf(VehicleModel.TRAM to true), WelcomeCast(tram, Entrance.ICON).leaving().models())
}
