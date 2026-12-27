import SwiftUI
import MapKit
import Shared

/// Les modèles de la carte, tenus par son écran sans qu'il en suive les changements : seules les vues qui les montrent se redessinent à
/// chaque position reçue, jamais les feuilles ouvertes.
@MainActor
private final class LiveMapModels: ObservableObject {
    let vehicles = LiveVehiclesViewModel()
    let stops = TransitStopViewModel()
}

struct LiveMapView: View {
    /// Lien vers un arrêt (widget) : sa fiche s'ouvre dès que les arrêts sont chargés.
    @Binding var stopLink: Int?
    /// Lien vers « Lignes et horaires » (widget Trafic) ou vers la page d'une ligne (notification).
    @Binding var linesLink: LinesLink?
    /// L'accueil est encore posé sur la carte.
    let isCovered: Bool
    @StateObject private var models = LiveMapModels()
    @EnvironmentObject var alertViewModel: AlertViewModel
    @Environment(\.scenePhase) private var scenePhase
    
    @State private var selectedVehicle: Vehicle?
    @State private var selectedMergedStop: MergedStop?
    @State private var showFilters = false
    /// Feuille « Lignes et horaires », ouverte par la capsule en bas à gauche, et ses pages empilées.
    @State private var showLines = false
    @State private var linesPath: [LinesRoute] = []
    @State private var linesDetent: PresentationDetent = .medium
    /// Arrêt trouvé par la recherche de cette feuille : sa fiche s'ouvre une fois la feuille fermée.
    @State private var foundStop: MergedStop?
    @State private var showDataSourceErrors = false
    @State private var hasStartedLoading = false
    /// Vrai pendant que l'onglet Transport est affiché : caché, il n'anime plus les véhicules et n'en
    /// redemande plus les positions.
    @State private var isShown = false
    @State private var move = MapMove.city(span: 0.15)
    @State private var isSatellite = false
    /// Instant de lecture des coupures du réseau (secondes), avancé chaque minute : un pointillé du soir
    /// devient coupé à l'heure dite sans attendre une nouvelle lecture.
    @State private var cutsNow = Int64(Date().timeIntervalSince1970)
    /// Coupure annoncée montrée sur la carte « comme elle sera », jusqu'à « Revenir au direct ».
    @State private var cutPreview: NetworkCut?
    /// Page d'une ligne coupée touchée sur la carte.
    @State private var cutLine: CutLineSelection?
    /// Pages ouvertes depuis la page de cette ligne (ses arrêts).
    @State private var cutPath: [LinesRoute] = []
    
    private var viewModel: LiveVehiclesViewModel { models.vehicles }
    private var stopsViewModel: TransitStopViewModel { models.stops }

    /// En mode démo la fiche arrêt s'ouvre en pleine hauteur pour montrer les passages.
    private var stopSheetDetents: Set<PresentationDetent> {
        #if DEBUG
        if DemoShowcase.isActive { return [.large] }
        #endif
        return [.medium, .large]
    }

