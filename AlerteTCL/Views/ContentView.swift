import SwiftUI
import Shared

struct ContentView: View {
    /// Gardé sans être observé : une lecture des alertes ne redessine pas les onglets, seulement les vues qui les montrent.
    let alerts: AlertViewModel
    @State private var selectedTab = 0
    /// Lien profond reçu par l'application (widgets, notifications) ; routé vers l'onglet concerné puis effacé.
    @Binding var deepLink: WidgetLink?
    /// L'accueil est encore posé dessus.
    let isCovered: Bool
    @State private var stopLink: Int?
    @State private var linesLink: LinesLink?
    @State private var velovLink: WidgetLink?
    @State private var cityLink: WidgetLink?
    @State private var showWidgets = false
    @ObservedObject private var newBadges = NewBadgesViewModel.shared
    @Environment(\.scenePhase) private var scenePhase
    
    var body: some View {
        TabView(selection: $selectedTab) {
            LiveMapView(stopLink: $stopLink, linesLink: $linesLink, isCovered: isCovered)
                .tabItem {
                    Label("Transport", systemImage: "tram.fill")
                }
                .tag(0)

            VelovMapView(link: $velovLink)
                .tabItem {
                    Label("Vélo'v", systemImage: "bicycle")
                }
                // Le mot en entier : la barre d'onglets l'écrit dans une pastille qui s'élargit.
                .badge(newBadges.showsVelovForecast ? Text(NewBadges.shared.LABEL) : nil)
                .tag(1)

            CityView(link: $cityLink)
                .tabItem {
                    Label("Autour de moi", systemImage: "mappin.and.ellipse")
                }
                .tag(2)

            AboutView(showWidgets: $showWidgets)
                .tabItem {
                    Label("Info", systemImage: "info.circle.fill")
                }
                .tag(3)
        }
        .tint(Color.appAccent)
        .tabViewStyle(.automatic)
        .onAppear {
            #if DEBUG
            // Mode démo : « velov… » ouvre l'onglet Vélo'v, « ville » « Autour de moi », « info » l'onglet Info.
            if let demo = DemoShowcase.current {
                if demo.hasPrefix("velov") { selectedTab = 1 }
                if demo == "ville" { selectedTab = 2 }
                if demo == "info" { selectedTab = 3 }
            }
            #endif
            route(deepLink)
        }
        .onChange(of: deepLink) { _, link in route(link) }
        .onChange(of: scenePhase) { _, phase in
            switch phase {
            case .active:
                NotificationService.shared.clearBadge()
                LocationService.shared.startUpdatingLocation()
                // Retour au premier plan : recharger les alertes immédiatement
                // (les véhicules sont relancés par LiveMapView, les parkings par leur ViewModel).
                Task { await alerts.loadAlerts() }
                Task { await newBadges.refresh() }
            case .background:
                // Le GPS tourne en continu dès l'autorisation accordée : le couper
                // en arrière-plan évite de vider la batterie pour rien.
                LocationService.shared.stopUpdatingLocation()
            default:
                break
            }
        }
        .onReceive(
            NotificationCenter.default.publisher(for: NSNotification.Name("OpenAlertDetail"))
                .receive(on: RunLoop.main)
        ) { notification in
            // Une notification d'alerte ouvre la page de sa ligne.
            selectedTab = 0
            let info = notification.userInfo
            let line = [info?["lineCli"], info?["lineId"]].compactMap { $0 as? String }.first { !$0.isEmpty }
            linesLink = line.map(LinesLink.line) ?? .hub
        }
    }

    /// Chaque lien ouvre son onglet et laisse la vue concernée finir le travail quand ses données sont là.
    private func route(_ link: WidgetLink?) {
        guard let link else { return }
        switch link {
        case .stop(let id):
            selectedTab = 0
            stopLink = id
        case .traffic:
            selectedTab = 0
            linesLink = .hub
        case .velov:
            selectedTab = 1
            velovLink = link
        case .parking, .works:
            selectedTab = 2
            cityLink = link
        case .widgets:
            selectedTab = 3
            showWidgets = true
        }
        deepLink = nil
    }
}

#Preview {
    let alerts = AlertViewModel()
    ContentView(alerts: alerts, deepLink: .constant(nil), isCovered: false)
        .environmentObject(alerts)
}
