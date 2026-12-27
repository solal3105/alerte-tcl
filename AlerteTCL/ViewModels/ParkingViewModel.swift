import Foundation
import SwiftUI
import MapKit
import Combine
import Shared

@MainActor
final class ParkingViewModel: ObservableObject {
    /// Ce que montre la carte ; chacune a son propre modèle.
    private let type: ParkingType
    @Published private(set) var parkings: [Parking] = []
    @Published private(set) var parcRelais: [Parking] = []
    @Published var showRealtimeParkings: Bool = true {
        didSet {
            if oldValue != showRealtimeParkings {
                updateClustersIfNeeded(force: true)
            }
        }
    }
    @Published var showParcRelais: Bool = true
    /// Stations Vélo'v (type « Vélo'v » seulement), rechargées toutes les minutes comme les parkings voiture.
    @Published private(set) var velovStations: [VelovStation] = [] { didSet { showVelovMarkers() } }
    /// Ce que les marqueurs Vélo'v comptent : tous les vélos, une motorisation, ou les places libres.
    /// Le choix est conservé entre deux lancements.
    @Published private(set) var velovFilter: VelovFilter = VelovFilter.companion.fromName(
        name: UserDefaults.standard.string(forKey: ParkingViewModel.velovFilterKey)
    ) { didSet { showVelovMarkers() } }
    private static let velovFilterKey = "parking.velovFilter"
    /// Heure où `velovStations` a été relevé (epoch, ms) : le départ des prévisions, le même pour la
    /// carte et pour la fiche d'une station.
    @Published private(set) var velovOriginEpochMs: Int64 = 0
    /// Vrai quand une prévision existe pour le relevé courant : la carte montre alors son curseur d'heure.
    @Published private(set) var velovForecastAvailable = false
    /// Échéance du curseur d'heure de la carte : 0 pour « Maintenant », puis une par quart d'heure.
    /// Pas publiée : le panneau du curseur affiche lui-même l'échéance sous le doigt, et la carte n'est
    /// redessinée qu'une fois par échéance, à l'arrivée de ses marqueurs.
    private(set) var velovForecastStep: Int32 = 0
    /// Marqueurs prévus à l'échéance du curseur. Nil à « Maintenant », et tant que la première prévision
    /// demandée n'est pas arrivée : la carte dessine alors l'état réel.
    private var velovForecastMarkers: [VelovMapMarker]? { didSet { showVelovMarkers() } }
    /// Ce que la carte dessine : l'état réel de chaque station, ou sa prévision quand la barre d'heure a quitté « Maintenant ».
    @Published private(set) var velovMarkers: [VelovMapMarker] = []
    @Published private(set) var error: String?
    // Pas publiés : aucun écran ne les montre, et chaque changement ferait repasser la carte sur tous ses repères
    private var isLoading = false
    private var lastUpdate: Date?
    private(set) var isViewActive = false
    /// Ce que la carte montre depuis qu'elle s'est arrêtée, et sa hauteur en degrés.
    private var visibleRegion: MKCoordinateRegion?
    private var currentZoomLevel: Double { visibleRegion?.span.latitudeDelta ?? 0.15 }

    /// Le chargement en cours : le suivant le remplace.
    private var loadTask: Task<Void, Never>?
    private var refreshTask: Task<Void, Never>?
    private let refreshInterval: TimeInterval = 60
    
    private let clusteringConfig: ClusteringEngine.Configuration = .default

    init(type: ParkingType) {
        self.type = type
    }

    // MARK: - Viewport Filtering
    
    /// Parkings visibles dans la région actuelle (avec buffer)
    /// Note: Si aucune région n'est définie, retourne tous les parkings
    var visibleParkings: [Parking] {
        guard visibleRegion != nil else { return parkings }
        // Buffer plus large pour les vélos pour améliorer les performances
        let bufferConfig: ViewportFilter.BufferConfig = type == .bike ? .large : .standard
        return parkings.visibleIn(region: visibleRegion, buffer: bufferConfig)
    }
    
    // MARK: - Clustering

    @Published private(set) var displayClusters: [MapCluster<Parking>] = []
    @Published private(set) var displayParkings: [Parking] = []
    private var lastClusteringZoom: Double = 0
    private var lastClusteringIds: [String] = []

