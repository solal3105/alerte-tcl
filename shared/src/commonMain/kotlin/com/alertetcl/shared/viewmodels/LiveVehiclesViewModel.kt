package com.alertetcl.shared.viewmodels

import com.alertetcl.shared.geo.StreetRoutes
import com.alertetcl.shared.models.AnimatedVehicle
import com.alertetcl.shared.models.StopLineFocus
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.VehicleType
import com.alertetcl.shared.network.LivePolling
import com.alertetcl.shared.network.PhoneNetwork
import com.alertetcl.shared.services.SiriLiteService
import com.alertetcl.shared.services.VehicleBatch
import com.alertetcl.shared.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

class LiveVehiclesViewModel(
    private val service: SiriLiteService = SiriLiteService.shared,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _vehicles = MutableStateFlow<List<Vehicle>>(emptyList())
    val vehicles: StateFlow<List<Vehicle>> = _vehicles.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _selectedTypes = MutableStateFlow(VehicleType.entries.toSet())
    val selectedTypes: StateFlow<Set<VehicleType>> = _selectedTypes.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    /** True quand le polling est actif (utilisé par l'indicateur "LIVE"). */
    private val _isLive = MutableStateFlow(false)
    val isLive: StateFlow<Boolean> = _isLive.asStateFlow()

    /** Timestamp epoch-ms du dernier rafraîchissement réussi (pour le countdown). */
    private val _lastUpdateEpochMs = MutableStateFlow<Long?>(null)
    val lastUpdateEpochMs: StateFlow<Long?> = _lastUpdateEpochMs.asStateFlow()

    /**
     * Filtre « bus de cet arrêt » (ligne + sens) choisi depuis la fiche d'un arrêt.
     * Volontairement non persisté : il disparaît à la fermeture de l'application.
     */
    private val _stopFocus = MutableStateFlow<StopLineFocus?>(null)
    val stopFocus: StateFlow<StopLineFocus?> = _stopFocus.asStateFlow()

    /** Index des véhicules animés par id (pour interpolation côté UI). */
    private val animatedVehicles = mutableMapOf<String, AnimatedVehicle>()
    private var streets: (Vehicle) -> StreetRoutes? = { null }

    private var pollingJob: Job? = null
    /** Les toutes premières positions, demandées avant que l'écran se dessine : au lancement, il occupe l'interface un bon moment (parité iOS). */
    private var firstBatch: Deferred<VehicleBatch>? = scope.async(Dispatchers.Default) { service.fetchVehicles() }
    private var consecutiveErrors = 0
    /** Délai annoncé par le relais lors du dernier fetch réussi (rythme : [LivePolling]). */
    private var refreshInMs: Long? = null

    fun focusOnStop(focus: StopLineFocus) { _stopFocus.value = focus }

    fun clearStopFocus() { _stopFocus.value = null }

    /** [streets] dit quelles rues un véhicule suit d'une position à la suivante, si la carte les montre ; sinon il glisse tout droit. */
    fun followStreets(streets: (Vehicle) -> StreetRoutes?) { this.streets = streets }

    fun toggleType(type: VehicleType) {
        val cur = _selectedTypes.value.toMutableSet()
        if (!cur.add(type)) cur.remove(type)
        _selectedTypes.value = cur
    }

    fun startPolling() {
        if (pollingJob?.isActive == true) return
        _isLive.value = true
        pollingJob = scope.launch {
            delay(LivePolling.resumeDelayMs(refreshInMs, _lastUpdateEpochMs.value?.let { Clock.System.now().toEpochMilliseconds() - it }))
            while (isActive) {
                val fetchStart = Clock.System.now().toEpochMilliseconds()
                fetchOnce()
                val fetchDuration = Clock.System.now().toEpochMilliseconds() - fetchStart
                delay(PhoneNetwork.pauseMs(LivePolling.nextDelayMs(refreshInMs, fetchDuration, consecutiveErrors)))
            }
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
        _isLive.value = false
        consecutiveErrors = 0
    }

    /** Rafraîchissement manuel depuis l'UI. */
    fun refresh() {
        scope.launch { fetchOnce() }
    }

    private suspend fun fetchOnce() {
        _isLoading.value = true
        try {
            val batch = positions()
            updateAnimated(batch.vehicles)
            refreshInMs = batch.refreshInMs
            _errorMessage.value = null
            _lastUpdateEpochMs.value = Clock.System.now().toEpochMilliseconds()
            consecutiveErrors = 0
        } catch (e: CancellationException) {
            throw e // Carte quittée pendant la demande : ce n'est pas une panne
        } catch (e: Throwable) {
            AppLogger.error("LiveVehiclesViewModel error", e)
            _errorMessage.value = e.message
            consecutiveErrors++
        } finally {
            _isLoading.value = false
        }
    }

    private suspend fun positions(): VehicleBatch {
        val first = firstBatch ?: return service.fetchVehicles()
        firstBatch = null
        return first.await()
    }

    private fun updateAnimated(newList: List<Vehicle>) {
        val nowSec = Clock.System.now().toEpochMilliseconds() / 1000.0
        val newIds = newList.map { it.id }.toHashSet()

        // Mettre à jour ou créer les AnimatedVehicle pour les données fraîches.
        for (v in newList) {
            val existing = animatedVehicles[v.id]
            if (existing == null) animatedVehicles[v.id] = AnimatedVehicle(v, nowSec)
            else existing.updateWith(v, streets(v), nowSec)
        }

        // Supprimer uniquement les véhicules dont la grace period est expirée.
        // Les absents récents sont conservés pour éviter
        // le clignotement au terminus (changement de trip ID).
        animatedVehicles.entries.removeAll { (id, animated) ->
            id !in newIds && animated.isStale(nowSec)
        }

        // Exposer : véhicules frais + véhicules en grace period, sans ceux dont TCL
        // n'a pas retransmis la position depuis Vehicle.HIDE_AFTER_SECONDS.
        val graceVehicles = animatedVehicles.values
            .filter { it.currentVehicle.id !in newIds }
            .map { it.currentVehicle }
        val nowMs = (nowSec * 1000).toLong()
        _vehicles.value = (newList + graceVehicles).filter { it.isShownOnMap(nowMs) }
    }

    fun animatedVehicleFor(id: String): AnimatedVehicle? = animatedVehicles[id]

    fun dispose() {
        stopPolling()
        scope.cancel()
    }
}
