package com.alertetcl.shared.viewmodels

import com.alertetcl.shared.models.VelovFilter
import com.alertetcl.shared.models.VelovPlace
import com.alertetcl.shared.models.VelovStation
import com.alertetcl.shared.models.VelovTripDraft
import com.alertetcl.shared.models.VelovTripField
import com.alertetcl.shared.models.VelovTripPlan
import com.alertetcl.shared.models.VelovTripSearch
import com.alertetcl.shared.models.VelovTripZone
import com.alertetcl.shared.services.PlaceSearchService
import com.alertetcl.shared.services.VelovForecastService
import com.alertetcl.shared.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Le trajet Vélo'v de l'onglet, côté Android (iOS a sa vue modèle Swift, `VelovTripViewModel`, sur le
 * même [VelovTripDraft]) : la recherche « Où allez-vous ? » et le trajet proposé. Les stations, l'heure du
 * relevé et le filtre sont ceux de la carte, donnés par [update].
 */
class VelovTripViewModel(
    private val placeSearch: PlaceSearchService = PlaceSearchService.shared,
    private val forecast: VelovForecastService = VelovForecastService.shared
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _draft = MutableStateFlow(VelovTripDraft.EMPTY)
    val draft: StateFlow<VelovTripDraft> = _draft.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _places = MutableStateFlow<List<VelovPlace>>(emptyList())
    /** Adresses et lieux trouvés pour [query]. */
    val places: StateFlow<List<VelovPlace>> = _places.asStateFlow()

    private val _stations = MutableStateFlow<List<VelovStation>>(emptyList())
    /** Stations dont le nom contient [query], trouvées sans réseau. */
    val stations: StateFlow<List<VelovStation>> = _stations.asStateFlow()

    private val _isLooking = MutableStateFlow(false)
    /** Vrai pendant que la recherche d'adresses répond. */
    val isLooking: StateFlow<Boolean> = _isLooking.asStateFlow()

    private val _searchFailed = MutableStateFlow(false)
    val searchFailed: StateFlow<Boolean> = _searchFailed.asStateFlow()

    private val _plan = MutableStateFlow<VelovTripPlan?>(null)
    /** Le trajet proposé ; null pendant le premier calcul. */
    val plan: StateFlow<VelovTripPlan?> = _plan.asStateFlow()

    private val _departureStep = MutableStateFlow(0)
    /** Échéance du départ : 0 pour « maintenant », puis une par quart d'heure. */
    val departureStep: StateFlow<Int> = _departureStep.asStateFlow()

    /** Stations choisies à la main, dans la fiche du trajet ou sur la carte. */
    private var departureId: Int? = null
    private var arrivalId: Int? = null

    /** Ce que la carte donne au calcul : stations du dernier relevé, heure de ce relevé, filtre. */
    private var stationsNow: List<VelovStation> = emptyList()
    private var originEpochMs: Long? = null
    private var filter = VelovFilter.ALL

    private var searchJob: Job? = null
    private var planJob: Job? = null

    /** Nouveau relevé ou autre filtre sur la carte : un trajet montré se recalcule. */
    fun update(stations: List<VelovStation>, originEpochMs: Long?, filter: VelovFilter) {
        stationsNow = stations
        this.originEpochMs = originEpochMs
        this.filter = filter
        replan()
    }

    /** « Où allez-vous ? », la recherche partant de [position] quand elle est connue. */
    fun beginSearch(position: VelovPlace?) = change(_draft.value.beginSearch(position))

    /** « Partir d'ici » sur une station. */
    fun startFrom(station: VelovStation) = change(_draft.value.startFrom(station))

    fun edit(field: VelovTripField) = change(_draft.value.edit(field))

    fun choose(place: VelovPlace) = change(_draft.value.choose(place))

    fun swap() = change(_draft.value.swap())

    fun cancelSearch() = change(_draft.value.cancelSearch())

    /** Ferme le trajet : la carte revient aux stations. */
    fun close() = change(VelovTripDraft.EMPTY)

    /** Le texte tapé : les stations se cherchent aussitôt, les adresses après une courte pause de la frappe. */
    fun updateQuery(text: String) {
        _query.value = text
        _stations.value = VelovTripSearch.stations(text, stationsNow)
        searchJob?.cancel()
        val typed = text.trim()
        if (typed.length < VelovTripSearch.MIN_QUERY_LENGTH) {
            _places.value = emptyList()
            _isLooking.value = false
            _searchFailed.value = false
            return
        }
        _isLooking.value = true
        searchJob = scope.launch {
            delay(SEARCH_PAUSE_MS)
            val found = try {
                placeSearch.search(typed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                AppLogger.error("Recherche d'adresses en échec", e)
                null
            }
            _places.value = found.orEmpty()
            _searchFailed.value = found == null
            _isLooking.value = false
        }
    }

    fun selectDeparture(step: Int) {
        if (step == _departureStep.value) return
        _departureStep.value = step
        replan()
    }

    /** Une station touchée dans la vue [zone] de la fiche, ou sur la carte : elle devient celle de ce bout du trajet. */
    fun choose(zone: VelovTripZone, station: VelovStation) {
        if (zone == VelovTripZone.DEPARTURE) departureId = station.id else arrivalId = station.id
        replan()
    }

    /**
     * Passe au nouvel état. Changer de champ vide la recherche ; un trajet aux bouts nouveaux oublie les
     * stations choisies à la main et se recalcule ; un trajet abandonné repart de zéro.
     */
    private fun change(next: VelovTripDraft) {
        val previous = _draft.value
        _draft.value = next
        if (next.field != previous.field || next.searching != previous.searching) updateQuery("")
        when {
            !next.complete -> {
                planJob?.cancel()
                _plan.value = null
                _departureStep.value = 0
                departureId = null
                arrivalId = null
            }
            next.from != previous.from || next.to != previous.to -> {
                departureId = null
                arrivalId = null
                _plan.value = null
                replan()
            }
        }
    }

    private fun replan() {
        val draft = _draft.value
        val from = draft.from ?: return
        val to = draft.to ?: return
        val origin = originEpochMs ?: return
        planJob?.cancel()
        val stations = stationsNow
        val bikes = filter
        val step = _departureStep.value
        val departure = departureId
        val arrival = arrivalId
        planJob = scope.launch {
            try {
                _plan.value = forecast.trip(from, to, stations, origin, step, bikes, departure, arrival)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                AppLogger.error("Trajet Vélo'v en échec", e)
            }
        }
    }

    fun dispose() { scope.cancel() }

    private companion object {
        const val SEARCH_PAUSE_MS = 300L
    }
}
