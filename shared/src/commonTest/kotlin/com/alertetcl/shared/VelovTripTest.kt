package com.alertetcl.shared

import com.alertetcl.shared.VelovForecastSamples.MONDAY_EVENING
import com.alertetcl.shared.VelovForecastSamples.bundle
import com.alertetcl.shared.VelovForecastSamples.logit
import com.alertetcl.shared.VelovForecastSamples.probability
import com.alertetcl.shared.VelovForecastSamples.stairs
import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.models.AvailabilityColor
import com.alertetcl.shared.models.VelovFilter
import com.alertetcl.shared.models.VelovForecastModel
import com.alertetcl.shared.models.VelovForecastSite
import com.alertetcl.shared.models.VelovPlace
import com.alertetcl.shared.models.VelovPlaceKind
import com.alertetcl.shared.models.VelovStation
import com.alertetcl.shared.models.VelovTripDraft
import com.alertetcl.shared.models.VelovTripField
import com.alertetcl.shared.models.VelovTripPlanner
import com.alertetcl.shared.models.VelovTripTexts
import com.alertetcl.shared.models.VelovTripZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Le choix des stations d'un trajet, avec un modèle écrit à la main où la chance ne dépend que de la
 * latitude : au départ, la station la plus proche se vide, la suivante garde ses vélos ; à l'arrivée, la
 * plus proche se remplit, celle d'au-delà garde des places.
 */
class VelovTripTest {
    private val latitude = 45.7600
    private fun north(meters: Double) = latitude + meters / 111_320.0

    private fun station(id: Int, meters: Double, bikes: Int, stands: Int) = VelovStation(
        id = id, name = "$id - STATION $id", lat = north(meters), lng = 4.8300,
        bikes = bikes, ebikes = 0, mbikes = bikes, stands = stands, capacity = 20
    )

    // La destination est à 2 km au sud du départ.
    private val start = VelovPlace.position(LatLng(latitude, 4.8300))
    private val destination = VelovPlace("Gare", "Lyon 3e", LatLng(north(-2000.0), 4.8300), VelovPlaceKind.TRANSPORT)

    private val emptying = station(1, 100.0, bikes = 1, stands = 19)   // 20 % d'y trouver un vélo
    private val keeping = station(2, 250.0, bikes = 6, stands = 14)    // 80 %
    private val filling = station(3, -1920.0, bikes = 19, stands = 1)  // 20 % d'y trouver une place
    private val roomy = station(4, -2300.0, bikes = 4, stands = 16)    // 95 %
    private val stations = listOf(emptying, keeping, filling, roomy)

    /** Quatre bandes de latitude : la station de l'arrivée au sud, celle d'avant, puis les deux du départ. */
    private val model = VelovForecastModel(
        bundle(
            variables = listOf("lat"),
            forests = mapOf(
                "velos_p1" to probability(stairs(listOf(-2100.0, -1000.0, 175.0).map(::north), listOf(0.5, 0.5, 0.2, 0.8).map(::logit))),
                "bornes_p1" to probability(stairs(listOf(-2100.0, -1000.0, 175.0).map(::north), listOf(0.95, 0.2, 0.5, 0.5).map(::logit)))
            ),
            stations = stations.map { VelovForecastSite(id = it.id, lat = it.lat, lon = it.lng) }
        )
    )

    private fun plan(
        model: VelovForecastModel? = this.model,
        from: VelovPlace = start,
        to: VelovPlace = destination,
        step: Int = 0,
        departureId: Int? = null,
        arrivalId: Int? = null
    ) = VelovTripPlanner(model, stations, MONDAY_EVENING).plan(from, to, step, VelovFilter.ALL, departureId, arrivalId)

