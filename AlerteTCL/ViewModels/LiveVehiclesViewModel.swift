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
    @Published var isLoading = false
    @Published var error: String?
    @Published var lastUpdate: Date?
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
    @Published var isInitialLoadComplete = false
    @Published var isLive = false
    /// Incrémenté quand la palette officielle des couleurs de lignes change : la carte
    /// régénère alors ses images de véhicules, d'arrêts et de tracés.
    @Published private(set) var paletteVersion = 0
    
    // Cached computed properties for performance
    // `filteredVehicles` est un état interne : les vues lisent `displayVehicles`.
    // Inutile de déclencher une seconde publication par fetch.
    private(set) var filteredVehicles: [Vehicle] = []
    
    private var streamTask: Task<Void, Never>?
    private var regionUpdateTask: Task<Void, Never>?
    private var consecutiveErrors = 0
    /// Délai annoncé par le relais lors du dernier fetch réussi (rythme : `LivePolling`, module partagé).
    private var refreshInMs: Int64?
    private var isFirstLoad = true
    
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
            let index = try await TimetableService.companion.shared.fetchIndex()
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
        var result = vehicles
        
        if let focus = stopFocus {
            // Le filtre d'arrêt prime sur les autres : on veut voir ces bus, quels que soient les réglages.
            result = result.filter { focus.matches(lineName: $0.lineName, vehicleDirection: $0.direction) }
        } else {
            result = result.filter(matchesUserFilters)
        }
        
        // Filtrage viewport avec buffer standard
        result = result.visibleIn(region: visibleRegion, buffer: .standard, coordinateProvider: { $0.coordinate })
        
        filteredVehicles = result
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
                let ready = await Task.detached(priority: .utility) {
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
    
    func vehicleTypeForLine(_ line: String) -> VehicleType? {
        vehicles.first { $0.lineName == line }?.vehicleType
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
    
    func loadVehicles() async {
        guard !isLoading else { return }

        isLoading = true
        error = nil
        consecutiveErrors = 0
        defer { isLoading = false }

        // Retry automatique réservé au premier chargement
        let result = await withInitialRetry(attempts: isInitialLoadComplete ? 1 : 2) {
            try await SIRILiteService.shared.fetchVehiclePositions()
        }

        // nil = annulation (vue quittée pendant le chargement) : rien à afficher
        guard let result else { return }

        switch result {
        case .success(let batch):
            applyFetchedVehicles(batch)
            isInitialLoadComplete = true
        case .failure(let lastError):
            // Toutes les tentatives ont échoué
            self.error = (lastError as? ServiceError)?.errorDescription ?? lastError.localizedDescription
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
        
        if isFirstLoad {
            isFirstLoad = false
        }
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
    
    func startLiveStream() {
        // Si le stream tourne déjà, ne pas le redémarrer inutilement
        // (évite le freeze de l'animationTask lors de transitions .inactive → .active)
        guard !isLive else { return }
        isLive = true
        consecutiveErrors = 0
        error = nil
        streamTask = Task { [weak self] in
            while !Task.isCancelled {
                guard let self else { return }
                
                let fetchStart = Date()
                await self.fetchVehiclesQuietly()
                let fetchDurationMs = Int64(Date().timeIntervalSince(fetchStart) * 1000)
                let waitMs = LivePolling.shared.nextDelayMs(
                    refreshInMs: self.refreshInMs.map { KotlinLong(value: $0) },
                    fetchDurationMs: fetchDurationMs,
                    consecutiveErrors: Int32(self.consecutiveErrors)
                )
                try? await Task.sleep(nanoseconds: UInt64(waitMs) * 1_000_000)
            }
        }
    }
    
    func stopLiveStream() {
        streamTask?.cancel()
        streamTask = nil
        isLive = false
    }

    /// Appelé au retour en foreground : force un fetch immédiat
    /// puis s'assure que le stream tourne.
    /// Fonctionne que le stream ait été arrêté (background long) ou non (inactive court).
    func resumeFromForeground() {
        // Redémarrer le stream : startLiveStream débute toujours par un fetch
        stopLiveStream()
        startLiveStream()
    }
    
    private func fetchVehiclesQuietly() async {
        do {
            applyFetchedVehicles(try await SIRILiteService.shared.fetchVehiclePositions())
        } catch {
            consecutiveErrors += 1
            // Only surface error after 3 consecutive failures (transient tolerance)
            if consecutiveErrors >= 3 {
                self.error = (error as? ServiceError)?.errorDescription ?? error.localizedDescription
            }
            AppLogger.debug("⚠️ Stream fetch error (\(consecutiveErrors)): \(error.localizedDescription)")
        }
    }
    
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

    /// Nombre de véhicules concernés par le filtre d'arrêt, hors limitation à l'écran.
    var stopFocusVehicleCount: Int {
        guard let focus = stopFocus else { return 0 }
        return vehicles.filter { focus.matches(lineName: $0.lineName, vehicleDirection: $0.direction) }.count
    }

    /// Cadre l'arrêt et les véhicules concernés par le filtre d'arrêt (nil sans filtre).
    func stopFocusRegion() -> MKCoordinateRegion? {
        guard let focus = stopFocus else { return nil }
        var coordinates = vehicles
            .filter { focus.matches(lineName: $0.lineName, vehicleDirection: $0.direction) }
            .map(\.coordinate)
        coordinates.append(CLLocationCoordinate2D(latitude: focus.latitude, longitude: focus.longitude))
        let latitudes = coordinates.map(\.latitude)
        let longitudes = coordinates.map(\.longitude)
        guard let minLat = latitudes.min(), let maxLat = latitudes.max(),
              let minLon = longitudes.min(), let maxLon = longitudes.max() else { return nil }
        let center = CLLocationCoordinate2D(latitude: (minLat + maxLat) / 2, longitude: (minLon + maxLon) / 2)
        // Marge autour des points, et un cadre minimal quand tout est concentré près de l'arrêt.
        let span = MKCoordinateSpan(
            latitudeDelta: max((maxLat - minLat) * 1.4, 0.012),
            longitudeDelta: max((maxLon - minLon) * 1.4, 0.012)
        )
        return MKCoordinateRegion(center: center, span: span)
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