    /// Clustering actif dès que ≥ 50 points visibles (vélo/2-roues), ou selon le zoom (voitures).
    private func shouldCluster(_ visible: [Parking]) -> Bool {
        hasLiveData ? ClusteringEngine.shouldCluster(zoomLevel: currentZoomLevel, config: clusteringConfig) : visible.count >= 50
    }

    private func updateClustersIfNeeded(force: Bool = false) {
        // Le filtre temps réel masque les parkings voiture et laisse les P+R (showParcRelais)
        let visible = type == .car && !showRealtimeParkings ? [] : visibleParkings
        let ids = visible.map(\.id)
        guard force || abs(currentZoomLevel - lastClusteringZoom) > 0.003 || ids != lastClusteringIds else { return }
        lastClusteringZoom = currentZoomLevel
        lastClusteringIds = ids

        if shouldCluster(visible) {
            let result = ClusteringEngine.createClusters(from: visible, zoomLevel: currentZoomLevel, config: clusteringConfig)
            displayClusters = result.clusters
            displayParkings = result.unclustered
        } else {
            displayClusters = []
            // Plafond à 500 markers individuels pour ne pas saturer MapKit
            displayParkings = visible.count <= 500 ? visible : Array(visible.prefix(500))
        }
    }

    /// La carte s'est arrêtée là.
    func show(_ region: MKCoordinateRegion) {
        visibleRegion = region
        updateClustersIfNeeded()
        if !hasLiveData { loadShownRegion() }
    }

    // MARK: - Chargement

    /// Les parkings voiture, tous d'un coup : ils ne sont que quelques dizaines.
    private func loadParkings() async {
        guard !isLoading, !Task.isCancelled else { return }
        isLoading = true
        defer { isLoading = false }
        do {
            let found = try await ParkingService.shared.fetchParkings()
            guard !Task.isCancelled else { return }
            clearError()
            parkings = found.sorted { $0.nom < $1.nom }
            lastUpdate = Date()
            updateClustersIfNeeded(force: true)
        } catch {
            report(error)
        }
    }