    @Test
    fun theNearestSafeStationsAreChosenAndTheSkippedOnesAreExplained() {
        val trip = assertNotNull(plan().trip)
        assertEquals(keeping, trip.departure.chosen.station)
        assertEquals(roomy, trip.arrival.chosen.station)
        assertEquals("Prendre à Station 2", trip.departure.chosen.title)
        assertEquals("4 min à pied · 6 vélos en ce moment · probable", trip.departure.chosen.detail)
        assertEquals("Rendre à Station 4", trip.arrival.chosen.title)
        assertTrue(trip.arrival.chosen.detail.startsWith("5 min à pied de votre arrivée · "))
        assertTrue(trip.arrival.chosen.detail.endsWith(" places vers 19 h · quasi sûr"))
        assertEquals("Arrivée vers 19 h 05 · environ 13 min à vélo, 3,3 km", trip.timing)
        assertEquals("Station 1, plus proche, risque d'être vide à votre arrivée.", trip.departure.note)
        assertEquals("Station 3, plus près de votre arrivée, risque d'être pleine vers 19 h.", trip.arrival.note)
    }

    @Test
    fun eachEndSumsUpItsStationsInOneSentence() {
        val trip = assertNotNull(plan().trip)
        assertEquals(
            "Une des 2 stations à moins de 600 m de votre départ devrait avoir un vélo quand vous y arriverez à pied.",
            trip.departure.summary
        )
        assertEquals(
            "Une des 2 stations à moins de 600 m de votre arrivée devrait avoir une place quand vous y arriverez à vélo.",
            trip.arrival.summary
        )
        val electric = assertNotNull(VelovTripPlanner(model, stations, MONDAY_EVENING).plan(start, destination, 0, VelovFilter.ELECTRIC, null, null).trip)
        assertTrue(electric.departure.summary.contains("un vélo électrique"))
    }

    @Test
    fun eachEndListsTheChosenStationFirstThenTheNearest() {
        val trip = assertNotNull(plan().trip)
        assertEquals(listOf(keeping, emptying), trip.departure.options.map { it.station })
        assertEquals(listOf(true, false), trip.departure.options.map { it.chosen })
        assertEquals("Station 1", trip.departure.options.last().title)
        assertEquals("2 min à pied · 1 vélo en ce moment · peu probable", trip.departure.options.last().detail)
        assertEquals(listOf(roomy, filling), trip.arrival.options.map { it.station })
        assertEquals(trip.departure.options, trip.departure.listed)
    }

    @Test
    fun theMapShowsTheCountNowAtTheStartAndTheForecastRangeAtTheEnd() {
        val trip = assertNotNull(plan().trip)
        assertEquals("6", trip.departure.chosen.label)
        assertEquals(AvailabilityColor.GREEN, trip.departure.chosen.availability)
        assertEquals(AvailabilityColor.RED, trip.departure.options.last().availability)
        assertEquals(AvailabilityColor.GREEN, trip.arrival.chosen.availability)
        assertTrue(trip.arrival.chosen.detail.contains(trip.arrival.chosen.label.replace("–", " à ")), "la fourchette prévue")
    }

    @Test
    fun aStationChosenByHandIsKeptWithoutExplanation() {
        val trip = assertNotNull(plan(departureId = emptying.id).trip)
        assertEquals(emptying, trip.departure.chosen.station)
        assertEquals("Prendre à Station 1", trip.departure.chosen.title)
        assertNull(trip.departure.note)
        assertEquals("Station 3, plus près de votre arrivée, risque d'être pleine vers 19 h.", trip.arrival.note)
    }

    @Test
    fun withoutForecastTheCountNowDecides() {
        val trip = assertNotNull(plan(model = null).trip)
        assertEquals(keeping, trip.departure.chosen.station)
        assertEquals(roomy, trip.arrival.chosen.station)
        assertEquals("4 min à pied · 6 vélos en ce moment", trip.departure.chosen.detail)
        assertEquals("5 min à pied de votre arrivée · 16 places en ce moment", trip.arrival.chosen.detail)
        assertEquals("Station 1, plus proche, a peu de vélos en ce moment.", trip.departure.note)
        assertEquals("Station 3, plus près de votre arrivée, a peu de places en ce moment.", trip.arrival.note)
        assertEquals("Une des 2 stations à moins de 600 m de votre départ a au moins 3 vélos en ce moment.", trip.departure.summary)
        assertEquals("Une des 2 stations à moins de 600 m de votre arrivée a au moins 3 places en ce moment.", trip.arrival.summary)
    }

