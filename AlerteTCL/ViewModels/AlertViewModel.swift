import Foundation
import Combine
import Shared

@MainActor
final class AlertViewModel: ObservableObject {
    @Published var alerts: [TCLAlert] = [] {
        didSet { sharedAlerts = alerts.map(\.shared) }
    }
    @Published var allLines: [TransportLine] = []
    @Published var error: String?
    /// Coupures du réseau lues dans les alertes (relais `/coupures`) ; la dernière lecture réussie reste.
    @Published private(set) var networkCuts: NetworkCutsFile?
    /// Les alertes sous la forme du module partagé, converties une fois par lecture.
    private(set) var sharedAlerts: [Shared.TCLAlert] = []
    private var isLoading = false
    private var lastUpdate: Date?
    /// Au-delà, en secondes, les alertes se relisent.
    private static let refreshInterval: TimeInterval = 5 * 60

    // Les feuilles de lignes se redessinent à chaque nouvelle position des véhicules ou de la personne :
    // ce qu'elles montrent n'est recalculé que si les données ont changé, ou à la minute.
    private let followedMemo = Memo<[String]>()
    private let myLinesMemo = Memo<[LinesHub.LineState]>()
    private let signsMemo = Memo<[String: NetworkCuts.Sign]>()
    private let upcomingMemo = Memo<[NetworkCuts.UpcomingDay]>()
    private let sectionsMemo = Memo<[LinesHub.LineSection]>()

    let subscriptionService = SubscriptionService.shared
    
    private var cancellables = Set<AnyCancellable>()
    
    init() {
        // Lignes du réseau lues dans l'index des fiches horaires (régénéré chaque nuit), aucune liste
        // embarquée : une renumérotation n'attend pas une mise à jour de l'application.
        allLines = LineRegistry.shared.current.map(TransportLine.init(shared:))
        Task { @MainActor in
            _ = try? await TimetableService.companion.shared.fetchIndex()
            allLines = LineRegistry.shared.current.map(TransportLine.init(shared:))
        }
        
        subscriptionService.objectWillChange
            .sink { [weak self] in
                self?.objectWillChange.send()
            }
            .store(in: &cancellables)
    }
    
    /// Lignes suivies (la cloche), sous leur nom affiché : « Mes lignes » et la capsule de la carte.
    var followedLines: [String] {
        followedMemo.value(for: [subscriptionService.subscriptions, allLines]) {
            LinesHub.shared.followed(subscriptions: subscriptionService.subscriptions, lines: allLines.map(\.shared))
        }
    }

    /// « Mes lignes » : les lignes suivies et ce qui s'y passe.
    func myLines(nowEpoch: Int64) -> [LinesHub.LineState] {
        let followed = followedLines
        return myLinesMemo.value(for: [cutsKey, alerts, followed, nowEpoch / 60]) {
            LinesHub.shared.myLines(file: networkCuts, alerts: sharedAlerts, followed: followed, nowEpoch: nowEpoch)
        }
    }

    /// Le signe de chaque ligne touchée, pour la grille et la recherche.
    func lineSigns(nowEpoch: Int64) -> [String: NetworkCuts.Sign] {
        signsMemo.value(for: [cutsKey, alerts, nowEpoch / 60]) {
            LinesHub.shared.signs(file: networkCuts, alerts: sharedAlerts, nowEpoch: nowEpoch)
        }
    }

    /// Les coupures annoncées pour les jours qui viennent.
    func upcomingDays(nowEpoch: Int64) -> [NetworkCuts.UpcomingDay] {
        let followed = followedLines
        return upcomingMemo.value(for: [cutsKey, followed, nowEpoch / 60]) {
            NetworkCuts.shared.upcomingDays(file: networkCuts, followed: followed, nowEpoch: nowEpoch)
        }
    }

    /// La grille « Toutes les lignes » de l'index des fiches horaires.
    func lineSections(index: TimetableIndex) -> [LinesHub.LineSection] {
        sectionsMemo.value(for: [index.generatedAt]) { LinesHub.shared.sections(index: index) }
    }

    /// Une nouvelle lecture des coupures est un nouvel objet, créé pendant que l'ancien est encore gardé :
    /// son identité suffit à la reconnaître.
    private var cutsKey: ObjectIdentifier? { networkCuts.map(ObjectIdentifier.init) }

    func follow(line: String) {
        subscriptionService.subscribe(to: TransportLine(named: line))
    }

    func unfollow(line: String) {
        subscriptionService.unsubscribe(from: TransportLine(named: line))
    }

