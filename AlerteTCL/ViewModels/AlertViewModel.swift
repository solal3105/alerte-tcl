import Foundation
import Combine
import Shared

@MainActor
final class AlertViewModel: ObservableObject {
    private(set) var alerts: [TCLAlert] = []
    /// Les mêmes pour le module partagé, avec l'heure où elles ont été lues : sans elle, rien ne dit qu'une ligne circule normalement.
    @Published private(set) var news = TrafficNews(alerts: [], readAtEpoch: nil)
    @Published var error: String?
    /// Coupures du réseau lues dans les alertes (relais `/coupures`) ; la dernière lecture réussie reste.
    @Published private(set) var networkCuts: NetworkCutsFile?
    /// L'index des fiches horaires, d'où viennent les lignes du réseau : celui que le téléphone a gardé, puis celui du réseau.
    @Published private(set) var timetableIndex: TimetableIndex?
    private var isLoading = false
    private var isRefreshing = false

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
        TimetableService.companion.shared.onIndex = { [weak self] index in
            Task { @MainActor in self?.timetableIndex = index }
        }
        Task { _ = try? await TimetableService.companion.shared.fetchIndex() }

        subscriptionService.objectWillChange
            .sink { [weak self] in
                self?.objectWillChange.send()
            }
            .store(in: &cancellables)
    }
    
    /// Lignes suivies (la cloche), sous leur nom affiché : « Mes lignes » et la capsule de la carte.
    var followedLines: [String] {
        followedMemo.value(for: [subscriptionService.subscriptions, timetableIndex?.generatedAt]) {
            LinesHub.shared.followed(subscriptions: subscriptionService.subscriptions, lines: LineRegistry.shared.current)
        }
    }

    /// « Mes lignes » : les lignes suivies et ce qui s'y passe.
    func myLines(nowEpoch: Int64) -> [LinesHub.LineState] {
        let followed = followedLines
        return myLinesMemo.value(for: [cutsKey, newsKey, followed, nowEpoch / 60]) {
            LinesHub.shared.myLines(file: networkCuts, news: news, followed: followed, nowEpoch: nowEpoch)
        }
    }

    /// Le signe de chaque ligne touchée, pour la grille et la recherche.
    func lineSigns(nowEpoch: Int64) -> [String: NetworkCuts.Sign] {
        signsMemo.value(for: [cutsKey, newsKey, nowEpoch / 60]) {
            LinesHub.shared.signs(file: networkCuts, news: news, nowEpoch: nowEpoch)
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

    /// Une nouvelle lecture des coupures ou des alertes est un nouvel objet, créé pendant que l'ancien est encore gardé :
    /// son identité suffit à la reconnaître.
    private var cutsKey: ObjectIdentifier? { networkCuts.map(ObjectIdentifier.init) }
    private var newsKey: ObjectIdentifier { ObjectIdentifier(news) }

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
        let result = await withInitialRetry(attempts: news.readAtEpoch == nil ? 2 : 1) {
            try await TCLAPIService.shared.fetchAlerts()
        }

        // nil = annulation (sheet fermée pendant le pull-to-refresh) : rien à afficher
        guard let result else { return }

        switch result {
        case .success(let fetchedAlerts):
            alerts = fetchedAlerts
            news = TrafficNews(alerts: fetchedAlerts.map(\.shared), readAtEpoch: KotlinLong(value: Self.now))
            if error != nil { error = nil }

            // Traiter les nouvelles alertes pour les notifications
            NotificationService.shared.processNewAlerts(fetchedAlerts, subscriptionService: subscriptionService)

            AppLogger.debug("✅ AlertViewModel: \(fetchedAlerts.count) alertes chargées depuis l'API")
        case .failure(let lastError):
            // Toutes les tentatives ont échoué (erreur réseau réelle)
            self.error = lastError.localizedDescription
        }
    }
    
    /// Relit les alertes et les coupures qui ont vieilli, ou que le réseau n'avait pas données : au retour dans l'application, et chaque
    /// minute tant que la carte est à l'écran. Dit si tout est là.
    func refreshOutdated() async -> Bool {
        guard !isRefreshing else { return false }
        isRefreshing = true
        defer { isRefreshing = false }
        async let cuts: () = refreshOutdatedCuts()
        if areAlertsMissing { await loadAlerts() }
        await cuts
        return !areAlertsMissing && !NetworkCutsService.companion.shared.isOutdated
    }

    private var areAlertsMissing: Bool { error != nil || news.isOutdated(nowEpoch: Self.now) }

    private func refreshOutdatedCuts() async {
        if NetworkCutsService.companion.shared.isOutdated { await loadNetworkCuts() }
    }

    private static var now: Int64 { Int64(Date().timeIntervalSince1970) }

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
