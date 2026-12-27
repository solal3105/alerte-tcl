package com.alertetcl.shared.services

import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.models.MergedStop
import com.alertetcl.shared.models.Passage
import com.alertetcl.shared.models.StopFinder
import com.alertetcl.shared.models.StopMergingEngine
import com.alertetcl.shared.models.TransitStop
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.NetworkConfiguration
import com.alertetcl.shared.network.askRelay
import com.alertetcl.shared.network.dto.PassagesResponse
import com.alertetcl.shared.network.dto.StopFeature
import com.alertetcl.shared.network.safeDecode
import com.alertetcl.shared.network.wholeLayer
import com.alertetcl.shared.util.DemoShowcase
import com.alertetcl.shared.util.parsePassageEpoch
import io.ktor.client.call.body
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlin.concurrent.Volatile

class TransitStopService {
    private val client = HttpClientProvider.client
    private val stopsEndpoint = NetworkConfiguration.PROXY_BASE_URL + "/stops"

    private val stops = KeptList(
        file = "quais.txt",
        columns = { with(it) { listOf("$id", nom, commune, "$latitude", "$longitude", desserte, "$pmr") } },
        item = {
            TransitStop(
                id = it[0].toInt(),
                nom = it[1],
                commune = it[2],
                latitude = it[3].toDouble(),
                longitude = it[4].toDouble(),
                desserte = it[5],
                pmr = it[6].toBoolean()
            )
        },
        fetch = ::download
    )

    /** Tous les arrêts du réseau, gardés sur le téléphone : les quais voisins que desservent les mêmes lignes n'en font qu'un. */
    @Throws(Exception::class)
    suspend fun fetchStops(): List<MergedStop> = withContext(Dispatchers.Default) { StopMergingEngine.merge(stops.get()) }

    @Volatile
    private var finder = StopFinder(emptyList())

    /** Sans attendre le réseau : au tout premier lancement, il ne trouve rien tant que les arrêts ne sont pas arrivés. */
    @Throws(Exception::class)
    suspend fun finder(): StopFinder {
        val kept = stops.kept().orEmpty()
        if (finder.stops !== kept) finder = StopFinder(kept)
        return finder
    }

    private suspend fun download(): List<TransitStop> =
        client.wholeLayer("$stopsEndpoint?f=application/json&limit=10000") { f: StopFeature ->
            LatLng.fromGeoJSON(f.geometry.coordinates)?.let { place ->
                TransitStop(
                    id = f.properties.id,
                    nom = f.properties.nom,
                    commune = f.properties.commune ?: "",
                    latitude = place.latitude,
                    longitude = place.longitude,
                    desserte = TransitStop.withPublicNames(f.properties.desserte ?: ""),
                    pmr = f.properties.pmr ?: false
                )
            }
        }

    @Throws(Exception::class)
    suspend fun fetchPassagesForStop(stopId: Int): List<Passage> {
        // Mode démo (arret) : passages simulés estimés + théoriques.
        if (DemoShowcase.current == "arret") return DemoShowcase.passages(stopId)
        val resp = client.askRelay("/passages?id=$stopId&sortby=heurepassage&sortorder=asc", NetworkConfiguration.HEAVY_TIMEOUT_SECONDS)
        val now = Clock.System.now().epochSeconds
        return safeDecode {
            resp.body<PassagesResponse>().values
                .filter { v -> TransitStop.isDisplayedLine(v.ligne) }
                .filter { v ->
                    val ts = parsePassageEpoch(v.heurepassage) ?: return@filter true
                    ts >= now
                }
                .map { v ->
                    Passage(
                        stopId = v.id,
                        ligne = TransitStop.withPublicNames(v.ligne),
                        direction = v.direction,
                        delaipassage = v.delaipassage,
                        heurepassage = v.heurepassage,
                        type = v.type
                    )
                }
                .sortedBy { parsePassageEpoch(it.heurepassage) ?: Long.MAX_VALUE }
        }
    }

    companion object { val shared = TransitStopService() }
}