    /// Les arceaux et les places de deux-roues, des milliers, seulement là où la carte s'est arrêtée. Rien n'est demandé tant qu'elle
    /// bouge, et un nouvel endroit remplace le précédent, même s'il n'est pas arrivé. Le service garde ce qu'il a déjà reçu, et ce qui n'est
    /// pas venu se redemande.
    private func loadShownRegion() {
        guard let region = visibleRegion else { return }
        loadTask?.cancel()
        loadTask = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(300))
            await NetworkConfiguration.untilAnswered {
                await self?.loadParkings(in: region)
                return self?.error == nil
            }
        }
    }

    private func loadParkings(in region: MKCoordinateRegion) async {
        do {
            let found = try await ParkingService.shared.fetchParkings(type: type, in: region)
            guard !Task.isCancelled else { return }
            clearError()
            let known = Set(parkings.map(\.id))
            let new = found.filter { !known.contains($0.id) }
            guard !new.isEmpty else { return }
            parkings += new
            updateClustersIfNeeded(force: true)
        } catch {
            report(error)
        }
    }

    /// Stations Vélo'v avec leur disponibilité (relais, cache d'une minute côté module partagé).
    private func loadVelovStations() async {
        guard !Task.isCancelled else { return }
        // Premier affichage des stations : le modèle de prévision se charge pendant qu'elles arrivent.
        if velovStations.isEmpty { VelovForecastService.companion.shared.warmUp() }
        do {
            let stations = try await VelovService.companion.shared.fetchStations(forceRefresh: false)
            guard !Task.isCancelled else { return }
            clearError()
            // Le tableau est gardé tel que le module partagé l'a rendu : c'est lui que la prévision reçoit.
            velovStations = stations
            let now = Date()
            velovOriginEpochMs = Int64(now.timeIntervalSince1970 * 1000)
            lastUpdate = now
            await refreshVelovForecast()
        } catch {
            report(error)
        }
    }

    private func showVelovMarkers() {
        velovMarkers = velovForecastMarkers ?? velovStations.map { VelovMapMarker(station: $0, filter: velovFilter) }
    }

    /// La station `id` dans le dernier relevé : une fiche ouverte suit ainsi les rafraîchissements.
    func velovStation(id: Int32) -> VelovStation? {
        velovStations.first { $0.id == id }
    }

    /// Voitures et Vélo'v ont une disponibilité en direct, rechargée toutes les minutes.
    private var hasLiveData: Bool { type == .car || type == .velov }

    /// Le premier relevé n'est pas encore là, et rien n'a échoué. Les arceaux et les deux-roues arrivent par endroits : leur carte
    /// n'attend pas.
    var isWaiting: Bool { hasLiveData && lastUpdate == nil && error == nil }

    /// Vrai quand le dernier relevé a moins d'une minute et qu'il a des données à montrer.
    private var isFresh: Bool {
        guard let lastUpdate, error == nil else { return false }
        let shown = type == .velov ? !velovStations.isEmpty : !parkings.isEmpty
        return shown && Date().timeIntervalSince(lastUpdate) < refreshInterval
    }

    /// Change ce que les marqueurs Vélo'v comptent, et retient le choix.
    func selectVelovFilter(_ filter: VelovFilter) {
        guard filter != velovFilter else { return }
        velovFilter = filter
        UserDefaults.standard.set(filter.name, forKey: Self.velovFilterKey)
        prepareVelovForecastMarkers()
        refreshVelovForecastMarkers()
    }

    // MARK: - Prévision Vélo'v

    /// Déplace le curseur d'heure de la carte. À « Maintenant », la carte reprend aussitôt l'état réel ;
    /// au-delà, elle garde ce qu'elle montre jusqu'à l'arrivée de la prévision demandée.
    func selectVelovForecastStep(_ step: Int32) {
        guard step != velovForecastStep else { return }
        velovForecastStep = step
        refreshVelovForecastMarkers()
    }

    /// La prévision de `station` pour sa fiche, sur le relevé et l'heure de départ de la carte ; nil
    /// quand il n'y a rien à montrer (pas de prévision, station fermée ou inconnue du modèle).
    func velovForecastSheet(for station: VelovStation) async -> VelovForecastSheet? {
        try? await VelovForecastService.companion.shared.sheet(station: station, stations: velovStations, originEpochMs: velovOriginEpochMs)
    }

    /// À chaque relevé des stations (toutes les minutes) : la prévision est-elle encore disponible ?
    /// Le curseur garde son échéance, qui part désormais du nouveau relevé (l'heure visée avance d'une
    /// minute), et la carte ce qu'elle montre jusqu'à l'arrivée des marqueurs recalculés. Si la prévision
    /// n'est plus disponible, le curseur disparaît et la carte revient à l'état réel.
    private func refreshVelovForecast() async {
        let origin = velovOriginEpochMs
        let available = (try? await VelovForecastService.companion.shared.isAvailable(originEpochMs: origin))?.boolValue ?? false
        guard origin == velovOriginEpochMs else { return }
        if available != velovForecastAvailable { velovForecastAvailable = available }
        if !available { velovForecastStep = 0 }
        prepareVelovForecastMarkers()
        refreshVelovForecastMarkers()
    }

    /// Fait calculer en arrière-plan les marqueurs des 96 échéances du relevé et du filtre courants,
    /// seulement quand la barre d'heure a quitté « Maintenant » : en glissant, chaque échéance est alors
    /// déjà prête. À « Maintenant », rien n'est calculé : le premier glissement fait partir le calcul, en
    /// commençant par l'échéance sous le doigt, et le téléphone ne refait pas 96 prévisions chaque minute
    /// pour une barre que personne ne touche.
    private func prepareVelovForecastMarkers() {
        guard velovForecastAvailable, velovForecastStep > 0 else { return }
        VelovForecastService.companion.shared.prepareMarkers(stations: velovStations, originEpochMs: velovOriginEpochMs, filter: velovFilter)
    }

    /// Demande les marqueurs de l'échéance, du relevé et du filtre courants. Annuler une tâche Swift
    /// n'arrête pas le calcul Kotlin : une réponse nulle (demande dépassée par une plus récente) ou
    /// arrivée après un changement d'échéance, de relevé ou de filtre est ignorée.
    private func refreshVelovForecastMarkers() {
        let step = velovForecastStep
        guard step > 0 else {
            if velovForecastMarkers != nil { velovForecastMarkers = nil }
            return
        }
        let stations = velovStations
        let origin = velovOriginEpochMs
        let filter = velovFilter
        Task { [weak self] in
            let markers = try? await VelovForecastService.companion.shared.markers(stations: stations, originEpochMs: origin, step: step, filter: filter)
            guard let self, let markers,
                  step == self.velovForecastStep, origin == self.velovOriginEpochMs, filter == self.velovFilter else { return }
            self.velovForecastMarkers = markers.map { VelovMapMarker(forecast: $0, filter: filter) }
        }
    }

    /// Ne publie qu'un changement : la carte n'est pas redessinée pour rien à chaque relevé.
    private func clearError() {
        if error != nil { error = nil }
    }

    /// Un chargement arrêté en route, parce que la carte a bougé ou qu'on l'a quittée, n'est pas une panne.
    private func report(_ error: Error) {
        guard !Task.isCancelled else { return }
        AppLogger.debug("⚠️ \(type.rawValue) : \(error.localizedDescription)")
        if self.error != error.localizedDescription { self.error = error.localizedDescription }
    }

    /// « Réessayer » : la panne s'efface le temps d'une nouvelle demande. Celles qui se répètent d'elles-mêmes la laissent à l'écran
    /// jusqu'à ce que le réseau réponde.
    func retry() async {
        clearError()
        await reload()
    }

    /// Redemande ce que la carte montre.
    private func reload() async {
        switch type {
        case .car:
            async let prLoad: Void = loadParcRelais()
            await loadParkings()
            await prLoad
        case .velov: await loadVelovStations()
        case .bike, .motorized2Wheel: loadShownRegion()
        }
    }
    
    private func startAutoRefresh() {
        stopAutoRefresh()
        // Le premier rechargement tombe une minute après le dernier relevé, pas une minute après le
        // retour sur la carte : des données gardées depuis un instant ne sont pas redemandées.
        let age = lastUpdate.map { Date().timeIntervalSince($0) } ?? refreshInterval
        let firstWait = min(max(refreshInterval - age, 1), refreshInterval)
        refreshTask = Task { [weak self] in
            var wait = firstWait
            while !Task.isCancelled {
                guard let self else { return }
                guard self.isViewActive else { return }
                await NetworkConfiguration.pause(milliseconds: Int64(wait * 1000))
                guard !Task.isCancelled, self.isViewActive else { return }
                await self.reload()
                wait = self.refreshInterval
            }
        }
    }
    
    private func stopAutoRefresh() {
        refreshTask?.cancel()
        refreshTask = nil
    }
    
    func onAppear() {
        isViewActive = true
        guard hasLiveData else { return loadShownRegion() }
        loadTask?.cancel()
        loadTask = Task(priority: .userInitiated) { [weak self] in
            guard let self, !Task.isCancelled else { return }
            // Recharger si le dernier relevé date de plus d'une minute ; un simple retour sur l'onglet garde ce qui est à l'écran,
            // prévision comprise
            if !self.isFresh { await self.reload() }
            self.startAutoRefresh()
        }
    }

    /// Les P+R et leurs places libres.
    private func loadParcRelais() async {
        do {
            parcRelais = try await ParcRelaisService.shared.fetchParcRelais()
        } catch {
            AppLogger.debug("⚠️ ParcRelais: \(error.localizedDescription)")
        }
    }

    /// P+R affichables : exclut ceux déjà présents dans le dataset parkings standard
    /// (dédup recalculée à chaque lecture — insensible à l'ordre d'arrivée des fetchs)
    var visibleParcRelais: [Parking] {
        let existingNoms = Set(parkings.map { $0.nom.lowercased().trimmingCharacters(in: .whitespaces) })
        return parcRelais.filter { !existingNoms.contains($0.nom.lowercased().trimmingCharacters(in: .whitespaces)) }
    }
    
    func onDisappear() {
        isViewActive = false
        stopAutoRefresh()
        loadTask?.cancel()
    }
}
