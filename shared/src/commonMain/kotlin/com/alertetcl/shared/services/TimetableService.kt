package com.alertetcl.shared.services

import com.alertetcl.shared.models.LinePalette
import com.alertetcl.shared.models.LineRegistry
import com.alertetcl.shared.models.LineTimetable
import com.alertetcl.shared.models.TimetableIndex
import com.alertetcl.shared.models.TimetableKeys
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.network.ApiError
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.NetworkConfiguration
import com.alertetcl.shared.network.safeDecode
import com.alertetcl.shared.network.safeRequest
import com.alertetcl.shared.network.within
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.Volatile

/**
 * Fiches horaires théoriques servies par le proxy (/horaires/...), cf. horaires/README.md.
 * L'index est gardé sur le téléphone ([KeptIndex]) ; les fiches de ligne sont gardées en mémoire tant
 * que l'index ne change pas.
 */
class TimetableService {
    private val client = HttpClientProvider.client
    private val baseUrl = NetworkConfiguration.PROXY_BASE_URL + "/horaires"

    private val mutex = Mutex()
    private val lineCache = mutableMapOf<String, LineTimetable>()

    private val kept = KeptIndex(onNew = ::use) { fetchJson("$baseUrl/index.json") }

    /** Le dernier index connu, sans requête : celui du lancement précédent, puis celui du réseau (null au tout premier lancement). */
    val index: StateFlow<TimetableIndex?> = kept.current

    /** Variante sans flux, pour Swift. */
    val currentIndex: TimetableIndex? get() = index.value

    /** Reçoit chaque nouvel index, pour Swift qui ne suit pas [index]. */
    @Volatile var onIndex: ((TimetableIndex) -> Unit)? = null

    private suspend fun use(index: TimetableIndex) {
        mutex.withLock { lineCache.clear() }
        LinePalette.apply(index)
        LineRegistry.apply(index)
        onIndex?.invoke(index)
    }

    /** L'index du réseau, sinon le dernier que le téléphone a gardé. */
    @Throws(Exception::class)
    suspend fun fetchIndex(): TimetableIndex = kept.get()

    /** L'index du réseau, redemandé jusqu'à ce qu'il réponde : ce qu'attend une application ouverte dans le métro. */
    @Throws(Exception::class)
    suspend fun awaitIndex(): TimetableIndex = kept.await()

    /** Fiche d'une ligne dans un sens ("A" / "R"). [ApiError.NotFound] si la ligne n'a pas de fiche. */
    @Throws(Exception::class)
    suspend fun fetchLine(line: String, direction: String): LineTimetable {
        val key = TimetableKeys.keyFor(line)
        val cacheKey = "$key|$direction"
        mutex.withLock { lineCache[cacheKey] }?.let { return it }
        val timetable: LineTimetable = fetchJson("$baseUrl/lignes/$key/$direction.json")
        mutex.withLock { lineCache[cacheKey] = timetable }
        return timetable
    }

    /**
     * Fiche correspondant à une carte « ligne + sens » de la fiche d'un arrêt ([PassageGroup]) : le sens [direction] de son quai, sinon
     * celui que désigne [destination], sinon celui dont une course passe ici pour y aller ([LineTimetable.goingTo]). Null si la ligne n'a
     * pas de fiche, ou qu'aucune ne connaît cette destination : mieux vaut aucun horaire que ceux de l'autre sens.
     */
    @Throws(Exception::class)
    suspend fun findForStop(line: String, direction: String?, destination: String, stopIds: List<Int>, stopName: String): LineTimetable? {
        val summary = fetchIndex().line(line) ?: return null
        summary.directionOf(direction, destination)?.let { return fetchLine(summary.line, it) }
        return LineTimetable.goingTo(destination, summary.directions.map { fetchLine(summary.line, it.dir) }, stopIds, stopName)
    }

    /** Fiche de la ligne d'un véhicule, dans son sens. Null si elle n'en a pas, ou que TCL ne dit pas ce sens. */
    @Throws(Exception::class)
    suspend fun findForVehicle(vehicle: Vehicle): LineTimetable? {
        val summary = fetchIndex().line(vehicle.lineName) ?: return null
        return summary.directions.firstOrNull { it.dir == vehicle.direction }?.let { fetchLine(summary.line, it.dir) }
    }

    private suspend inline fun <reified T> fetchJson(url: String): T {
        val resp = safeRequest {
            client.get(url) {
                timeout { within(NetworkConfiguration.SHARED_TIMEOUT_SECONDS) }
            }
        }
        when (resp.status) {
            HttpStatusCode.OK -> Unit
            HttpStatusCode.NotFound -> throw ApiError.NotFound
            else -> throw ApiError.HttpError(resp.status.value)
        }
        return safeDecode { resp.body() }
    }

    companion object {
        val shared = TimetableService()
    }
}