    @Test
    fun aLaterDepartureIsJudgedAndWrittenAtItsHour() {
        val trip = assertNotNull(plan(step = 8).trip)
        assertEquals("Arrivée vers 21 h 05 · environ 13 min à vélo, 3,3 km", trip.timing)
        assertTrue(trip.departure.chosen.detail.startsWith("4 min à pied · "))
        assertTrue(trip.departure.chosen.detail.endsWith(" vélos vers 20 h 50 · probable"))
        val label = trip.departure.chosen.label
        assertTrue(trip.departure.chosen.detail.contains(label.replace("–", " à ")), "le marqueur montre la fourchette de la ligne")
    }

    @Test
    fun theMarkersShowTheBikesTheMapCountsAtTheStartAndThePlacesAtTheEnd() {
        assertEquals(VelovFilter.MECHANICAL, VelovTripTexts.symbol(VelovTripZone.DEPARTURE, VelovFilter.ALL))
        assertEquals(VelovFilter.MECHANICAL, VelovTripTexts.symbol(VelovTripZone.DEPARTURE, VelovFilter.STANDS))
        assertEquals(VelovFilter.ELECTRIC, VelovTripTexts.symbol(VelovTripZone.DEPARTURE, VelovFilter.ELECTRIC))
        assertEquals(VelovFilter.STANDS, VelovTripTexts.symbol(VelovTripZone.ARRIVAL, VelovFilter.ELECTRIC))
        assertEquals("Départ", VelovTripTexts.zone(VelovTripZone.DEPARTURE))
        assertEquals("Arrivée", VelovTripTexts.zone(VelovTripZone.ARRIVAL))
        assertEquals(VelovTripZone.ARRIVAL, VelovTripZone.DEPARTURE.other)
        val trip = assertNotNull(plan().trip)
        assertEquals(trip.arrival, trip.end(VelovTripZone.DEPARTURE.other))
    }

    @Test
    fun aCloseDestinationNeedsNoBike() {
        val near = VelovPlace("Tout près", null, LatLng(north(-500.0), 4.8300), VelovPlaceKind.PLACE)
        val answer = plan(to = near)
        assertNull(answer.trip)
        assertEquals("Votre arrivée est à 8 min à pied : le vélo ne vous ferait pas gagner de temps.", answer.problem)
    }

    @Test
    fun noStationWithin600MetresIsSaidPlainly() {
        val nowhere = VelovPlace("Campagne", null, LatLng(north(-6000.0), 4.8300), VelovPlaceKind.PLACE)
        assertEquals(VelovTripPlanner.NO_END, plan(to = nowhere).problem)
        assertEquals(VelovTripPlanner.NO_START, plan(from = nowhere).problem)
    }

    @Test
    fun theStartIsNamedPlainly() {
        assertEquals("Depuis votre position", VelovTripTexts.from(start))
        assertEquals("Depuis Station 2", VelovTripTexts.from(VelovPlace.station(keeping)))
    }

    @Test
    fun theSearchStartsFromThePositionAndClosesOnceBothEndsAreKnown() {
        val searching = VelovTripDraft.EMPTY.beginSearch(start)
        assertEquals(start, searching.from)
        assertEquals(VelovTripField.TO, searching.field)
        assertTrue(searching.searching)
        val chosen = searching.choose(destination)
        assertEquals(destination, chosen.to)
        assertTrue(chosen.complete)
        assertFalse(chosen.searching)
    }

    @Test
    fun withoutPositionTheSearchAsksForTheStartFirst() {
        val searching = VelovTripDraft.EMPTY.beginSearch(null)
        assertEquals(VelovTripField.FROM, searching.field)
        val fromChosen = searching.choose(VelovPlace.station(keeping))
        assertEquals(VelovTripField.TO, fromChosen.field)
        assertTrue(fromChosen.searching)
        assertEquals(VelovTripDraft.EMPTY, fromChosen.cancelSearch())
    }

    @Test
    fun startingFromAStationAsksWhereToGoAndSwappingKeepsTheTrip() {
        val draft = VelovTripDraft.EMPTY.startFrom(keeping)
        assertEquals(keeping.id, draft.from?.stationId)
        assertEquals(VelovTripField.TO, draft.field)
        val trip = draft.choose(destination)
        val swapped = trip.swap()
        assertEquals(destination, swapped.from)
        assertEquals(keeping.id, swapped.to?.stationId)
        assertEquals(trip.copy(searching = false), trip.cancelSearch())
    }
}
