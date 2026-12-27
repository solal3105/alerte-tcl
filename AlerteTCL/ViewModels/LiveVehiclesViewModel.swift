import Foundation
import SwiftUI
import Combine
import CoreLocation
import MapKit
import Shared

@MainActor
final class LiveVehiclesViewModel: ObservableObject {
    @Published var vehicles: [Vehicle] = []
    /// Non-@Published: mis à jour à chaque fetch (30 s) mais relu à chaque top
    /// de l'`AnimationClock` par la carte, donc
    /// pas besoin de déclencher `objectWillChange` pour faire rafraîchir la vue.
    /// Eviter de publier ce dict (~1000 entrées) économise des invalidations SwiftUI.
    var animatedVehicles: [String: AnimatedVehicle] = [:]
    /// Les lignes de bus et leurs tracés.
    private var busLines: [NetworkLine] = [] {
        didSet { linesChanged() }
    }
    /// Le métro, les funiculaires, les trams et le Rhônexpress, avec leurs tracés.
    private var transitLines: [NetworkLine] = [] {
        didSet { linesChanged() }
    }
    /// Les lignes dont la carte dessine le tracé, du dessous vers le dessus.
    @Published private(set) var shownLines: [NetworkLine] = []
    @Published private(set) var error: String?
    @Published private(set) var lastUpdate: Date?
    @Published var selectedVehicleType: VehicleType? {
        didSet {
            UserDefaults.standard.set(selectedVehicleType?.rawValue, forKey: PersistenceKey.selectedVehicleType)
            updateFilteredVehicles()
        }
    }
    @Published var selectedLine: String? {
        didSet { updateFilteredVehicles() }
    }
    @Published var selectedLines: Set<String> = [] {
        didSet {
            UserDefaults.standard.set(Array(selectedLines), forKey: PersistenceKey.selectedLines)
        }
    }
    /// Filtre « bus de cet arrêt » (ligne + sens) choisi depuis la fiche d'un arrêt.
    /// Volontairement non persisté : il disparaît à la fermeture de l'application.
    @Published private(set) var stopFocus: StopLineFocus? {
        didSet {
            updateFilteredVehicles()
            updateShownLines()
        }
    }
    @Published var showBusTraces = false {
        didSet { tracesChanged(showBusTraces, key: PersistenceKey.showBusTraces) }
    }
    @Published var showTramTraces = true {
        didSet { tracesChanged(showTramTraces, key: PersistenceKey.showTramTraces) }
    }
    @Published var showMetroTraces = true {
        didSet { tracesChanged(showMetroTraces, key: PersistenceKey.showMetroTraces) }
    }
    /// Non-@Published : lu par le filtre de l'écran mais pas par
    /// les Views SwiftUI (la carte est en UIKit). Publier cette propriété
    /// invaliderait le body de `LiveMapView` à chaque mouvement de caméra
    /// (~60 Hz en glissement) et relancerait `updateUIView`.
    var visibleRegion: MKCoordinateRegion?
    /// La carte montre les rues : ses véhicules les suivent d'une position à la suivante, au lieu de glisser tout droit.
    var showsStreets = false {
        didSet { if showsStreets != oldValue { prepareStreets() } }
    }
    /// Les rues de chaque ligne affichée, préparées une fois.
    private var streetRoutes: [String: StreetRoutes] = [:]
    @Published private(set) var isLive = false
    /// Incrémenté quand la palette officielle des couleurs de lignes change : la carte
    /// régénère alors ses images de véhicules, d'arrêts et de tracés.
    @Published private(set) var paletteVersion = 0
    
    /// Ceux que montre la carte, et un peu autour ; les vues lisent `displayVehicles`.
    @Published private(set) var filteredVehicles: [Vehicle] = []
    
    private var streamTask: Task<Void, Never>?
    /// Les toutes premières positions, demandées avant que l'écran se dessine : au lancement, il occupe l'interface un bon moment.
    private var firstBatch: Task<SIRILiteService.VehicleBatch, Error>? = Task.detached {
        try await SIRILiteService.shared.fetchVehiclePositions()
    }
    /// La demande de positions en cours.
    private var loading: Task<Void, Never>?
    private var regionUpdateTask: Task<Void, Never>?
    private var consecutiveErrors = 0
    /// Délai annoncé par le relais lors du dernier fetch réussi (rythme : `LivePolling`, module partagé).
    private var refreshInMs: Int64?
    
