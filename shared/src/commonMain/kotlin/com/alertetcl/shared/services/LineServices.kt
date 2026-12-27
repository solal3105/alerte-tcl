package com.alertetcl.shared.services

import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.geo.LinePath
import com.alertetcl.shared.models.NetworkLine
import com.alertetcl.shared.network.ApiError
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.NetworkConfiguration
import com.alertetcl.shared.network.dto.BusTerminiResponse
import com.alertetcl.shared.network.dto.LineTraceFeature
import com.alertetcl.shared.network.safeDecode
import com.alertetcl.shared.network.safeRequest
import com.alertetcl.shared.network.wholeLayer
import com.alertetcl.shared.network.within
import com.alertetcl.shared.platform.BundledResources
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable

/** Les lignes de [fetch] et leurs tracés, gardées sur le téléphone dans [file]. */
private fun keptLines(file: String, embedded: () -> List<NetworkLine>? = { null }, fetch: suspend () -> List<NetworkLine>) = KeptList(
    file = file,
    columns = { line -> listOf(line.name, "${line.isTram}") + line.paths.map(LinePath::encoded) },
    item = { NetworkLine(name = it[0], isTram = it[1].toBoolean(), paths = it.drop(2).map(LinePath::decoded)) },
    embedded = embedded,
    fetch = fetch
)

/**
 * Réunit les tracés d'une même ligne : Grand Lyon les donne sens par sens et variante par variante. Les lignes sont dans
 * l'ordre du dessin, la plus épaisse à la fin, donc au-dessus.
 */
private fun List<NetworkLine>.joined(): List<NetworkLine> =
    groupBy { it.name }
        .map { (name, parts) -> NetworkLine(name, parts.first().isTram, parts.flatMap { it.paths }.filter { it.size >= 2 }) }
        .sortedBy { MapStyle.routeWidth(it.name) }

class BusLineService {
    private val client = HttpClientProvider.client
    private val baseURL = NetworkConfiguration.PROXY_BASE_URL + "/bus-lines"

    private val lines = keptLines("traces-bus.txt", fetch = ::download)
    private val termini = KeptTable("bouts-bus.txt", fetch = ::downloadTermini)

    /** Toutes les lignes de bus et leurs tracés, gardés sur le téléphone. */
    @Throws(Exception::class)
    suspend fun fetchBusLines(): List<NetworkLine> = lines.get()

    private suspend fun download(): List<NetworkLine> =
        client.wholeLayer("$baseURL?limit=$PAGE_SIZE&f=json") { trace: LineTraceFeature ->
            trace.properties.ligne?.let { NetworkLine(it, isTram = false, trace.geometry.coordinates) }
        }.joined()

    /** Le terminus de chaque sens, `"ligne|A"` / `"ligne|R"`, gardé sur le téléphone. */
    @Throws(Exception::class)
    suspend fun fetchLineTermini(): Map<String, String> = termini.get()

    private suspend fun downloadTermini(): Map<String, String> {
        val resp = safeRequest {
            client.get(NetworkConfiguration.PROXY_BASE_URL + "/bus-termini") {
                timeout { within(NetworkConfiguration.HEAVY_TIMEOUT_SECONDS) }
            }
        }
        if (resp.status != HttpStatusCode.OK) throw ApiError.HttpError(resp.status.value)
        return safeDecode {
            resp.body<BusTerminiResponse>().features
                .mapNotNull { feature ->
                    val ligne = feature.properties.ligne ?: return@mapNotNull null
                    val sens  = feature.properties.sens?.trim()?.lowercase() ?: return@mapNotNull null
                    val dest  = feature.properties.nomDestination ?: return@mapNotNull null
                    val dir   = when (sens) {
                        "aller"  -> "A"
                        "retour" -> "R"
                        else     -> return@mapNotNull null
                    }
                    "${ligne}|${dir}" to dest
                }
                .toMap()
        }
    }

    companion object {
        val shared = BusLineService()

        /** Grand Lyon donne 22 Mo de tracés : une page de 500 fait déjà 6 Mo de texte à garder en mémoire le temps de la lire. */
        private const val PAGE_SIZE = 500
    }
}

class TransitLineService {
    private val client = HttpClientProvider.client
    private val metroFuniUrl = NetworkConfiguration.PROXY_BASE_URL + "/metro-funi-lines"
    private val tramUrl      = NetworkConfiguration.PROXY_BASE_URL + "/tram-lines"

    /** Un morceau de tracé de la copie que l'application apporte. */
    @Serializable
    private class EmbeddedTrace(val name: String, val familyTransport: String, val coordinates: LinePath)

    private val lines = keptLines(file = "traces-rails.txt", embedded = { embedded()?.joined() }, fetch = ::download)

    /** Le métro, les funiculaires, les tramways et le Rhônexpress, avec leurs tracés, gardés sur le téléphone. */
    @Throws(Exception::class)
    suspend fun fetchTransitLines(): List<NetworkLine> = lines.get()

    /** « TRA » chez Grand Lyon, « TRAMWAY » dans la copie que l'application apporte. */
    private fun isTram(family: String) = family.startsWith("TRA", ignoreCase = true)

    private fun embedded(): List<NetworkLine>? = BundledResources.loadJsonString("tcl_transit_lines")?.let { text ->
        HttpClientProvider.json.decodeFromString<List<EmbeddedTrace>>(text)
            .map { NetworkLine(it.name, isTram(it.familyTransport), listOf(it.coordinates)) }
    }

    /**
     * Le Rhônexpress garde le tracé que l'application apporte : Grand Lyon ne donne plus que ses stations, reliées par des droites
     * à travers la ville.
     */
    private suspend fun download(): List<NetworkLine> = coroutineScope {
        val current = listOf(metroFuniUrl, tramUrl).map { async { fetchSection(it) } }.awaitAll().flatten()
        (current + embedded().orEmpty().filter { it.name == "RX" }).joined()
    }

    private suspend fun fetchSection(url: String): List<NetworkLine> =
        client.wholeLayer("$url?limit=30&f=json") { trace: LineTraceFeature ->
            val (name, family) = trace.properties.run { ligne to familleTransport }
            if (name == null || family == null) null else NetworkLine(name, isTram(family), trace.geometry.coordinates)
        }

    companion object { val shared = TransitLineService() }
}

/**
 * Terminus de toutes les lignes (bus, métro, funiculaire, tramway), sous la forme
 * `"ligne|A"` / `"ligne|R"` → nom du terminus. Sert à déduire le sens d'une destination affichée.
 * Il vient des fiches horaires (GTFS), et pour un bus de Grand Lyon s'il le donne ; une section
 * indisponible est simplement absente : le sens reste indéterminé, jamais faux.
 */
object LineTermini {
    @Throws(Exception::class)
    suspend fun all(): Map<String, String> =
        section { TimetableService.shared.fetchIndex().termini() } + section { BusLineService.shared.fetchLineTermini() }

    private suspend fun section(fetch: suspend () -> Map<String, String>): Map<String, String> =
        try {
            fetch()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyMap()
        }
}
