package com.alertetcl.shared.services

import com.alertetcl.shared.models.VelovFilter
import com.alertetcl.shared.models.VelovForecastBundle
import com.alertetcl.shared.models.VelovForecastFreshness
import com.alertetcl.shared.models.VelovForecastIndex
import com.alertetcl.shared.models.VelovForecastMarker
import com.alertetcl.shared.models.VelovForecastMarkers
import com.alertetcl.shared.models.VelovForecastModel
import com.alertetcl.shared.models.VelovForecastReceipt
import com.alertetcl.shared.models.VelovForecastSheet
import com.alertetcl.shared.models.VelovPlace
import com.alertetcl.shared.models.VelovStation
import com.alertetcl.shared.models.VelovTripPlan
import com.alertetcl.shared.models.VelovTripPlanner
import com.alertetcl.shared.network.ApiError
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.NetworkConfiguration
import com.alertetcl.shared.network.safeDecode
import com.alertetcl.shared.network.safeRequest
import com.alertetcl.shared.network.within
import com.alertetcl.shared.platform.readLocalFile
import com.alertetcl.shared.platform.writeLocalFile
import com.alertetcl.shared.util.AppLogger
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock

/**
 * Prévisions de disponibilité des stations Vélo'v, calculées sur l'appareil ([VelovForecastModel]).
 *
 * Le modèle (`/velov-prevision/modele.json`, plusieurs Mo) est gardé sur disque : une fiche de station
 * n'attend jamais le réseau. Il n'est lu qu'une fois les stations affichées ([warmUp]), pour ne pas
 * ralentir le lancement. Le relais n'est interrogé qu'une fois par jour (`index.json`), en
 * arrière-plan, et le modèle n'est retéléchargé que si sa version a changé. Tant
 * qu'aucun modèle n'est arrivé, ou si le robot ne l'a plus confirmé depuis trop longtemps
 * ([VelovForecastFreshness]), il n'y a pas de prévision. Lecture, décodage et calcul se font hors du
 * fil principal.
 *
 * Partout, `originEpochMs` est l'heure où l'état des stations a été relevé : la fiche et la carte
 * doivent donner la même pour parler des mêmes échéances.
 */
class VelovForecastService {
    private val client = HttpClientProvider.client
    private val json = HttpClientProvider.json
    private val baseUrl = NetworkConfiguration.PROXY_BASE_URL + "/velov-prevision"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Protège [held], lu du disque au premier besoin. */
    private val mutex = Mutex()
    private var held: Held? = null

    /** Une seule mise à jour à la fois ; protège [attemptedAt]. */
    private val updateMutex = Mutex()
    private var attemptedAt = 0L

    /** Le seul fil où vivent les marqueurs de carte : leurs calculs y passent un à un, les demandes entre deux. */
    private val markersContext = Dispatchers.Default.limitedParallelism(1)

    /** Le modèle en mémoire (null : aucun sur disque), ce que l'on sait de sa fraîcheur, et les marqueurs de carte calculés avec lui. */
    private inner class Held(val model: VelovForecastModel?, val receipt: VelovForecastReceipt) {
        val markers: VelovForecastMarkers? = model?.let { VelovForecastMarkers(it, scope, markersContext) }

        fun usableModel(originEpochMs: Long): VelovForecastModel? = model?.takeIf { receipt.canShow(originEpochMs / 1000) }

        /** Les marqueurs, s'il y a une prévision à montrer pour des stations relevées à [originEpochMs]. */
        fun usableMarkers(originEpochMs: Long): VelovForecastMarkers? = markers?.takeIf { usableModel(originEpochMs) != null }
    }

    /** Vrai si un modèle que le robot confirme encore est gardé sur le téléphone ; ne le lit pas. */
    @Throws(Exception::class)
    suspend fun isKept(nowEpochMs: Long): Boolean = withContext(Dispatchers.Default) {
        receipt().let { it.version.isNotEmpty() && it.canShow(nowEpochMs / 1000) }
    }

    /**
     * Vrai s'il y a des prévisions à montrer : un modèle est arrivé et le robot le confirme encore.
     * C'est la condition d'affichage du curseur d'heure de la carte.
     */
    @Throws(Exception::class)
    suspend fun isAvailable(originEpochMs: Long): Boolean = withContext(Dispatchers.Default) {
        current().usableModel(originEpochMs) != null
    }