    private var cachedAvailableLines: [String] = []
    private var lastLineNames: Set<String> = []
    
    let favoriteLinesService = FavoriteLinesService.shared

    private enum PersistenceKey {
        static let selectedLines = "liveMap.selectedLines"
        static let selectedVehicleType = "liveMap.selectedVehicleType"
        static let showBusTraces = "liveMap.showBusTraces"
        static let showTramTraces = "liveMap.showTramTraces"
        static let showMetroTraces = "liveMap.showMetroTraces"
    }

    init() {
        if let saved = UserDefaults.standard.array(forKey: PersistenceKey.selectedLines) as? [String] {
            _selectedLines = Published(initialValue: Set(saved))
        }
        if let raw = UserDefaults.standard.string(forKey: PersistenceKey.selectedVehicleType) {
            _selectedVehicleType = Published(initialValue: VehicleType(rawValue: raw))
        }
        if UserDefaults.standard.object(forKey: PersistenceKey.showBusTraces) != nil {
            _showBusTraces = Published(initialValue: UserDefaults.standard.bool(forKey: PersistenceKey.showBusTraces))
        }
        if UserDefaults.standard.object(forKey: PersistenceKey.showTramTraces) != nil {
            _showTramTraces = Published(initialValue: UserDefaults.standard.bool(forKey: PersistenceKey.showTramTraces))
        }
        if UserDefaults.standard.object(forKey: PersistenceKey.showMetroTraces) != nil {
            _showMetroTraces = Published(initialValue: UserDefaults.standard.bool(forKey: PersistenceKey.showMetroTraces))
        }
        // La persistance de la palette est branchée au démarrage de l'app ; on y ajoute le
        // rafraîchissement de la carte sans écraser cette persistance.
        let persist = LinePalette.shared.onChange
        LinePalette.shared.onChange = { [weak self] encoded in
            persist?(encoded)
            Task { @MainActor in self?.paletteVersion += 1 }
        }
    }

    /// Charge l'index des fiches horaires, qui porte la palette officielle des couleurs de lignes,
    /// et retire des filtres enregistrés les lignes qui n'existent plus (renumérotation du réseau).
    func loadLinePalette() async {
        do {
            let index = try await TimetableService.companion.shared.awaitIndex()
            let kept = MapFilterTexts.shared.keepKnownLines(selected: selectedLines, index: index)
            if kept != selectedLines {
                AppLogger.debug("🧹 Filtres de lignes disparues du réseau retirés : \(selectedLines.subtracting(kept).sorted())")
                selectedLines = kept
            }
            if let line = selectedLine, index.line(name: line) == nil { selectedLine = nil }
            updateFilteredVehicles()
        } catch {
            AppLogger.debug("⚠️ Palette des lignes indisponible : \(error.localizedDescription)")
        }
    }

    /// Vrai quand les filtres enregistrés (type, lignes) ne laissent aucun véhicule, où que soit la carte.
    var filtersHideAllVehicles: Bool {
        guard stopFocus == nil, !vehicles.isEmpty,
              selectedVehicleType != nil || selectedLine != nil || !selectedLines.isEmpty else { return false }
        return !vehicles.contains(where: matchesUserFilters)
    }

    /// Filtres choisis par l'utilisateur (type de véhicule, ligne ou lignes), hors filtre d'arrêt.
    private func matchesUserFilters(_ vehicle: Vehicle) -> Bool {
        if let type = selectedVehicleType, vehicle.vehicleType != type { return false }
        if let line = selectedLine, !line.isEmpty { return vehicle.lineName == line }
        return selectedLines.isEmpty || selectedLines.contains(vehicle.lineName)
    }
    
    private func updateFilteredVehicles() {
        // Le filtre d'arrêt prime sur les autres : on veut voir ces bus, quels que soient les réglages.
        let chosen = stopFocus == nil ? vehicles.filter(matchesUserFilters) : stopFocusVehicles
        let shown = chosen.visibleIn(region: visibleRegion, buffer: .standard) { $0.coordinate }
        if shown != filteredVehicles { filteredVehicles = shown }
        prepareStreets()
    }

    /// Ceux qui roulent par les rues : tous ceux de l'écran quand la carte les montre, et de loin celui qu'on suit.
    private var streetVehicles: [Vehicle] {
        showsStreets ? filteredVehicles : filteredVehicles.filter { $0.id == stopFocus?.vehicleId }
    }

