package com.alertetcl.shared.viewmodels

import com.alertetcl.shared.models.NetworkCutsFile
import com.alertetcl.shared.models.TrafficNews
import com.alertetcl.shared.services.NetworkCutsService
import com.alertetcl.shared.services.TclApiService
import com.alertetcl.shared.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

class AlertsViewModel(
    private val service: TclApiService = TclApiService.shared,
    private val pollIntervalMs: Long = 60_000L
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _news = MutableStateFlow(TrafficNews())
    val news: StateFlow<TrafficNews> = _news.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    /** Coupures du réseau lues dans les alertes (relais `/coupures`) ; la dernière lecture réussie reste. */
    private val _networkCuts = MutableStateFlow(NetworkCutsService.shared.current)
    val networkCuts: StateFlow<NetworkCutsFile?> = _networkCuts.asStateFlow()

    private var pollingJob: Job? = null

    /** Relit, chaque minute, les alertes et les coupures qui ont vieilli, ou que le réseau n'avait pas données. */
    fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch {
            while (isActive) {
                if (errorMessage.value != null || news.value.isOutdated(Clock.System.now().epochSeconds)) refreshAlerts()
                refreshNetworkCuts()
                delay(pollIntervalMs)
            }
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun refresh() {
        refreshAlerts()
        refreshNetworkCuts()
    }

    private fun refreshAlerts() {
        scope.launch {
            try {
                _news.value = TrafficNews(service.fetchAlerts(), Clock.System.now().epochSeconds)
                _errorMessage.value = null
            } catch (e: Throwable) {
                AppLogger.error("AlertsViewModel error", e)
                _errorMessage.value = e.message ?: "Erreur"
            }
        }
    }

    /** Relit les coupures quand il est temps ; un échec garde la lecture précédente, que `NetworkCuts` retire après 6 heures. */
    private fun refreshNetworkCuts() {
        if (!NetworkCutsService.shared.isOutdated) return
        scope.launch {
            try {
                _networkCuts.value = NetworkCutsService.shared.fetch()
            } catch (e: Throwable) {
                AppLogger.error("Coupures non relues", e)
            }
        }
    }

    fun dispose() {
        stopPolling()
        scope.cancel()
    }
}
