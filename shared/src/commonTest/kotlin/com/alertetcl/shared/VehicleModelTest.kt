package com.alertetcl.shared

import com.alertetcl.shared.models.LineRegistry
import com.alertetcl.shared.models.LinesHub
import com.alertetcl.shared.models.TimetableIndex
import com.alertetcl.shared.models.TimetableLineSummary
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.models.VehicleType
import com.alertetcl.shared.util.DemoShowcase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VehicleModelTest {
    private fun vehicle(line: String, fleetNumber: String, type: VehicleType = VehicleType.BUS) = Vehicle(
        id = "ActIV:Vehicle:Bus:$fleetNumber:LOC", latitude = 45.75, longitude = 4.83, bearing = 0.0,
        lineRef = "ActIV:Line::$line:SYTRAL", lineName = line, vehicleType = type, destination = "", delay = 0
    )

    private val index = TimetableIndex(
        validFrom = "2026-12-24", validTo = "2027-03-01",
        lines = listOf("B" to "metro", "F2" to "funicular", "T3" to "tram", "TB11" to "trambus", "C13" to "trolleybus",
            "C12" to "bus", "38" to "bus", "N1" to "ferry").map { (line, mode) -> TimetableLineSummary(line = line, key = line, mode = mode) }
    )

    @Test
    fun theFleetNumberTellsTheRealVehicle() {
        assertEquals(VehicleModel.BUS, VehicleModel.of(vehicle("38", "2701")))
        assertEquals(VehicleModel.ARTICULATED_BUS, VehicleModel.of(vehicle("C12", "2101")))
        assertEquals(VehicleModel.TROLLEYBUS, VehicleModel.of(vehicle("C2", "2814")))
        assertEquals(VehicleModel.TRAMBUS, VehicleModel.of(vehicle("TB11", "4905", VehicleType.TROLLEY)))
    }

    @Test
    fun aReplacementBusIsDrawnAsABusWhateverItsLine() {
        assertEquals(VehicleModel.BUS, VehicleModel.of(vehicle("TB12", "3312", VehicleType.TROLLEY)))
        assertEquals(VehicleModel.ARTICULATED_BUS, VehicleModel.of(vehicle("C13", "1503")))
    }

    @Test
    fun withoutAFleetNumberTheVehicleIsTheOneOfItsLine() {
        LineRegistry.apply(index)
        assertEquals(VehicleModel.TROLLEYBUS, VehicleModel.of(vehicle("C13", "")))
        assertEquals(VehicleModel.TRAMBUS, VehicleModel.of(vehicle("TB11", "", VehicleType.TROLLEY)))
        // Un autocar d'un autre exploitant : son numéro n'est pas du parc urbain.
        assertEquals(VehicleModel.BUS, VehicleModel.of(vehicle("143", "E177048")))
    }

    @Test
    fun railAndBoatsNeedNoNumber() {
        assertEquals(VehicleModel.TRAM, VehicleModel.of(vehicle("T3", "874", VehicleType.TRAM)))
        assertEquals(VehicleModel.NAVIGONE, VehicleModel.of(vehicle("N1", "112", VehicleType.NAVIGONE)))
    }

    @Test
    fun eachLineHasItsVehicle() {
        LineRegistry.apply(index)
        val models = listOf("B", "F2", "T3", "TB11", "C13", "C12", "38", "N1").map { VehicleModel.ofLine(it) }
        assertEquals(
            listOf(VehicleModel.METRO, VehicleModel.FUNICULAR, VehicleModel.TRAM, VehicleModel.TRAMBUS, VehicleModel.TROLLEYBUS,
                VehicleModel.BUS, VehicleModel.BUS, VehicleModel.NAVIGONE),
            models
        )
        // Une ligne absente de l'index : la règle sur le nom prend le relais.
        assertEquals(VehicleModel.TRAMBUS, VehicleModel.ofLine("TB99"))
        assertEquals(VehicleModel.BUS, VehicleModel.ofLine("999"))
    }

    @Test
    fun theDemoModeOpensAnyModelFollowedLive() {
        val live = VehicleModel.entries - setOf(VehicleModel.METRO, VehicleModel.FUNICULAR)
        live.forEach { model -> assertEquals(model, DemoShowcase.touchedVehicle("fiche-${model.key}")?.let { VehicleModel.of(it) }) }
        assertEquals("2101", DemoShowcase.touchedVehicle("bandeau")?.fleetNumber)
        assertNull(DemoShowcase.touchedVehicle("arret"))
        assertNull(DemoShowcase.touchedVehicle(null))
    }

    @Test
    fun eachFamilyOfLinesIsHeadedByItsVehicle() {
        assertEquals(
            listOf("Métro et funiculaire" to VehicleModel.METRO, "Tram" to VehicleModel.TRAM, "Trambus" to VehicleModel.TRAMBUS,
                "Lignes C" to VehicleModel.TROLLEYBUS, "Bus" to VehicleModel.BUS, "Navette fluviale" to VehicleModel.NAVIGONE),
            LinesHub.sections(index).map { it.title to it.vehicle }
        )
    }
}