    /// D'autres lignes viennent d'arriver.
    private func linesChanged() {
        streetRoutes = [:]
        prepareStreets()
        updateShownLines()
    }

    /// Un réglage des tracés vient de changer.
    private func tracesChanged(_ areShown: Bool, key: String) {
        UserDefaults.standard.set(areShown, forKey: key)
        updateShownLines()
    }

    /// Celle qu'on suit, seule, quels que soient les réglages ; sinon celles qu'ils laissent voir.
    private func updateShownLines() {
        let lines: [NetworkLine] = if let focus = stopFocus {
            (busLines + transitLines).filter { focus.isLine(name: $0.name) }
        } else {
            (showBusTraces ? busLines : []) + transitLines.filter { $0.isTram ? showTramTraces : showMetroTraces }
        }
        if lines != shownLines { shownLines = lines }
    }

    /// Prépare, hors du fil de l'interface, les rues de leurs lignes : elles servent dès la position suivante.
    private func prepareStreets() {
        let lines = transitLines + busLines
        for line in Set(streetVehicles.map(\.lineName)) where streetRoutes[line] == nil {
            let straight = StreetRoutes(traces: [])
            streetRoutes[line] = straight
            Task {
                let ready = await Task.detached(priority: .userInitiated) {
                    StreetRoutes(name: line, lines: lines)
                }.value
                // D'autres tracés sont peut-être arrivés entre-temps
                if streetRoutes[line] === straight { streetRoutes[line] = ready }
            }
        }
    }

    /// Relu à chaque synchronisation de la carte : un véhicule peut franchir le délai
    /// d'obsolescence entre deux fetchs, il ne doit alors plus être redessiné.
    var displayVehicles: [Vehicle] { filteredVehicles.filter(\.isShownOnMap) }
    
    var availableLines: [String] {
        let currentLineNames = Set(vehicles.map { $0.lineName })
        if currentLineNames != lastLineNames {
            cachedAvailableLines = computeAvailableLines()
            lastLineNames = currentLineNames
        }
        
        let linesToFilter: [Vehicle]
        if let type = selectedVehicleType {
            linesToFilter = vehicles.filter { $0.vehicleType == type }
            let filtered = Set(linesToFilter.map { $0.lineName })
            return cachedAvailableLines.filter { filtered.contains($0) }
        }
        
        return cachedAvailableLines
    }
    
    private func computeAvailableLines() -> [String] {
        let uniqueLines = Array(Set(vehicles.map { $0.lineName }))
        
        let lineInfo = uniqueLines.compactMap { line -> (line: String, type: VehicleType, numericValue: Int)? in
            guard let vehicle = vehicles.first(where: { $0.lineName == line }) else { return nil }
            let numericValue = Int(line.filter { $0.isNumber }) ?? Int.max
            return (line, vehicle.vehicleType, numericValue)
        }
        
        return lineInfo.sorted { a, b in
            if a.type.sortOrder != b.type.sortOrder {
                return a.type.sortOrder < b.type.sortOrder
            }
            if a.numericValue != b.numericValue {
                return a.numericValue < b.numericValue
            }
            return a.line < b.line
        }.map { $0.line }
    }
    
    func getFilteredLines(searchText: String) -> [String] {
        let lines = availableLines
        if searchText.isEmpty {
            return lines
        }
        return lines.filter { $0.localizedCaseInsensitiveContains(searchText) }
    }
    
    func getSortedLinesWithFavorites(searchText: String) -> (favorites: [String], others: [String]) {
        let filtered = getFilteredLines(searchText: searchText)
        let favorites = filtered.filter { favoriteLinesService.isFavorite($0) }
        let others = filtered.filter { !favoriteLinesService.isFavorite($0) }
        return (favorites, others)
    }
    
    func loadBusLines() async {
        do {
            busLines = try await BusLineService.companion.shared.fetchBusLines()
            AppLogger.debug("✅ ViewModel: \(busLines.count) lignes de bus chargées")
        } catch {
            AppLogger.debug("❌ Erreur chargement lignes de bus: \(error)")
        }
    }
    
    func loadTransitLines() async {
        do {
            transitLines = try await TransitLineService.companion.shared.fetchTransitLines()
            AppLogger.debug("✅ ViewModel: \(transitLines.count) lignes de métro et de tram chargées")
        } catch {
            AppLogger.debug("❌ Erreur chargement lignes de transport: \(error)")
        }
    }
    
