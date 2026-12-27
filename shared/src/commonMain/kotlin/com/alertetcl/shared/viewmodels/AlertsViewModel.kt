package com.alertetcl.shared.viewmodels

import com.alertetcl.shared.models.NetworkCutsFile
import com.alertetcl.shared.models.TrafficNews
import com.alertetcl.shared.network.PhoneNetwork
import com.alertetcl.shared.network.RetryPace
import com.alertetcl.shared.services.NetworkCutsService
import com.alertetcl.shared.services.TclApiService
import com.alertetcl.shared.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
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

    private val areAlertsMissing: Boolean
        get() = errorMessage.value != null || news.value.isOutdated(Clock.System.now().epochSeconds)

    /** Relit, chaque minute, les alertes et les coupures qui ont vieilli ; ce que le réseau n'a pas donné, au rythme de [RetryPace]. */
    fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch {
            while (isActive) {
                val pace = RetryPace()
                while (!refreshOutdated()) delay(pace.nextMs())
                delay(PhoneNetwork.pauseMs(pollIntervalMs))
            }
        }
    }

    /** Si tout est là. */
    private suspend fun refreshOutdated(): Boolean {
        coroutineScope {
            if (areAlertsMissing) launch { readAlerts() }
            launch { readNetworkCuts() }
        }
        return !areAlertsMissing && !NetworkCutsService.shared.isOutdated
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun refresh() {
        scope.launch { readAlerts() }
        scope.launch { readNetworkCuts() }
    }

    private suspend fun readAlerts() {
        try {
            _news.value = TrafficNews(service.fetchAlerts(), Clock.System.now().epochSeconds)
            _errorMessage.value = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLogger.error("AlertsViewModel error", e)
            _errorMessage.value = e.message ?: "Erreur"
        }
    }

    /** Relit les coupures quand il est temps ; un échec garde la lecture précédente, que `NetworkCuts` retire après 6 heures. */
    private suspend fun readNetworkCuts() {
        if (!NetworkCutsService.shared.isOutdated) return
        try {
            _networkCuts.value = NetworkCutsService.shared.fetch()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLogger.error("Coupures non relues", e)
        }
    }

    fun dispose() {
        stopPolling()
        scope.cancel()
    }
}
