package com.alertetcl.shared

import com.alertetcl.shared.geo.GeoJsonPath
import com.alertetcl.shared.geo.fastDistance2D
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Les tracés que l'application apporte : pour un premier lancement sans réseau, et toujours pour le Rhônexpress. */
class EmbeddedLinesTest {
    private val lines = File("../AlerteTCL/Resources/tcl_transit_lines.json").readText()

    @Test
    fun theyAreTheSameOnBothPlatforms() = assertEquals(lines, File("../androidApp/src/main/assets/tcl_transit_lines.json").readText())

    @Test
    fun theAirportLineIsATramThatFollowsItsTrack() {
        val pieces = Json.parseToJsonElement(lines).jsonArray.map { it.jsonObject }.filter { it.getValue("name").jsonPrimitive.content == "RX" }
        assertEquals(setOf("TRAMWAY"), pieces.map { it.getValue("familyTransport").jsonPrimitive.content }.toSet())
        val steps = pieces.map { Json.decodeFromJsonElement(GeoJsonPath, it.getValue("coordinates")).points }
            .flatMap { it.zipWithNext(::fastDistance2D) }
        assertTrue(steps.sum() > 20_000, "${steps.sum()} m")
        assertTrue(steps.max() < 2_000, "une droite de ${steps.max()} m")
    }
}
