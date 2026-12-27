import Combine
import Foundation
import MapKit

@MainActor
final class TravauxViewModel: ObservableObject {
    @Published private(set) var travaux: [Travaux] = [] {
        didSet { updateFilter() }
    }
    @Published private(set) var error: String?
    private var lastUpdate: Date?
    private var loadTask: Task<Void, Never>?
    /// Ils ne sont pas encore là, et rien n'a échoué.
    var isWaiting: Bool { lastUpdate == nil && error == nil }

    @Published private(set) var selectedNatureChantier: Set<TravauxNatureChantier> = Set(TravauxNatureChantier.allCases) {
        didSet { updateFilter() }
    }
    @Published var searchText: String = "" {
        didSet { updateFilter() }
    }

    private let cacheExpirationInterval: TimeInterval = 86400 // 24 heures

    // MARK: - Filtre

    private(set) var filteredTravaux: [Travaux] = []

    var hasActiveFilters: Bool {
        selectedNatureChantier.count < TravauxNatureChantier.allCases.count ||
        !searchText.isEmpty
    }

    private func updateFilter() {
        filteredTravaux = travaux.filter { travaux in
            guard selectedNatureChantier.contains(travaux.natureChantier) else { return false }
            return searchText.isEmpty || [travaux.nom, travaux.nomChantier, travaux.commune, travaux.intervenant].contains {
                $0.localizedCaseInsensitiveContains(searchText)
            }
        }
        updateDisplay()
    }

    // MARK: - Ce que la carte dessine

    /// Les chantiers trop proches les uns des autres quand on les voit de très loin.
    @Published private(set) var clusters: [MapCluster<Travaux>] = []
    /// Ceux qui se montrent un par un.
    @Published private(set) var displayTravaux: [Travaux] = []
    /// Ceux dont on voit l'emprise, de près.
    @Published private(set) var areas: [Travaux] = []
    private var visibleRegion: MKCoordinateRegion?

    /// Hauteur de carte (en degrés) à partir de laquelle les chantiers se regroupent, s'ils sont au moins vingt.
    private let clusteringSpan = 0.10
    /// Hauteur de carte (en degrés) en dessous de laquelle leur emprise se dessine, environ trois kilomètres.
    private let areasSpan = 0.03

    /// La carte s'est arrêtée là.
    func show(_ region: MKCoordinateRegion) {
        visibleRegion = region
        updateDisplay()
    }

    private func updateDisplay() {
        let span = visibleRegion?.span.latitudeDelta ?? areasSpan
        if span >= clusteringSpan, filteredTravaux.count >= 20 {
            (clusters, displayTravaux) = ClusteringEngine.createClusters(from: filteredTravaux, zoomLevel: span, config: .dense)
        } else {
            (clusters, displayTravaux) = ([], filteredTravaux)
        }
        areas = span < areasSpan ? filteredTravaux.visibleIn(region: visibleRegion, buffer: .extraLarge) : []
    }

    // MARK: - Chargement

    /// Demande les chantiers tant qu'ils ne sont pas venus. Ceux du jour ne sont pas redemandés.
    func onAppear() {
        loadTask?.cancel()
        loadTask = Task { [weak self] in
            await NetworkConfiguration.untilAnswered {
                await self?.loadTravaux()
                return self?.error == nil
            }
        }
    }

    func onDisappear() { loadTask?.cancel() }

    /// « Réessayer » : la panne s'efface le temps d'une nouvelle demande. Celles qui se répètent d'elles-mêmes la laissent à l'écran.
    func retry() {
        error = nil
        onAppear()
    }

    private func loadTravaux() async {
        // Vérifier si le cache est encore valide (< 24h)
        if let lastUpdate = lastUpdate {
            let timeSinceLastUpdate = Date().timeIntervalSince(lastUpdate)
            if timeSinceLastUpdate < cacheExpirationInterval && !travaux.isEmpty {
                AppLogger.debug("✅ TravauxViewModel: Utilisation du cache (mis à jour il y a \(Int(timeSinceLastUpdate / 3600))h)")
                return
            }
        }
        
        do {
            let found = try await TravauxService.shared.fetchTravaux()
            lastUpdate = Date()
            error = nil
            travaux = found

            AppLogger.debug("✅ TravauxViewModel: \(travaux.count) travaux chargés et mis en cache pour 24h")
        } catch {
            // Arrêté en route parce qu'on a quitté la carte : ce n'est pas une panne
            guard !Task.isCancelled else { return }
            self.error = error.localizedDescription
            AppLogger.debug("⚠️ Erreur travaux (non-bloquante): \(error.localizedDescription)")
        }
    }
    
    // MARK: - Filters
    
    func toggleNatureChantier(_ nature: TravauxNatureChantier) {
        if selectedNatureChantier.contains(nature) {
            selectedNatureChantier.remove(nature)
        } else {
            selectedNatureChantier.insert(nature)
        }
    }
    
    func resetFilters() {
        selectedNatureChantier = Set(TravauxNatureChantier.allCases)
        searchText = ""
    }
}
