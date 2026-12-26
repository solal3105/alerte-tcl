package com.alertetcl.shared.services

import com.alertetcl.shared.util.DemoShowcase
import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.models.MergedStop
import com.alertetcl.shared.models.Passage
import com.alertetcl.shared.models.StopMergingEngine
import com.alertetcl.shared.models.TransitStop
import com.alertetcl.shared.network.ApiError
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.NetworkConfiguration
import com.alertetcl.shared.network.dto.PassagesResponse
import com.alertetcl.shared.network.dto.StopsResponse
import com.alertetcl.shared.network.safeDecode
import com.alertetcl.shared.network.safeRequest
import com.alertetcl.shared.util.parsePassageEpoch
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock

class TransitStopService {
    private val client = HttpClientProvider.client
    private val stopsEndpoint    = NetworkConfiguration.PROXY_BASE_URL + "/stops"
    private val passagesEndpoint = NetworkConfiguration.PROXY_BASE_URL + "/passages"

    private val stops = KeptList(
        file = "arrets.txt",
        columns = { with(it) { listOf("$id", nom, commune, adresse.orEmpty(), "$latitude", "$longitude", desserte, "$pmr") } },
        item = {
            TransitStop(
                id = it[0].toInt(),
                nom = it[1],
                commune = it[2],
                adresse = it[3].ifEmpty { null },
                latitude = it[4].toDouble(),
                longitude = it[5].toDouble(),
                desserte = it[6],
                pmr = it[7].toBoolean()
            )
        },
        fetch = ::download
    )

    /** Tous les arrêts du réseau, gardés sur le téléphone : les quais voisins que desservent les mêmes lignes n'en font qu'un. */
    @Throws(Exception::class)
    suspend fun fetchStops(): List<MergedStop> = withContext(Dispatchers.Default) { StopMergingEngine.merge(stops.get()) }

    private suspend fun download(): List<TransitStop> {
        val resp = safeRequest {
            client.get("$stopsEndpoint?f=application/json&limit=10000") {
                timeout { requestTimeoutMillis = NetworkConfiguration.DOWNLOAD_TIMEOUT_SECONDS * 1000 }
            }
        }
        if (resp.status != HttpStatusCode.OK) throw ApiError.HttpError(resp.status.value)
        val body: StopsResponse = safeDecode { resp.body() }
        return body.features.mapNotNull { f ->
            val place = LatLng.fromGeoJSON(f.geometry.coordinates) ?: return@mapNotNull null
            TransitStop(
                id = f.properties.id,
                nom = f.properties.nom,
                commune = f.properties.commune ?: "",
                adresse = f.properties.adresse,
                latitude = place.latitude,
                longitude = place.longitude,
                desserte = f.properties.desserte ?: "",
                pmr = f.properties.pmr ?: false
            )
        }
    }

    @Throws(Exception::class)
    suspend fun fetchPassagesForStop(stopId: Int): List<Passage> {
        // Mode démo (arret) : passages simulés estimés + théoriques.
        if (DemoShowcase.current == "arret") return DemoShowcase.passages(stopId)
        val url = "$passagesEndpoint?id=$stopId&sortby=heurepassage&sortorder=asc"
        val resp = safeRequest {
            client.get(url) {
                timeout { requestTimeoutMillis = NetworkConfiguration.HEAVY_TIMEOUT_SECONDS * 1000 }
            }
        }

        if (resp.status != HttpStatusCode.OK) throw ApiError.HttpError(resp.status.value)
        val body: PassagesResponse = safeDecode { resp.body() }

        val now = Clock.System.now().epochSeconds
        val passages = body.values
            .filter { v -> TransitStop.isDisplayedLine(v.ligne) }
            .filter { v ->
                val ts = parsePassageEpoch(v.heurepassage) ?: return@filter true
                ts >= now
            }
            .map { v ->
                Passage(
                    stopId = v.id,
                    ligne = v.ligne,
                    direction = v.direction,
                    delaipassage = v.delaipassage,
                    heurepassage = v.heurepassage,
                    type = v.type
                )
            }
            .sortedBy { parsePassageEpoch(it.heurepassage) ?: Long.MAX_VALUE }
        return passages
    }

    companion object { val shared = TransitStopService() }
}
