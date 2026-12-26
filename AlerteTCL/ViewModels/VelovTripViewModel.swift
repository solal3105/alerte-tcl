import Foundation
import CoreLocation
import Shared

/// Le trajet Vélo'v de l'onglet : la recherche « Où allez-vous ? » et le trajet proposé. Ce qui s'écrit et se
/// choisit vient du module partagé : l'état du choix (`VelovTripDraft`, le même que la vue modèle Android),
/// la recherche (`VelovTripSearch`, `PlaceSearchService`) et le calcul (`VelovForecastService.trip`). Les
/// stations, l'heure du relevé et le filtre sont ceux de la carte (`ParkingViewModel`).
@MainActor
final class VelovTripViewModel: ObservableObject {
    @Published private(set) var draft = VelovTripDraft.companion.EMPTY
    /// Ce que trouve le texte tapé, observé par la seule feuille de recherche : la frappe ne redessine pas
    /// la carte et ses stations.
    let results = VelovTripSearchResults()
    /// Le trajet proposé ; nil pendant le premier calcul.
    @Published private(set) var plan: VelovTripPlan?
    /// Échéance du départ : 0 pour « maintenant », puis une par quart d'heure.
    @Published private(set) var departureStep: Int32 = 0

    /// Stations choisies à la main, dans la fiche du trajet ou sur la carte.
    private var departureId: KotlinInt?
    private var arrivalId: KotlinInt?
    private weak var velov: ParkingViewModel?
    private var planTask: Task<Void, Never>?

    var from: VelovPlace? { draft.from }
    var to: VelovPlace? { draft.to }
    var field: VelovTripField { draft.field }
    var isSearching: Bool { draft.searching }
    /// Un trajet est montré dès que ses deux bouts sont choisis.
    var isActive: Bool { draft.complete }

    /// La position, comme départ possible ; nil quand elle n'est pas connue.
    var myPosition: VelovPlace? {
        here.map { VelovPlace.companion.position(coordinate: $0) }
    }

    /// La position, pour écrire à quelle distance est chaque lieu proposé.
    var here: LatLng? {
        LocationService.shared.currentLocation.map { LatLng(latitude: $0.coordinate.latitude, longitude: $0.coordinate.longitude) }
    }

    /// Le trajet se calcule sur les stations, l'heure du relevé et le filtre de cette carte.
    func attach(_ velov: ParkingViewModel) {
        self.velov = velov
    }

    func beginSearch() { change(draft.beginSearch(position: myPosition)) }

    /// « Partir d'ici » sur une station.
    func start(from station: VelovStation) { change(draft.startFrom(station: station)) }

    func edit(_ field: VelovTripField) { change(draft.edit(field: field)) }

    func choose(_ place: VelovPlace) { change(draft.choose(place: place)) }

    func swap() { change(draft.swap()) }

    func cancelSearch() { change(draft.cancelSearch()) }

    /// Ferme le trajet : la carte revient aux stations.
    func close() { change(VelovTripDraft.companion.EMPTY) }

    /// Le texte tapé, cherché parmi les stations de la carte et les adresses.
    func updateQuery(_ text: String) {
        results.update(text, stations: velov?.velovStations ?? [])
    }

    func selectDeparture(_ step: Int32) {
        guard step != departureStep else { return }
        departureStep = step
        replan()
    }

    /// Une station touchée dans la vue `zone` de la fiche, ou sur la carte : elle devient celle de ce bout du trajet.
    func choose(_ station: VelovStation, in zone: VelovTripZone) {
        if zone == .departure { departureId = KotlinInt(int: station.id) } else { arrivalId = KotlinInt(int: station.id) }
        replan()
    }

    /// À chaque relevé des stations ou changement de filtre, le trajet se recalcule sur les nouvelles données.
    func refresh() {
        replan()
    }

    /// Passe au nouvel état. Changer de champ vide la recherche ; un trajet aux bouts nouveaux oublie les
    /// stations choisies à la main et se recalcule ; un trajet abandonné repart de zéro.
    private func change(_ next: VelovTripDraft) {
        let previous = draft
        draft = next
        if next.field != previous.field || next.searching != previous.searching { updateQuery("") }
        if !next.complete {
            planTask?.cancel()
            plan = nil
            departureStep = 0
            departureId = nil
            arrivalId = nil
        } else if next.from != previous.from || next.to != previous.to {
            departureId = nil
            arrivalId = nil
            plan = nil
            replan()
        }
    }

    private func replan() {
        guard let from = draft.from, let to = draft.to, let velov else { return }
        planTask?.cancel()
        let stations = velov.velovStations
        let origin = velov.velovOriginEpochMs
        let filter = velov.velovFilter
        let step = departureStep
        let departureId = departureId
        let arrivalId = arrivalId
        planTask = Task { [weak self] in
            let plan = try? await VelovForecastService.companion.shared.trip(
                from: from, to: to, stations: stations, originEpochMs: origin, step: step,
                bikes: filter, departureId: departureId, arrivalId: arrivalId
            )
            guard let self, let plan, !Task.isCancelled else { return }
            self.plan = plan
        }
    }
}

/// Ce que « Où allez-vous ? » trouve pour le texte tapé : les stations aussitôt, les adresses après une
/// courte pause de la frappe.
@MainActor
final class VelovTripSearchResults: ObservableObject {
    @Published private(set) var query = ""
    /// Adresses et lieux trouvés pour `query`.
    @Published private(set) var places: [VelovPlace] = []
    /// Stations dont le nom contient `query`, trouvées sans réseau.
    @Published private(set) var stations: [VelovStation] = []
    /// Vrai pendant que la recherche d'adresses répond.
    @Published private(set) var isLooking = false
    @Published private(set) var searchFailed = false
    private var searchTask: Task<Void, Never>?

    func update(_ text: String, stations all: [VelovStation]) {
        query = text
        stations = VelovTripSearch.shared.stations(query: text, stations: all)
        searchTask?.cancel()
        let typed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard typed.count >= Int(VelovTripSearch.shared.MIN_QUERY_LENGTH) else {
            places = []
            isLooking = false
            searchFailed = false
            return
        }
        isLooking = true
        searchTask = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(300))
            guard !Task.isCancelled else { return }
            let found = try? await PlaceSearchService.companion.shared.search(query: typed)
            guard let self, !Task.isCancelled else { return }
            self.places = found ?? []
            self.searchFailed = found == nil
            self.isLooking = false
        }
    }
}