    var body: some View {
        ZStack {
            LiveMapRepresentable(
                viewModel: viewModel,
                stopsViewModel: stopsViewModel,
                move: move,
                onVehicleTap: { vehicle in withAnimation { focusOnVehicle(vehicle) } },
                selectedMergedStop: $selectedMergedStop,
                isSatellite: $isSatellite,
                networkCuts: alertViewModel.networkCuts,
                cutsNow: cutsNow,
                cutPreview: cutPreview,
                onCutLineTap: { line in
                    cutPath = []
                    cutLine = CutLineSelection(line: line)
                },
                isShown: isShown && scenePhase != .background
            )
            .ignoresSafeArea()
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            MapBottomFade()

            LiveMapOverlay(
                viewModel: viewModel, cutPreview: $cutPreview, cutsNow: cutsNow, isStopOpen: selectedMergedStop != nil,
                onVehicle: { selectedVehicle = $0 }, onFilters: { showFilters = true }, onErrors: { showDataSourceErrors = true },
                onLines: { openLines(.hub) }, onLocate: { move = .to($0) }
            )
        }
        .sheet(item: $selectedVehicle) { vehicle in
            VehicleSheet(vehicle: vehicle, liveViewModel: viewModel)
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
        .sheet(item: $selectedMergedStop) { mergedStop in
            StopSheet(
                stop: mergedStop, liveVM: viewModel, networkCuts: alertViewModel.networkCuts, followedLines: alertViewModel.followedLines,
                onFocus: focusOnStop, onLocateVehicle: { vehicle in focusOnApproach(vehicle: vehicle, stop: mergedStop) }
            )
            .liveVehicles(from: viewModel)
            .presentationDetents(stopSheetDetents)
            .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showFilters) {
            FilterSheet(viewModel: viewModel, isSatellite: $isSatellite)
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showLines, onDismiss: openFoundStop) {
            LinesStack(path: $linesPath) {
                LinesHubView(stopsViewModel: stopsViewModel, onStop: openStopFromSearch, detent: $linesDetent)
            }
            .linesSheet(alertViewModel: alertViewModel, viewModel: viewModel, showCut: showCutPreview)
            .presentationDetents([.medium, .large], selection: $linesDetent)
        }
        .onChange(of: linesPath) { _, path in if !path.isEmpty { linesDetent = .large } }
        .sheet(item: $cutLine) { selection in
            LinesStack(path: $cutPath) { LinePage(line: selection.line) }
                .linesSheet(alertViewModel: alertViewModel, viewModel: viewModel, showCut: showCutPreview)
                .presentationDetents([.medium, .large])
        }
        .task {
            // Chaque minute tant que la carte est à l'écran, plus souvent tant que tout n'est pas venu
            while !Task.isCancelled {
                await NetworkConfiguration.untilAnswered {
                    cutsNow = Int64(Date().timeIntervalSince1970)
                    return await alertViewModel.refreshOutdated()
                }
                await NetworkConfiguration.pause(milliseconds: 60_000)
            }
        }
        .sheet(isPresented: $showDataSourceErrors) {
            DataSourceErrorsSheet(
                viewModel: viewModel,
                alertViewModel: alertViewModel
            )
            .presentationDetents([.medium])
            .presentationDragIndicator(.visible)
        }
        // Un autre onglet affiché : plus d'animation ni de positions demandées pour une carte cachée.
        .onDisappear {
            isShown = false
            viewModel.stopLiveStream()
        }
        .onAppear {
            isShown = true
            #if DEBUG
            // Mode démo : cadrer la scène simulée, assez près pour les étiquettes, et ouvrir la fiche du cas demandé.
            if DemoShowcase.isActive {
                move = .to(DemoShowcase.center, span: 0.0023, isAnimated: false)
                Task { @MainActor in
                    try? await Task.sleep(nanoseconds: 4_000_000_000)
                    if let vehicle = DemoShowcase.touchedVehicle() {
                        focusOnVehicle(vehicle)
                        if DemoShowcase.current?.hasPrefix("fiche") == true { selectedVehicle = vehicle }
                    }
                    switch DemoShowcase.current {
                    case "arret", "horaires-arret", "horaires-course": selectedMergedStop = MergedStop(Shared.DemoShowcase.shared.mergedStop())
                    case "bus-arret":              focusOnStop(Shared.DemoShowcase.shared.stopLineFocus())
                    case "alertes", "horaires": openLines(.hub)
                    case "alertes-ligne", "alertes-options", "horaires-ligne": openLines(.line(DemoShowcase.line))
                    case "horaires-arrets":
                        openLines(.line(DemoShowcase.line))
                        if let direction = try? await TimetableService.companion.shared.fetchIndex().line(name: DemoShowcase.line)?.directions.first {
                            try? await Task.sleep(nanoseconds: DemoShowcase.pushDelayNanoseconds)
                            linesPath.append(.stops(line: DemoShowcase.line, direction: direction))
                        }
                    case "erreur401":              showDataSourceErrors = true
                    case "filtres":                showFilters = true
                    default: break
                    }
                }
            }
            #endif
            viewModel.startLiveStream()
            startBackgroundLoadingIfNeeded()
        }
        .onReceive(stopsViewModel.$mergedStops) { stops in resolvePendingStop(in: stops) }
        .onChange(of: stopLink) { _, _ in resolvePendingStop(in: stopsViewModel.mergedStops) }
        .onChange(of: linesLink) { _, link in
            guard let link else { return }
            linesLink = nil
            openLines(link)
        }
        .closesSheets(closeSheets)
        // Le flux est aussi arrêté en arrière-plan (ci-dessous). Au retour, il ne repart que si l'onglet est affiché.
        .onChange(of: scenePhase) { oldPhase, newPhase in
            if newPhase == .background {
                viewModel.stopLiveStream()
            } else if oldPhase == .background, isShown {
                viewModel.startLiveStream()
            }
        }
        // Sous l'accueil, elle se cadre d'un coup : elle doit être en place quand il la découvre
        .opensOnUser(move: $move, glides: !isCovered)
    }
    
    /// Ouvre la fiche de l'arrêt demandé par un lien (ou par `-ouvrir-arret` en débogage) dès que les arrêts sont là.
    private func resolvePendingStop(in stops: [MergedStop]) {
        var wanted = stopLink
        #if DEBUG
        if wanted == nil, selectedMergedStop == nil { wanted = DemoShowcase.stopToOpen }
        #endif
        guard let id = wanted, let stop = stops.first(where: { $0.hasQuay(id) }) else { return }
        stopLink = nil
        show(stop)
        selectedMergedStop = stop
    }

    /// Ferme tout ce que la carte a ouvert, sauf la fiche de l'arrêt que demande ce lien.
    private func closeSheets(for link: WidgetLink) {
        if case .stop(let id) = link, selectedMergedStop?.hasQuay(id) == true { return }
        selectedVehicle = nil
        selectedMergedStop = nil
        showFilters = false
        foundStop = nil
        showLines = false
        cutLine = nil
        showDataSourceErrors = false
    }

    /// Met la carte sur un arrêt ouvert par un lien ou par la recherche, assez près pour distinguer ses quais. D'un coup : une feuille la
    /// cache ou s'ouvre dessus, et glisser depuis l'autre bout de la ville la retarderait.
    private func show(_ stop: MergedStop) {
        move = .to(stop.coordinate, span: 0.006, isAnimated: false)
    }

    // MARK: - Filtre « bus de cet arrêt »

    /// Toucher un véhicule : la carte ne montre plus que sa ligne, et le bandeau décrit le véhicule.
    private func focusOnVehicle(_ vehicle: Vehicle) {
        viewModel.focusOnStop(StopLineFocus.companion.forVehicle(vehicle: vehicle.shared))
    }

    /// Applique le filtre choisi dans la fiche d'un arrêt, referme la fiche et cadre la carte
    /// sur l'arrêt et les véhicules concernés.
    private func focusOnStop(_ focus: StopLineFocus) {
        selectedMergedStop = nil
        viewModel.focusOnStop(focus)
        frame(viewModel.stopFocusPlaces, least: 0.012)
    }

    /// Glisse jusqu'à voir tous ces lieux, sans s'approcher à moins de `least` degrés.
    private func frame(_ places: [CLLocationCoordinate2D], least: Double) {
        if let goal = MapMove.enclosing(places, least: least) { move = goal }
    }

    /// « Où est mon bus » : referme la fiche de l'arrêt, isole le véhicule et cadre la carte sur lui et l'arrêt.
    private func focusOnApproach(vehicle: Vehicle, stop: MergedStop) {
        selectedMergedStop = nil
        focusOnVehicle(vehicle)
        frame([vehicle.coordinate, stop.coordinate], least: 0.008)
    }

    // MARK: - Lignes et horaires

    /// Ouvre « Lignes et horaires », à son début ou sur la page d'une ligne.
    private func openLines(_ link: LinesLink) {
        switch link {
        case .hub:
            linesPath = []
            linesDetent = .medium
        case .line(let line):
            linesPath = [.line(line)]
            linesDetent = .large
        }
        showLines = true
    }

    /// Un arrêt trouvé par la recherche : la feuille se ferme, la carte le cadre et sa fiche s'ouvre.
    private func openStopFromSearch(_ found: LinesHub.SearchStop) {
        let stop = MergedStop(found.place)
        foundStop = stop
        show(stop)
        showLines = false
    }

    /// La fiche attend que la feuille et son clavier aient vraiment disparu : ouverte pendant qu'ils se ferment, iOS arrêtait
    /// parfois l'application.
    private func openFoundStop() {
        guard let foundStop else { return }
        selectedMergedStop = foundStop
        self.foundStop = nil
    }

    // MARK: - Aperçu d'une coupure annoncée

    /// « Voir sur la carte » d'une coupure annoncée : les feuilles se ferment, la carte cadre le tronçon,
    /// sans les véhicules, jusqu'à « Revenir au direct ».
    private func showCutPreview(_ cut: NetworkCut) {
        showLines = false
        cutLine = nil
        selectedMergedStop = nil
        withAnimation { cutPreview = cut }
        frame(cut.traces.flatMap(\.points).map(\.clCoordinate), least: 0.01)
    }

    // MARK: - Background Data Loading

    /// Charge une seule fois, la carte affichée, ce qui n'est pas en direct.
    private func startBackgroundLoadingIfNeeded() {
        guard !hasStartedLoading else { return }
        hasStartedLoading = true

        // Ce qui est gardé sur le téléphone : la carte se remplit sans attendre le réseau
        Task { await loadInBackground("Lignes de métro et de tram") { await viewModel.loadTransitLines() } }
        Task { await loadInBackground("Arrêts") { await stopsViewModel.loadTransitStops() } }

        // Le reste après les premiers véhicules, pour ne pas encombrer le réseau au lancement
        Task {
            await loadInBackground("Véhicules") { await viewModel.loadVehicles() }
            async let bus: () = loadInBackground("Lignes de bus") { await viewModel.loadBusLines() }
            async let palette: () = loadInBackground("Couleurs des lignes") { await viewModel.loadLinePalette() }
            _ = await (bus, palette)
        }
    }

    /// Charge une donnée en background avec logging
    @MainActor
    private func loadInBackground(_ name: String, action: () async -> Void) async {
        let start = Date()
        AppLogger.debug("📡 [\(name)] Début chargement...")
        await action()
        let duration = Date().timeIntervalSince(start)
        AppLogger.debug("📡 [\(name)] Terminé en \(String(format: "%.1f", duration))s")
    }
}

/// Filtres de la carte : la carte elle-même (satellite, tracés), les véhicules affichés, les lignes.
struct FilterSheet: View {
    @ObservedObject var viewModel: LiveVehiclesViewModel
    @Binding var isSatellite: Bool
    @ObservedObject private var favoritesService = FavoriteLinesService.shared
    @Environment(\.dismiss) private var dismiss
    @State private var searchText = ""
    @State private var showAllLines = false

