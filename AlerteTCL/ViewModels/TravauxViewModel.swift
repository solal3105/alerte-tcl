import Combine
import Foundation
import MapKit

@MainActor
final class TravauxViewModel: ObservableObject {
    @Published private(set) var travaux: [Travaux] = [] {
        didSet { updateFilter() }
    }
    @Published private(set) var isLoading = false
    @Published private(set) var error: String?
    private var lastUpdate: Date?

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

    // MARK: - Lifecycle
    
    func onAppear() {
        // Charger les données en arrière-plan sans bloquer l'affichage.
        // Pas de refresh auto : le cache travaux est journalier (24 h).
        Task(priority: .userInitiated) { [weak self] in
            await self?.loadTravaux()
        }
    }
    
    // MARK: - Data Loading
    
    func loadTravaux() async {
        guard !isLoading else { return }

        // Vérifier si le cache est encore valide (< 24h)
        if let lastUpdate = lastUpdate {
            let timeSinceLastUpdate = Date().timeIntervalSince(lastUpdate)
            if timeSinceLastUpdate < cacheExpirationInterval && !travaux.isEmpty {
                AppLogger.debug("✅ TravauxViewModel: Utilisation du cache (mis à jour il y a \(Int(timeSinceLastUpdate / 3600))h)")
                return
            }
        }
        
        isLoading = true
        error = nil
        defer { isLoading = false }
        
        do {
            travaux = try await TravauxService.shared.fetchTravaux()
            lastUpdate = Date()

            AppLogger.debug("✅ TravauxViewModel: \(travaux.count) travaux chargés et mis en cache pour 24h")
        } catch {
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
