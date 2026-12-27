package com.alertetcl.shared.viewmodels

import com.alertetcl.shared.models.Travaux
import com.alertetcl.shared.network.untilAnswered
import com.alertetcl.shared.services.TravauxService
import com.alertetcl.shared.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TravauxViewModel(
    private val service: TravauxService = TravauxService.shared
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _travaux = MutableStateFlow<List<Travaux>>(emptyList())
    val travaux: StateFlow<List<Travaux>> = _travaux.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    /** Demande les chantiers jusqu'à ce qu'ils arrivent, une fois pour toutes. Entre deux essais, la carte dit pourquoi ils manquent. */
    suspend fun load() {
        if (_travaux.value.isEmpty()) untilAnswered(::ask)
    }

    /** « Réessayer » : la panne s'efface le temps d'une nouvelle demande. */
    fun retry() {
        _errorMessage.value = null
        scope.launch { runCatching { ask() } }
    }

    private suspend fun ask() {
        _isLoading.value = true
        try {
            _travaux.value = service.fetchTravaux()
            _errorMessage.value = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLogger.error("TravauxViewModel error", e)
            _errorMessage.value = e.message
            throw e
        } finally {
            _isLoading.value = false
        }
    }

    fun dispose() { scope.cancel() }
}