    private var presentTypes: [VehicleType] {
        VehicleType.allCases
            .filter { type in viewModel.vehicles.contains { $0.vehicleType == type } }
            .sorted { $0.sortOrder < $1.sortOrder }
    }
    
    var body: some View {
        NavigationStack {
            List {
                if let focus = viewModel.stopFocus {
                    Section("Bus d'un arrêt") {
                        Button {
                            viewModel.clearStopFocus()
                        } label: {
                            HStack(spacing: 10) {
                                LineBadge(line: focus.line)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("Vers \(focus.destination)")
                                        .foregroundStyle(.primary)
                                        .lineLimit(1)
                                    Text("Seuls ces véhicules sont affichés. Touchez pour tout réafficher.")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }

                Section("Carte") {
                    Toggle(isOn: $isSatellite) { filterLabel("Vue satellite", systemImage: "globe.europe.africa.fill") }
                    Toggle(isOn: $viewModel.showBusTraces) { filterLabel("Tracés des bus", systemImage: "bus.fill") }
                    Toggle(isOn: $viewModel.showTramTraces) { filterLabel("Tracés des trams", systemImage: "tram.fill") }
                    Toggle(isOn: $viewModel.showMetroTraces) { filterLabel("Tracés du métro et du funiculaire", systemImage: "tram.fill.tunnel") }
                }

                if !presentTypes.isEmpty {
                    Section("Véhicules affichés") {
                        ForEach(presentTypes, id: \.self) { type in
                            let count = viewModel.vehicles.filter { $0.vehicleType == type }.count
                            Toggle(isOn: Binding(
                                get: { viewModel.selectedVehicleType == nil || viewModel.selectedVehicleType == type },
                                set: { on in
                                    withAnimation {
                                        if on {
                                            // Réafficher un type revient à ne plus en isoler aucun.
                                            viewModel.selectedVehicleType = nil
                                        } else if presentTypes.count > 1 {
                                            // Masquer un type : on isole les autres si possible, sinon le seul autre type.
                                            viewModel.selectedVehicleType = presentTypes.first { $0 != type }
                                            viewModel.selectedLine = nil
                                        }
                                    }
                                }
                            )) {
                                HStack(spacing: 12) {
                                    VehicleIllustration(model: type.model, place: .filter)
                                    Text(type.model.displayName)
                                    Spacer()
                                    Text("\(count)")
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
                
                if !viewModel.availableLines.isEmpty {
                    let sortedLines = viewModel.getSortedLinesWithFavorites(searchText: searchText)

                    Section("Lignes") {
                        HStack {
                            Image(systemName: "magnifyingglass")
                                .foregroundStyle(.secondary)
                            TextField("Rechercher une ligne", text: $searchText)
                                .textFieldStyle(.plain)
                        }
                    }
                    
                    if !sortedLines.favorites.isEmpty {
                        Section("Favoris") {
                            ForEach(sortedLines.favorites, id: \.self) { line in
                                lineRow(line: line)
                            }
                        }
                    }
                    
                    if !sortedLines.others.isEmpty {
                        Section("Toutes les lignes") {
                            let shown = (!showAllLines && sortedLines.others.count > 10) ? Array(sortedLines.others.prefix(10)) : sortedLines.others
                            ForEach(shown, id: \.self) { line in
                                lineRow(line: line)
                            }
                            if !showAllLines && sortedLines.others.count > 10 {
                                Button {
                                    withAnimation { showAllLines = true }
                                } label: {
                                    Text("Afficher toutes les lignes (\(sortedLines.others.count))")
                                        .foregroundStyle(Color.appAccent)
                                        .frame(maxWidth: .infinity)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Filtres")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                if viewModel.hasActiveFilters {
                    ToolbarItem(placement: .topBarLeading) {
                        Button("Tout réafficher") {
                            viewModel.clearFilters()
                            searchText = ""
                            showAllLines = false
                        }
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Terminé") {
                        dismiss()
                    }
                    .fontWeight(.semibold)
                }
            }
        }
    }
    
    /// Libellé d'une ligne de filtre : pictogramme sur carré teinté, comme les types de véhicule.
    private func filterLabel(_ title: String, systemImage: String) -> some View {
        HStack(spacing: 12) {
            Image(systemName: systemImage)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(Color.appAccent)
                .frame(width: 30, height: 30)
                .background(Color.appAccent.opacity(0.14), in: RoundedRectangle(cornerRadius: 8))
            Text(title)
        }
    }

    @ViewBuilder
    private func lineRow(line: String) -> some View {
        let isSelected = viewModel.selectedLines.contains(line)
        
        Button {
            viewModel.toggleLineSelection(line)
        } label: {
            HStack(spacing: 12) {
                Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                    .foregroundStyle(isSelected ? Color.appAccent : Color.appNeutral)
                    .frame(width: 24)
                
                // La couleur officielle de la ligne, la même que sur la carte.
                LineBadge(line: line, size: 12)
                
                Text(line)
                    .foregroundStyle(.primary)
                
                Spacer()
                
                Button {
                    favoritesService.toggleFavorite(line)
                } label: {
                    let isFavorite = favoritesService.isFavorite(line)
                    Image(systemName: isFavorite ? "star.fill" : "star")
                        .foregroundStyle(isFavorite ? Color.appFavorite : Color.appNeutral)
                        .font(.system(size: 16))
                }
                .buttonStyle(.plain)
            }
        }
    }
}

#Preview {
    LiveMapView(stopLink: .constant(nil), linesLink: .constant(nil), isCovered: false)
}
