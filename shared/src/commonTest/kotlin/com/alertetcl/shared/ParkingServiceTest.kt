package com.alertetcl.shared

import com.alertetcl.shared.geo.GeoRegion
import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.models.ParkingType
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.services.ParkingService
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ParkingServiceTest {
    /** 1 500 arceaux dans un même carré, et un à trois kilomètres de là. */
    private val racks = List(1500) { LatLng(45.7501 + it * 0.000005, 4.8301 + it * 0.000005) } + LatLng(45.7790, 4.8305)
    private val near = GeoRegion(LatLng(45.7535, 4.8335), 0.003, 0.003)
    private val wider = GeoRegion(near.center, 0.03, 0.003)

    private val requests = mutableListOf<Url>()

    /** Comme GeoServer : ce que contient le rectangle demandé, mille à la fois. */
    private val service = ParkingService(HttpClient(MockEngine { request ->
        requests += request.url
        val (west, south, east, north) = request.url.box()
        val inside = racks.withIndex().filter { (_, rack) -> rack.longitude in west..east && rack.latitude in south..north }
        val page = inside.drop(request.url.parameters["startIndex"]?.toInt() ?: 0).take(1000)
        val features = page.joinToString { (gid, rack) ->
            """{"geometry":{"type":"Point","coordinates":[${rack.longitude},${rack.latitude}]},"properties":{"gid":$gid,"capacite":10}}"""
        }
        respond("""{"features":[$features],"numberMatched":${inside.size}}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
    }) {
        install(HttpTimeout)
        install(ContentNegotiation) { json(HttpClientProvider.json) }
    })

    private fun Url.box() = checkNotNull(parameters["bbox"]).split(",").map(String::toDouble)

    @Test
    fun everyPageIsRead() = runTest {
        assertEquals(1500, service.fetchParkingsInRegion(ParkingType.BIKE, near).size)
        assertEquals(listOf(null, "1000"), requests.map { it.parameters["startIndex"] })
    }

    @Test
    fun aPlaceAlreadySeenAsksForNothing() = runTest {
        val first = service.fetchParkingsInRegion(ParkingType.BIKE, near)
        requests.clear()
        assertEquals(first, service.fetchParkingsInRegion(ParkingType.BIKE, near))
        assertTrue(requests.isEmpty())
    }

    /** La carte recule : ce qui était là reste, une seule fois, et ce qui manquait arrive. */
    @Test
    fun aWiderMapAddsWhatWasMissing() = runTest {
        service.fetchParkingsInRegion(ParkingType.BIKE, near)
        val all = service.fetchParkingsInRegion(ParkingType.BIKE, wider)
        assertEquals(racks.size, all.size)
        assertEquals(racks.size, all.map { it.id }.toSet().size)
    }
}