    /// Demande les positions ; qui les demande pendant qu'elles arrivent attend les mêmes.
    func loadVehicles() async {
        if let loading { return await loading.value }
        let request = Task {
            await askForVehicles()
            loading = nil
        }
        loading = request
        await request.value
    }

    /// La toute première fois, un échec se retente aussitôt et se dit ; ensuite, une panne passagère ne se dit qu'au troisième d'affilée.
    private func askForVehicles() async {
        let isFirst = lastUpdate == nil
        let result = await withInitialRetry(attempts: isFirst ? 2 : 1) {
            guard let batch = firstBatch else { return try await SIRILiteService.shared.fetchVehiclePositions() }
            firstBatch = nil
            return try await batch.value
        }
        switch result {
        case .success(let batch):
            applyFetchedVehicles(batch)
        case .failure(let failure):
            consecutiveErrors += 1
            if isFirst || consecutiveErrors >= 3 {
                error = (failure as? ServiceError)?.errorDescription ?? failure.localizedDescription
            }
        case nil:
            break
        }
    }

    /// Applique un lot de véhicules fraîchement récupéré (état, animation, filtrage).
    private func applyFetchedVehicles(_ batch: SIRILiteService.VehicleBatch) {
        let fetched = batch.vehicles
        refreshInMs = batch.refreshInMs
        updateAnimatedVehicles(with: fetched)
        // Les véhicules dont TCL n'a pas retransmis la position depuis `Vehicle.hideAfterSeconds` quittent la carte.
        vehicles = mergeWithGracePeriodVehicles(fetched).filter(\.isShownOnMap)
        lastUpdate = Date()
        error = nil
        consecutiveErrors = 0
        updateFilteredVehicles()
    }
    
    private func updateAnimatedVehicles(with newVehicles: [Vehicle]) {
        let now = CACurrentMediaTime()
        // Lu une fois par cycle (évite N appels cross-process à UIAccessibility).
        let reduceMotion = UIAccessibility.isReduceMotionEnabled
        let inTheStreets = Set(streetVehicles.map(\.id))
        var updated: [String: AnimatedVehicle] = [:]
        updated.reserveCapacity(newVehicles.count)
        
        for vehicle in newVehicles {
            if let existing = animatedVehicles[vehicle.id] {
                let streets = inTheStreets.contains(vehicle.id) ? streetRoutes[vehicle.lineName] : nil
                existing.updateTarget(vehicle: vehicle, streets: streets, duration: 5.0, currentTime: now, reduceMotion: reduceMotion)
                existing.lastSeenAt = Date()
                existing.isActive = true
                updated[vehicle.id] = existing
            } else {
                updated[vehicle.id] = AnimatedVehicle(vehicle: vehicle)
            }
        }
        
        // Période de grâce pour les véhicules temporairement absents
        for (id, animated) in animatedVehicles where updated[id] == nil {
            if !animated.shouldBeRemoved {
                animated.isActive = false
                updated[id] = animated
            }
        }
        
        animatedVehicles = updated
    }
    
    /// Fusionne les véhicules fraîchement récupérés avec ceux en période de grâce
    /// pour éviter le clignotement des véhicules au terminus.
    private func mergeWithGracePeriodVehicles(_ fetched: [Vehicle]) -> [Vehicle] {
        let fetchedIds = Set(fetched.map { $0.id })
        let graceVehicles = animatedVehicles.values
            .filter { !$0.isActive && !fetchedIds.contains($0.id) }
            .map { $0.lastVehicle }
            // Ne pas ajouter un ghost si un véhicule du même trip (même ligne,
            // même type, < 100 m) est déjà présent dans fetched — c'est le même
            // bus physique qui a changé d'identifiant de trip au terminus.
            .filter { ghost in
                !fetched.contains { newV in
                    newV.lineName == ghost.lineName &&
                    newV.vehicleType == ghost.vehicleType &&
                    fastDistance2D(ghost.coordinate, newV.coordinate) < 100
                }
            }
        return fetched + graceVehicles
    }

    @inline(__always)
    private func fastDistance2D(_ a: CLLocationCoordinate2D, _ b: CLLocationCoordinate2D) -> Double {
        let dlat = (b.latitude  - a.latitude)  * 111_320
        let dlon = (b.longitude - a.longitude) * 111_320 * cos(a.latitude * .pi / 180)
        return (dlat * dlat + dlon * dlon).squareRoot()
    }
    
    
    // MARK: - Live Data Stream
    