    /// Les alertes de l'application qui correspondent à celles retenues par le module partagé, dans leur ordre.
    func alerts(matching chosen: [Shared.TCLAlert]) -> [TCLAlert] {
        let byId = Dictionary(alerts.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        return chosen.compactMap { byId[$0.id] }
    }
    

    func loadAlerts() async {
        guard !isLoading else { return }

        isLoading = true
        defer { isLoading = false }

        // Retry automatique réservé au premier chargement
        let result = await withInitialRetry(attempts: lastUpdate == nil ? 2 : 1) {
            try await TCLAPIService.shared.fetchAlerts()
        }

        // nil = annulation (sheet fermée pendant le pull-to-refresh) : rien à afficher
        guard let result else { return }

        switch result {
        case .success(let fetchedAlerts):
            // Rien de nouveau, le plus souvent : les écrans n'ont pas à se redessiner
            if fetchedAlerts != alerts { alerts = fetchedAlerts }
            if error != nil { error = nil }
            lastUpdate = Date()

            extractLinesFromAlerts(fetchedAlerts)

            // Traiter les nouvelles alertes pour les notifications
            NotificationService.shared.processNewAlerts(fetchedAlerts, subscriptionService: subscriptionService)

            AppLogger.debug("✅ AlertViewModel: \(fetchedAlerts.count) alertes chargées depuis l'API")
        case .failure(let lastError):
            // Toutes les tentatives ont échoué (erreur réseau réelle)
            self.error = lastError.localizedDescription
        }
    }
    
    /// Relit les alertes et les coupures qui ont vieilli, ou que le réseau n'avait pas données : la carte l'appelle chaque minute.
    func refreshOutdated() async {
        if NetworkCutsService.companion.shared.isOutdated { await loadNetworkCuts() }
        if error != nil || lastUpdate.map({ Date().timeIntervalSince($0) >= Self.refreshInterval }) == true { await loadAlerts() }
    }

    /// Relit les coupures (au plus une requête par minute, cache du module partagé). Un échec garde
    /// la lecture précédente : sa fraîcheur est jugée par `NetworkCuts`, qui la retire après 6 heures.
    func loadNetworkCuts() async {
        do {
            let file = try await NetworkCutsService.companion.shared.fetch()
            if file != networkCuts { networkCuts = file }
        } catch {
            AppLogger.debug("⚠️ Coupures non relues : \(error.localizedDescription)")
        }
    }

    private func extractLinesFromAlerts(_ alerts: [TCLAlert]) {
        // Travailler sur une copie locale : toutes les mutations se font hors du
        // @Published, puis on assigne une seule fois → un seul objectWillChange
        // au lieu de N appels append + 1 sort qui déclenchaient N+1 re-renders.
        var newLines = allLines
        var existingIds = Set(newLines.map { $0.id })
        var existingCliKeys = Set(newLines.compactMap { line -> String? in
            guard !line.ligneCli.isEmpty else { return nil }
            return "\(line.mode.rawValue)-\(line.ligneCli)"
        })
        
        for alert in alerts {
            let line = TransportLine(
                ligneCom: alert.ligneCom,
                ligneCli: alert.ligneCli,
                mode: alert.mode
            )
            
            let cliKey = line.ligneCli.isEmpty ? nil : "\(line.mode.rawValue)-\(line.ligneCli)"
            let alreadyExists = existingIds.contains(line.id)
                || (cliKey.map(existingCliKeys.contains) ?? false)
            
            if !alreadyExists {
                newLines.append(line)
                existingIds.insert(line.id)
                if let cliKey = cliKey {
                    existingCliKeys.insert(cliKey)
                }
            }
        }
        
        guard newLines.count > allLines.count else { return }
        newLines.sort { $0.mode.sortOrder < $1.mode.sortOrder }
        allLines = newLines  // Assignation unique → objectWillChange déclenché une seule fois
    }
    
    func isSubscribed(to line: TransportLine) -> Bool {
        subscriptionService.isSubscribed(to: line)
    }
}

/// Garde le dernier résultat d'un calcul et ne le refait que si ce dont il dépend a changé. Utilisé
/// depuis le fil principal seulement, comme `AlertViewModel`.
private final class Memo<Value> {
    private var key: [AnyHashable]?
    private var value: Value?

    func value(for key: [AnyHashable], compute: () -> Value) -> Value {
        if let value, self.key == key { return value }
        let computed = compute()
        self.key = key
        value = computed
        return computed
    }
}
