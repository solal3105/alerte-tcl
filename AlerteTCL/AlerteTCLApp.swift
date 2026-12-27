import SwiftUI
import BackgroundTasks
import Shared

private let alertRefreshIdentifier = "com.alertetcl.alert-refresh"

private func handleAlertRefresh(task: BGAppRefreshTask) {
    scheduleAlertRefresh()
    let work = Task {
        let alerts = try? await TCLAPIService.shared.fetchAlerts()
        if let alerts {
            await NotificationService.shared.processNewAlerts(
                alerts, subscriptionService: SubscriptionService.shared
            )
        }
    }
    task.expirationHandler = { work.cancel() }
    Task { await work.value; task.setTaskCompleted(success: !work.isCancelled) }
}

private func scheduleAlertRefresh() {
    let request = BGAppRefreshTaskRequest(identifier: alertRefreshIdentifier)
    request.earliestBeginDate = Date(timeIntervalSinceNow: 15 * 60)
    try? BGTaskScheduler.shared.submit(request)
}

@main
struct AlerteTCLApp: App {
    @StateObject private var viewModel = AlertViewModel()
    @ObservedObject private var notifications = NotificationService.shared
    /// Révision de l'accueil déjà vue (`Intro`, module partagé) : il reparaît après une mise à jour du contenu.
    private static let introSeenKey = "intro.seenRevision"
    /// Les écrans de l'accueil, à montrer avant la carte ; aucun s'il a déjà été vu.
    @State private var introSteps: [IntroStep]
    /// La carte se charge à la fin de l'accueil, pour être prête quand il la découvre.
    @State private var isAppReady: Bool
    /// Lien reçu d'un widget ou d'une notification ; ContentView le route vers le bon onglet.
    @State private var deepLink: WidgetLink?
    @Environment(\.scenePhase) private var scenePhase

    init() {
        SharedMemory.shared.cleanWithoutWaiting()
        NotificationService.shared.listen()
        let steps = Intro.shared.steps(
            seenRevision: Int32(UserDefaults.standard.integer(forKey: Self.introSeenKey)),
            asksPosition: LocationService.shared.authorizationStatus == .notDetermined
        )
        _introSteps = State(initialValue: steps)
        _isAppReady = State(initialValue: steps.isEmpty)
        IosBundleSetup.shared.install()
        // Couleurs officielles des lignes : rechargées avant tout accès réseau, puis
        // conservées dans le conteneur partagé à chaque mise à jour de l'index des fiches horaires.
        LinePalette.shared.restore(encoded: AppGroup.paletteStorage.string(forKey: AppGroup.linePaletteKey))
        LinePalette.shared.onChange = { encoded in
            AppGroup.paletteStorage.set(encoded, forKey: AppGroup.linePaletteKey)
            // Avant tout redessin : la carte et les badges relisent leurs couleurs dans la nouvelle palette.
            LineColorHelper.forgetColors()
            Task { @MainActor in LinePaletteObserver.shared.paletteDidChange() }
        }
        // Les widgets ne lient pas le module Kotlin : leurs couleurs et les lignes suivies leur sont publiées.
        Task { @MainActor in
            WidgetBridge.shared.publishTheme()
            WidgetBridge.shared.publishSubscriptions(SubscriptionService.shared.subscribedLineIds)
        }
        BGTaskScheduler.shared.register(
            forTaskWithIdentifier: alertRefreshIdentifier,
            using: nil
        ) { task in
            guard let refreshTask = task as? BGAppRefreshTask else {
                task.setTaskCompleted(success: false)
                return
            }
            handleAlertRefresh(task: refreshTask)
        }
        configureAppearance()
    }
    
    var body: some Scene {
        WindowGroup {
            screens
                .task {
                    #if DEBUG
                    if WidgetBoardRender.isRequested { await WidgetBoardRender.renderAll() }
                    #endif
                }
                .onAppear {
                    #if DEBUG
                    // Mode démo (-demo parking) : ouvrir la fiche du P+R St-Genis
                    // (parc sans disponibilité temps réel) via le deep link parking.
                    if DemoShowcase.current == "parking" {
                        DispatchQueue.main.asyncAfter(deadline: .now() + 5) {
                            deepLink = .parking("parc-relais-HLS")
                        }
                    }
                    #endif
                }
                .environmentObject(viewModel)
                .onOpenURL { url in
                    handleDeepLink(url)
                }
                .onChange(of: notifications.touchedLink, initial: true) { _, link in
                    guard let link else { return }
                    deepLink = link
                    notifications.forgetTouchedLink()
                }
                .onChange(of: scenePhase) { _, phase in
                    if phase == .active { scheduleAlertRefresh() }
                    // L'écran d'accueil arrive : les widgets repartent des données du moment, et d'une nouvelle version de l'application.
                    // Au lancement, personne ne les voit, et ils le ralentiraient.
                    if phase == .background { WidgetBridge.shared.reload(WidgetKind.allCases) }
                }
        }
    }

    /// La carte et ses onglets, et l'accueil posé dessus tant qu'il n'a pas été vu. Un lien reçu attend qu'il soit fini.
    private var screens: some View {
        ZStack {
            if isAppReady {
                ContentView(alerts: viewModel, deepLink: introSteps.isEmpty ? $deepLink : .constant(nil), isCovered: !introSteps.isEmpty)
                    // Le modèle de prévision pèse plusieurs Mo : lui aussi attend la fin de l'accueil
                    .task { await NewBadgesViewModel.shared.start() }
                    .accessibilityHidden(!introSteps.isEmpty)
            }
            if !introSteps.isEmpty {
                IntroView(steps: introSteps, onLastStep: { isAppReady = true }) {
                    UserDefaults.standard.set(Int(Intro.shared.REVISION), forKey: Self.introSeenKey)
                    introSteps = []
                }
            }
        }
    }

    private func handleDeepLink(_ url: URL) {
        guard let link = WidgetLink(url: url) else {
            AppLogger.error("Lien profond rejeté : \(url.absoluteString)", category: .app)
            return
        }
        deepLink = link
    }
    
    private func configureAppearance() {
        // Dès iOS 26, les barres sont en verre (Liquid Glass) par défaut : toute apparence forcée
        // ici les ramènerait au style opaque d'avant. On ne règle que les versions précédentes.
        if #available(iOS 26, *) { return }
        let navAppearance = UINavigationBarAppearance()
        navAppearance.configureWithOpaqueBackground()
        navAppearance.backgroundColor = UIColor.systemBackground
        navAppearance.titleTextAttributes = [.foregroundColor: UIColor.label]
        navAppearance.largeTitleTextAttributes = [.foregroundColor: UIColor.label]
        UINavigationBar.appearance().standardAppearance = navAppearance
        UINavigationBar.appearance().scrollEdgeAppearance = navAppearance

        // Sans configuration explicite, iOS 15+ bascule en mode transparent
        // quand du contenu passe derrière la tab bar (.ignoresSafeArea sur la carte).
        // Ça supprime le glassmorphisme ET peut casser les zones de tap des onglets.
        let tabAppearance = UITabBarAppearance()
        tabAppearance.configureWithDefaultBackground() // force le fond flouté système
        UITabBar.appearance().standardAppearance = tabAppearance
        UITabBar.appearance().scrollEdgeAppearance = tabAppearance
    }
}
