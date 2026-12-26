package com.alertetcl.shared.services

import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.geo.LinePath
import com.alertetcl.shared.models.NetworkLine
import com.alertetcl.shared.network.ApiError
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.NetworkConfiguration
import com.alertetcl.shared.network.dto.BusTerminiResponse
import com.alertetcl.shared.network.dto.LineTracesResponse
import com.alertetcl.shared.network.safeDecode
import com.alertetcl.shared.network.safeRequest
import com.alertetcl.shared.platform.BundledResources
import com.alertetcl.shared.util.AppLogger
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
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
    private val mutex = Mutex()
    private var terminusCache: Pair<Map<String, String>, Long>? = null
    private val cacheValidity = 86_400L

    /** Toutes les lignes de bus et leurs tracés, gardés sur le téléphone. */
    @Throws(Exception::class)
    suspend fun fetchBusLines(): List<NetworkLine> = lines.get()

    /** Grand Lyon en donne 22 Mo, page par page : chacune est rangée avant de demander la suivante. */
    private suspend fun download(): List<NetworkLine> {
        val traces = mutableListOf<NetworkLine>()
        var read = 0
        do {
            val resp = safeRequest {
                client.get("$baseURL?limit=$PAGE_SIZE&startIndex=$read&f=json") {
                    timeout { requestTimeoutMillis = NetworkConfiguration.DOWNLOAD_TIMEOUT_SECONDS * 1000 }
                }
            }
            if (resp.status != HttpStatusCode.OK) throw ApiError.HttpError(resp.status.value)
            val page: LineTracesResponse = safeDecode { resp.body() }
            for (feature in page.features) {
                traces += NetworkLine(feature.properties.ligne ?: continue, isTram = false, feature.geometry.coordinates)
            }
            read += page.features.size
            val total = page.numberMatched ?: 0
            check(page.features.isNotEmpty() || read >= total) { "$read tracés sur $total" }
        } while (read < total)
        return traces.joined()
    }

    /** Returns a map of `"${ligne}|A"` / `"${ligne}|R"` → terminus name.
     *  Uses the /bus-termini proxy endpoint (geometry-stripped, ≈50 KB vs 22 MB). */
    @Throws(Exception::class)
    suspend fun fetchLineTermini(): Map<String, String> {
        mutex.withLock { terminusCache }?.let { (data, ts) ->
            if (Clock.System.now().epochSeconds - ts < cacheValidity) return data
        }
        val url = NetworkConfiguration.PROXY_BASE_URL + "/bus-termini"
        val resp = safeRequest {
            client.get(url) {
                timeout { requestTimeoutMillis = NetworkConfiguration.HEAVY_TIMEOUT_SECONDS * 1000 }
            }
        }
        if (resp.status != HttpStatusCode.OK) throw ApiError.HttpError(resp.status.value)
        val body: BusTerminiResponse = safeDecode { resp.body() }

        val termini = body.features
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

        mutex.withLock { terminusCache = termini to Clock.System.now().epochSeconds }
        AppLogger.debug("BusLineService termini: ${termini.size} entries")
        return termini
    }

    companion object {
        val shared = BusLineService()

        /** Une page de 500 tracés fait déjà 6 Mo de texte à garder en mémoire le temps de la lire. */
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
    private val mutex = Mutex()
    private var terminusCache: Pair<Map<String, String>, Long>? = null
    private val cacheValidity = 86_400L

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

    private suspend fun fetchSection(url: String): List<NetworkLine> {
        val resp = safeRequest {
            client.get("$url?limit=30&f=json") {
                timeout { requestTimeoutMillis = NetworkConfiguration.SHARED_TIMEOUT_SECONDS * 1000 }
            }
        }
        if (resp.status != HttpStatusCode.OK) throw ApiError.HttpError(resp.status.value)
        val body: LineTracesResponse = safeDecode { resp.body() }
        return body.features.mapNotNull { feature ->
            val name = feature.properties.ligne ?: return@mapNotNull null
            val family = feature.properties.familleTransport ?: return@mapNotNull null
            NetworkLine(name, isTram(family), feature.geometry.coordinates)
        }
    }

    /** Returns a map of `"${ligne}|A"` / `"${ligne}|R"` → terminus name for metro, funi, and tram lines. */
    suspend fun fetchLineTermini(): Map<String, String> {
        mutex.withLock { terminusCache }?.let { (data, ts) ->
            if (Clock.System.now().epochSeconds - ts < cacheValidity) return data
        }
        return try {
            coroutineScope {
                val mAsync = async { fetchTerminiSection(metroFuniUrl) }
                val tAsync = async { fetchTerminiSection(tramUrl) }
                val all = mAsync.await() + tAsync.await()
                mutex.withLock { terminusCache = all to Clock.System.now().epochSeconds }
                all
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLogger.warn("TransitLineService fetchLineTermini failed: ${e.message}")
            emptyMap()
        }
    }

    private suspend fun fetchTerminiSection(url: String): Map<String, String> {
        val full = "$url?limit=100&f=json"
        // Toute erreur remonte : fetchLineTermini ne doit pas cacher 24 h un résultat partiel
        val resp = safeRequest {
            client.get(full) {
                timeout { requestTimeoutMillis = NetworkConfiguration.SHARED_TIMEOUT_SECONDS * 1000 }
            }
        }
        if (resp.status != HttpStatusCode.OK) throw ApiError.HttpError(resp.status.value)
        val body: LineTracesResponse = safeDecode { resp.body() }
        return body.features.mapNotNull { feature ->
            val ligne = feature.properties.ligne ?: return@mapNotNull null
            val sens  = feature.properties.sens?.trim()?.lowercase() ?: return@mapNotNull null
            val dest  = feature.properties.nomDestination ?: return@mapNotNull null
            val dir   = when (sens) {
                "aller"  -> "A"
                "retour" -> "R"
                else     -> return@mapNotNull null
            }
            "${ligne}|${dir}" to dest
        }.toMap()
    }

    companion object { val shared = TransitLineService() }
}

/**
 * Terminus de toutes les lignes (bus, métro, funiculaire, tramway), sous la forme
 * `"ligne|A"` / `"ligne|R"` → nom du terminus. Sert à déduire le sens d'une destination affichée.
 * Une ligne absente des données GeoServer prend le terminus de sa fiche horaire (GTFS) ; une section
 * indisponible est simplement absente : le sens reste indéterminé, jamais faux.
 */
object LineTermini {
    @Throws(Exception::class)
    suspend fun all(): Map<String, String> {
        val bus = section { BusLineService.shared.fetchLineTermini() }
        val timetable = section { TimetableService.shared.fetchIndex().termini() }
        return timetable + bus + TransitLineService.shared.fetchLineTermini()
    }

    private suspend fun section(fetch: suspend () -> Map<String, String>): Map<String, String> =
        try {
            fetch()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyMap()
        }
}
