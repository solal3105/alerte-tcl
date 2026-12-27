package com.alertetcl.shared

import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.models.VelovDistances
import com.alertetcl.shared.models.VelovPlace
import com.alertetcl.shared.models.VelovPlaceKind
import com.alertetcl.shared.models.VelovStation
import com.alertetcl.shared.models.VelovStationCard
import com.alertetcl.shared.models.VelovTripSearch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** « Où allez-vous ? » : les lieux du géocodage de l'IGN, les stations par leur nom, et les distances écrites. */
class VelovPlaceTest {
    /** Une réponse réelle du service, raccourcie : deux arrêts du même lieu, une rue, une adresse dans la Drôme. */
    private val response = """
        {"type":"FeatureCollection","features":[
          {"type":"Feature","geometry":{"type":"Point","coordinates":[4.857858,45.76167]},
           "properties":{"name":["Gare Part-Dieu Vivier Merle"],"category":["station de métro","transport","équipement de transport"],
             "city":["Lyon","Lyon 3e Arrondissement"],"postcode":["69003"],"_type":"poi"}},
          {"type":"Feature","geometry":{"type":"Point","coordinates":[4.857900,45.76170]},
           "properties":{"name":["Gare Part-Dieu Vivier Merle"],"category":["station de tramway","transport"],
             "city":["Lyon","Lyon 3e Arrondissement"],"_type":"poi"}},
          {"type":"Feature","geometry":{"type":"Point","coordinates":[4.853948,45.761655]},
           "properties":{"name":["Hôpital de la Croix Rousse"],"category":["hôpital"],"city":["Lyon 4e Arrondissement","Lyon"],"_type":"poi"}},
          {"type":"Feature","geometry":{"type":"Point","coordinates":[4.8521,45.7601]},
           "properties":{"label":"Rue de la Part-Dieu 69003 Lyon","name":"Rue de la Part-Dieu","postcode":"69003","city":"Lyon","type":"street","_type":"address"}},
          {"type":"Feature","geometry":{"type":"Point","coordinates":[5.1,45.0]},
           "properties":{"name":"Chemin de la Part Dieu","postcode":"26300","city":"Chatuzange-le-Goubet","_type":"address"}},
          {"type":"Feature","geometry":{"type":"Point","coordinates":[4.8798,45.7719]},
           "properties":{"name":"12 Rue Francis de Pressensé","postcode":"69100","city":"Villeurbanne","_type":"address"}}
        ]}
    """.trimIndent()

    private fun places(): List<VelovPlace> =
        VelovPlace.fromGeocoder((Json.parseToJsonElement(response) as JsonObject).getValue("features") as JsonArray)

    @Test
    fun placesFarFromLyonAndDuplicatesAreLeftOut() {
        assertEquals(
            listOf("Gare Part-Dieu Vivier Merle", "Hôpital de la Croix Rousse", "Rue de la Part-Dieu", "12 Rue Francis de Pressensé"),
            places().map { it.name }
        )
    }

    @Test
    fun eachPlaceSaysWhereItIsAndWhatItIs() {
        assertEquals(listOf("Lyon 3e", "Lyon 4e", "Lyon 3e", "Villeurbanne"), places().map { it.area })
        assertEquals(
            listOf(VelovPlaceKind.TRANSPORT, VelovPlaceKind.PLACE, VelovPlaceKind.PLACE, VelovPlaceKind.PLACE),
            places().map { it.kind }
        )
        assertEquals(LatLng(45.76167, 4.857858), places().first().coordinate)
        assertEquals("Lyon 1er", VelovPlace.area(listOf("Lyon"), "69001"))
        assertEquals("Lyon", VelovPlace.area(listOf("Lyon"), null))
    }

    private fun station(id: Int, name: String) = VelovStation(id = id, name = name, lat = 45.76, lng = 4.85, bikes = 3, stands = 27, capacity = 30)

    @Test
    fun stationsAreFoundByTheirNameWhateverTheAccents() {
        val stations = listOf(station(1, "3082 - PART-DIEU / VILLETTE"), station(2, "1001 - HÔTEL DE VILLE"), station(3, "3010 - GARE PART-DIEU"))
        assertEquals(listOf(1, 3), VelovTripSearch.stations("part-d", stations).map { it.id })
        assertEquals(listOf(3), VelovTripSearch.stations("gare part", stations).map { it.id })
        assertEquals(listOf(2), VelovTripSearch.stations("hotel", stations).map { it.id })
        assertTrue(VelovTripSearch.stations(" ", stations).isEmpty())
    }

    @Test
    fun aProposedPlaceSaysHowFarItIs() {
        val here = LatLng(45.7600, 4.8300)
        val gare = places().first()
        assertEquals("Lyon 3e · 2,2 km", VelovTripSearch.detail(gare, here))
        assertEquals("Lyon 3e", VelovTripSearch.detail(gare, null))
        val villette = station(1, "3082 - PART-DIEU / VILLETTE")
        assertEquals("1,6 km · 30 bornes", VelovTripSearch.detail(VelovPlace.station(villette), here, villette))
    }

    @Test
    fun distancesAreWrittenInMinutesNearbyAndInKilometresFurther() {
        assertEquals("50 m", VelovDistances.distance(12.0))
        assertEquals("650 m", VelovDistances.distance(640.0))
        assertEquals("1 km", VelovDistances.distance(1010.0))
        assertEquals("2,8 km", VelovDistances.distance(2760.0))
        assertEquals("8 min à pied", VelovDistances.away(500.0))
        assertEquals("2 km", VelovDistances.away(2000.0))
        assertEquals(13, VelovDistances.rideMinutes(2550.0))
    }

    @Test
    fun theCompactCardSaysHowFarAndHowBigTheStationIs() {
        val villette = station(1, "3082 - PART-DIEU / VILLETTE")
        assertEquals("30 bornes", VelovStationCard.subtitle(villette, null))
        assertEquals("3 min à pied · 30 bornes", VelovStationCard.subtitle(villette, LatLng(45.7618, 4.85)))
        assertEquals("1 borne", VelovStationCard.capacity(villette.copy(capacity = 1)))
        assertNull(VelovStationCard.capacity(villette.copy(capacity = 0)))
    }
}