    /**
     * La prévision de [station] pour sa fiche, ou null s'il ne faut rien afficher : pas de prévision
     * disponible, station fermée, ou que le modèle ne connaît pas. [stations] (toutes celles de la
     * carte) sert à proposer des voisines plus sûres.
     */
    @Throws(Exception::class)
    suspend fun sheet(station: VelovStation, stations: List<VelovStation>, originEpochMs: Long): VelovForecastSheet? = withContext(Dispatchers.Default) {
        current().usableModel(originEpochMs)?.let { VelovForecastSheet.of(it, station, stations, originEpochMs) }
    }

    /**
     * Calcule d'avance, en arrière-plan, les marqueurs des 96 échéances de la carte pour [stations]
     * relevées à [originEpochMs] et pour [filter], en partant de celles qui entourent la dernière
     * demandée. Rend la main tout de suite. À appeler quand le curseur d'heure apparaît, après chaque
     * relevé des stations et à chaque changement de filtre ; le rappeler avec les mêmes arguments ne
     * recommence rien. Sans prévision disponible, ne fait rien.
     */
    fun prepareMarkers(stations: List<VelovStation>, originEpochMs: Long, filter: VelovFilter) {
        scope.launch { current().usableMarkers(originEpochMs)?.prepare(stations, originEpochMs, filter) }
    }

    /**
     * Les marqueurs de la carte à l'échéance [step] (1 à 96) pour [filter] : une liste vide sans
     * prévision disponible ou à l'échéance 0, et pas de marqueur pour une station fermée ou inconnue
     * du modèle. Une échéance déjà calculée ([prepareMarkers]) pour les mêmes [stations], la même heure
     * et le même filtre revient aussitôt ; une autre est calculée avant toutes les autres.
     *
     * Null quand une autre échéance a été demandée entre-temps (le curseur a continué de glisser) :
     * la carte garde alors ce qu'elle montre, la réponse à la dernière demande suit.
     */
    @Throws(Exception::class)
    suspend fun markers(stations: List<VelovStation>, originEpochMs: Long, step: Int, filter: VelovFilter): List<VelovForecastMarker>? = withContext(Dispatchers.Default) {
        val markers = current().usableMarkers(originEpochMs) ?: return@withContext emptyList()
        markers.at(stations, originEpochMs, step, filter)
    }

    /**
     * Le trajet de [from] à [to] ([VelovTripPlanner]) pour un départ à l'échéance [step] : les stations sont
     * jugées sur la prévision quand il y en a une, sur le compte du moment sinon. [bikes] dit quels vélos
     * chercher au départ ; [departureId] et [arrivalId], les stations choisies à la main dans la fiche du
     * trajet ou sur la carte.
     */
    @Throws(Exception::class)
    suspend fun trip(
        from: VelovPlace,
        to: VelovPlace,
        stations: List<VelovStation>,
        originEpochMs: Long,
        step: Int,
        bikes: VelovFilter,
        departureId: Int?,
        arrivalId: Int?
    ): VelovTripPlan = withContext(Dispatchers.Default) {
        VelovTripPlanner(current().usableModel(originEpochMs), stations, originEpochMs).plan(from, to, step, bikes, departureId, arrivalId)
    }

    /** Le modèle gardé, en demandant au passage sa mise à jour si c'est le moment. */
    private suspend fun current(): Held = held().also { scope.launch { updateIfDue() } }

    /**
     * Lit le modèle et demande sa mise à jour sans attendre : à appeler dès que les stations Vélo'v
     * s'affichent, pour que la première fiche ouverte ait déjà sa prévision.
     */
    fun warmUp() {
        scope.launch { current() }
    }

    private suspend fun held(): Held = mutex.withLock {
        held ?: readFromDisk().also { held = it }
    }

    private fun readFromDisk(): Held {
        val model = readLocalFile(MODEL_FILE)?.let { text ->
            runCatching { decodeModel(text) }
                .onFailure { AppLogger.warn("Prévision Vélo'v : modèle enregistré illisible (${it.message})") }
                .getOrNull()
        }
        return Held(model, readReceipt().matching(model?.version))
    }

