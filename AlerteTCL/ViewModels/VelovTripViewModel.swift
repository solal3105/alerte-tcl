import Foundation
import CoreLocation
import Shared

/// Le trajet Vélo'v de l'onglet : d'où l'on part, où l'on va, la recherche « Où allez-vous ? » qui les
/// choisit, et les stations proposées. Ce qui s'écrit et se choisit vient du module partagé
/// (`VelovTripSearch`, `PlaceSearchService`, `VelovForecastService.trip`) : cette classe ne garde que
/// l'état de l'écran. Les stations, l'heure du relevé et le filtre sont ceux de la carte (`ParkingViewModel`).
@MainActor
final class VelovTripViewModel: ObservableObject {
    /// Le bout du trajet que la recherche remplit.
    enum Field { case from, to }

    @Published private(set) var from: VelovPlace?
    @Published private(set) var to: VelovPlace?
    /// Vrai tant que la recherche est ouverte.
    @Published private(set) var isSearching = false
    @Published private(set) var field: Field = .to
    @Published private(set) var query = ""
    /// Adresses et lieux trouvés pour `query`.
    @Published private(set) var places: [VelovPlace] = []
    /// Stations dont le nom contient `query`, trouvées sans réseau.
    @Published private(set) var stations: [VelovStation] = []
    /// Vrai pendant que la recherche d'adresses répond.
    @Published private(set) var isLooking = false
    @Published private(set) var searchFailed = false
    /// Le trajet proposé ; nil pendant le premier calcul.
    @Published private(set) var plan: VelovTripPlan?
    /// Échéance du départ : 0 pour « maintenant », puis une par quart d'heure.
    @Published private(set) var departureStep: Int32 = 0

    /// Stations choisies à la main dans « Autres stations ».
    private var departureId: KotlinInt?
    private var arrivalId: KotlinInt?
    private weak var velov: ParkingViewModel?
    private var searchTask: Task<Void, Never>?
    private var planTask: Task<Void, Never>?

    /// Un trajet est montré dès que ses deux bouts sont choisis.
    var isActive: Bool { from != nil && to != nil }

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

    /// « Où allez-vous ? » : le départ est la position quand elle est connue, sinon la recherche commence par lui.
    func beginSearch() {
        if from == nil { from = myPosition }
        edit(from == nil ? .from : .to)
        isSearching = true
    }

    /// « Partir d'ici » sur une station : elle devient le départ, et la recherche demande l'arrivée.
    func start(from station: VelovStation) {
        reset()
        from = VelovPlace.companion.station(station: station)
        edit(.to)
        isSearching = true
    }

    /// Passe la recherche sur l'autre bout du trajet, champ vide.
    func edit(_ field: Field) {
        self.field = field
        updateQuery("")
    }

    /// Le texte tapé : les stations se cherchent aussitôt, les adresses après une courte pause de la frappe.
    func updateQuery(_ text: String) {
        query = text
        stations = VelovTripSearch.shared.stations(query: text, stations: velov?.velovStations ?? [])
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

    /// Un lieu choisi dans la recherche. Quand les deux bouts sont connus, la recherche se ferme et le
    /// trajet se calcule ; sinon elle passe au bout qui manque.
    func choose(_ place: VelovPlace) {
        switch field {
        case .from: from = place
        case .to: to = place
        }
        if from == nil { return edit(.from) }
        if to == nil { return edit(.to) }
        isSearching = false
        updateQuery("")
        restart()
    }

    /// Échange le départ et l'arrivée.
    func swap() {
        (from, to) = (to, from)
        if isActive { restart() }
    }

    /// Ferme la recherche ; un trajet qui n'a pas ses deux bouts est abandonné.
    func cancelSearch() {
        isSearching = false
        updateQuery("")
        if !isActive { reset() }
    }

    /// Ferme le trajet : la carte revient aux stations.
    func close() {
        reset()
    }

    func selectDeparture(_ step: Int32) {
        guard step != departureStep else { return }
        departureStep = step
        replan()
    }

    func chooseDeparture(_ station: VelovStation) {
        departureId = KotlinInt(int: station.id)
        replan()
    }

    func chooseArrival(_ station: VelovStation) {
        arrivalId = KotlinInt(int: station.id)
        replan()
    }

    /// À chaque relevé des stations ou changement de filtre, le trajet se recalcule sur les nouvelles données.
    func refresh() {
        replan()
    }

    /// Nouveau trajet : les stations choisies à la main ne valent plus, la carte attend la réponse.
    private func restart() {
        departureId = nil
        arrivalId = nil
        plan = nil
        replan()
    }

    private func replan() {
        guard let from, let to, let velov else { return }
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

    private func reset() {
        planTask?.cancel()
        from = nil
        to = nil
        plan = nil
        departureStep = 0
        departureId = nil
        arrivalId = nil
    }
}