    /// Demande les positions, puis chaque fois que le relais en a de nouvelles. De retour sur l'onglet ou dans l'application, celles d'avant
    /// peuvent servir encore : rien ne part avant l'heure.
    func startLiveStream() {
        guard !isLive else { return }
        isLive = true
        consecutiveErrors = 0
        streamTask = Task { [weak self] in
            var waitMs = self?.resumeDelayMs ?? 0
            while true {
                await NetworkConfiguration.pause(milliseconds: waitMs)
                guard let self, !Task.isCancelled else { return }
                let start = Date()
                await loadVehicles()
                waitMs = LivePolling.shared.nextDelayMs(
                    refreshInMs: refreshInMs.map { KotlinLong(value: $0) },
                    fetchDurationMs: Self.milliseconds(since: start),
                    consecutiveErrors: Int32(consecutiveErrors)
                )
            }
        }
    }
    
    func stopLiveStream() {
        streamTask?.cancel()
        streamTask = nil
        isLive = false
    }

    private var resumeDelayMs: Int64 {
        LivePolling.shared.resumeDelayMs(
            refreshInMs: refreshInMs.map { KotlinLong(value: $0) },
            ageMs: lastUpdate.map { KotlinLong(value: Self.milliseconds(since: $0)) }
        )
    }

    private static func milliseconds(since date: Date) -> Int64 { Int64(Date().timeIntervalSince(date) * 1000) }
    
    /// Seuil de changement de région pour déclencher une mise à jour (évite micro-mouvements)
    private let regionChangeThreshold: Double = 0.0001
    private var lastProcessedRegion: MKCoordinateRegion?
    
    func updateVisibleRegion(_ region: MKCoordinateRegion) {
        visibleRegion = region
        
        // Early exit si le changement est trop petit (micro-mouvements)
        if let last = lastProcessedRegion {
            let latChange = abs(region.center.latitude - last.center.latitude)
            let lonChange = abs(region.center.longitude - last.center.longitude)
            let spanChange = abs(region.span.latitudeDelta - last.span.latitudeDelta)
            
            if latChange < regionChangeThreshold && 
               lonChange < regionChangeThreshold && 
               spanChange < regionChangeThreshold * 10 {
                return // Changement trop petit, ignorer
            }
        }
        
        // Annuler la mise à jour précédente
        regionUpdateTask?.cancel()
        
        // Debounce de 100ms (réduit de 150ms) avec early-exit ci-dessus
        regionUpdateTask = Task {
            try? await Task.sleep(nanoseconds: 100_000_000)
            guard !Task.isCancelled else { return }
            
            lastProcessedRegion = region
            updateFilteredVehicles()
        }
    }
    
    func toggleLineSelection(_ line: String) {
        if selectedLines.contains(line) {
            selectedLines.remove(line)
        } else {
            selectedLines.insert(line)
        }
        updateFilteredVehicles()
    }
    
    func focusOnStop(_ focus: StopLineFocus) {
        stopFocus = focus
    }

    func clearStopFocus() {
        stopFocus = nil
    }

    /// Les véhicules concernés par le filtre d'arrêt, où que soit la carte.
    var stopFocusVehicles: [Vehicle] {
        guard let focus = stopFocus else { return [] }
        return vehicles.filter { focus.matches(lineName: $0.lineName, vehicleDirection: $0.direction) }
    }

    /// Les véhicules concernés par le filtre d'arrêt, et l'arrêt ; rien sans filtre.
    var stopFocusPlaces: [CLLocationCoordinate2D] {
        guard let focus = stopFocus else { return [] }
        return stopFocusVehicles.map(\.coordinate) + [CLLocationCoordinate2D(latitude: focus.latitude, longitude: focus.longitude)]
    }

    /// La carte ne montre pas tout, ou montre plus que d'habitude.
    var hasActiveFilters: Bool {
        stopFocus != nil || selectedVehicleType != nil || selectedLine != nil || !selectedLines.isEmpty ||
            showBusTraces || !showTramTraces || !showMetroTraces
    }

    func clearFilters() {
        stopFocus = nil
        selectedVehicleType = nil
        selectedLine = nil
        selectedLines.removeAll()
        showBusTraces = false
        showTramTraces = true
        showMetroTraces = true
        updateFilteredVehicles()
    }
    
    deinit {
        streamTask?.cancel()
    }
}