    /** Ce que l'on sait du modèle gardé, sans le lire. */
    private suspend fun receipt(): VelovForecastReceipt = mutex.withLock { held?.receipt } ?: readReceipt()

    private fun readReceipt(): VelovForecastReceipt = readLocalFile(RECEIPT_FILE)
        ?.let { text -> runCatching { json.decodeFromString(VelovForecastReceipt.serializer(), text) }.getOrNull() }
        ?: VelovForecastReceipt()

    private fun decodeModel(text: String): VelovForecastModel =
        VelovForecastModel(json.decodeFromString(VelovForecastBundle.serializer(), text))

    /**
     * Met le modèle gardé à jour en arrière-plan, si c'est le moment, sans le lire : à appeler au lancement. Au tout premier, il pèse plusieurs
     * Mo que la carte, ses arrêts et ses véhicules n'ont pas à attendre sur un réseau lent : il leur laisse dix secondes d'avance.
     */
    fun keepUpToDate() {
        scope.launch {
            delay(10_000)
            updateIfDue()
        }
    }

    private suspend fun updateIfDue() {
        if (!updateMutex.tryLock()) return
        try {
            update()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.warn("Prévision Vélo'v : mise à jour remise à plus tard (${e.message})")
        } finally {
            updateMutex.unlock()
        }
    }

    /** Demande au relais où en est le modèle, si c'est le moment, et télécharge le nouveau s'il a changé. */
    private suspend fun update() {
        val receipt = receipt()
        val now = Clock.System.now().epochSeconds
        if (!VelovForecastFreshness.isCheckDue(receipt.checkedAt, attemptedAt, now)) return
        attemptedAt = now

        val indexText = fetchText("$baseUrl/index.json", NetworkConfiguration.SHARED_TIMEOUT_SECONDS)
        val index = safeDecode { json.decodeFromString(VelovForecastIndex.serializer(), indexText) }
        val downloaded = if (receipt.isOutdatedBy(index)) download(index) else null
        if (downloaded != null) keep(VelovForecastReceipt(index.version, index.verifiedAt, now), downloaded)
        else keep(receipt.answeredBy(index, now))
    }

    /**
     * Le modèle annoncé par [index], enregistré sur disque ; null s'il est illisible ou si le relais est
     * pris entre deux publications (index de l'une, modèle de l'autre). On ne garde un modèle que sous
     * le contrôle qui porte sur lui, et retélécharger plusieurs Mo tout de suite n'y changerait rien :
     * l'appelant note la demande comme faite, la suivante attendra demain.
     */
    private suspend fun download(index: VelovForecastIndex): VelovForecastModel? {
        val text = fetchText("$baseUrl/modele.json", NetworkConfiguration.DOWNLOAD_TIMEOUT_SECONDS)
        val model = runCatching { decodeModel(text) }.getOrNull()?.takeIf { it.version == index.version }
        if (model == null) {
            AppLogger.warn("Prévision Vélo'v : modèle ${index.version} inutilisable pour l'instant")
            return null
        }
        if (!writeLocalFile(MODEL_FILE, text)) AppLogger.warn("Prévision Vélo'v : modèle non enregistré, il sera retéléchargé")
        return model
    }

    /** Range [receipt], et le modèle [downloaded] s'il y en a un nouveau. Tant que personne n'a lu le modèle, il reste sur disque. */
    private suspend fun keep(receipt: VelovForecastReceipt, downloaded: VelovForecastModel? = null) {
        writeLocalFile(RECEIPT_FILE, json.encodeToString(VelovForecastReceipt.serializer(), receipt))
        mutex.withLock { held = held?.let { Held(downloaded ?: it.model, receipt) } }
    }

    private suspend fun fetchText(url: String, timeoutSeconds: Long): String {
        val response = safeRequest {
            client.get(url) { timeout { within(timeoutSeconds) } }
        }
        if (response.status != HttpStatusCode.OK) throw ApiError.HttpError(response.status.value)
        return safeRequest { response.bodyAsText() }
    }

    companion object {
        private const val MODEL_FILE = "velov-prevision-modele.json"
        private const val RECEIPT_FILE = "velov-prevision-recu.json"
        val shared = VelovForecastService()
    }
}
