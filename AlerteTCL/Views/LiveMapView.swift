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
            VehicleDetailSheet(vehicle: vehicle, liveViewModel: viewModel)
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
        .sheet(item: $selectedMergedStop) { mergedStop in
            MergedStopDetailSheet(
                mergedStop: mergedStop, liveVM: viewModel, networkCuts: alertViewModel.networkCuts, onFocus: focusOnStop,
                onLocateVehicle: { vehicle in focusOnApproach(vehicle: vehicle, stop: mergedStop) }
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

// URL est Identifiable via absoluteString pour .sheet(item:)
extension URL: @retroactive Identifiable {
    public var id: String { absoluteString }
}

// MARK: - Visionneuse photo plein écran

private struct PhotoFullscreenSheet: View {
    let url: URL
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            GeometryReader { geo in
                AsyncImage(url: url) { phase in
                    switch phase {
                    case .success(let image):
                        image
                            .resizable()
                            .aspectRatio(contentMode: .fit)
                            .frame(width: geo.size.width, height: geo.size.height)
                    case .failure:
                        ContentUnavailableView("Photo indisponible", systemImage: "photo.slash")
                    default:
                        ProgressView()
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                    }
                }
            }
            .background(Color.black)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") { dismiss() }
                        .fontWeight(.medium)
                }
            }
        }
    }
}

struct VehicleDetailSheet: View {
    /// Tel que la dernière position reçue le donne ; s'il quitte la carte, sa fiche garde la dernière connue.
    @State private var vehicle: Vehicle
    private let liveViewModel: LiveVehiclesViewModel
    @Environment(\.dismiss) private var dismiss
    @State private var vehicleModel: String?
    @State private var vehiclePhotos: [URL] = []
    @State private var selectedPhoto: URL?

    init(vehicle: Vehicle, liveViewModel: LiveVehiclesViewModel) {
        _vehicle = State(initialValue: vehicle)
        self.liveViewModel = liveViewModel
    }

    /// Couleur officielle de la ligne du véhicule : toute la fiche s'y accorde.
    private var accentColor: Color { LineColorHelper.backgroundColor(for: vehicle.lineName) }
    private var accentTextColor: Color { LineColorHelper.textColor(for: vehicle.lineName) }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 0) {
                    headerSection
                    if let stop = vehicle.knownStop, let name = stop.stopName {
                        knownStopSection(title: stop.title, name: name)
                    }
                    fleetInfoSection
                    footerSection
                }
                .padding(.bottom, 32)
            }
            .background(Color(.systemGroupedBackground))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") { dismiss() }
                        .fontWeight(.medium)
                }
            }
            .task {
                for await vehicles in liveViewModel.$vehicles.values {
                    if let latest = vehicles.first(where: { $0.id == vehicle.id }) { vehicle = latest }
                }
            }
            .task {
                guard let fleet = vehicle.fleetNumber else { return }
                vehicleModel = await BusTrackerService.shared.fetchVehicleModel(fleetNumber: fleet)
                if let model = vehicleModel {
                    vehiclePhotos = await WikimediaService.shared.fetchPhotos(for: model)
                }
            }
            .sheet(item: $selectedPhoto) { url in
                PhotoFullscreenSheet(url: url)
            }
        }
    }

    // MARK: Header

    private var headerSection: some View {
        VStack(spacing: 0) {
            LiveVehicleView(model: vehicle.model, line: vehicle.lineName, destination: vehicle.destination)
                .padding(.bottom, 10)

            HStack(spacing: 16) {
                // Badge ligne
                ZStack {
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .fill(accentColor)
                        .frame(width: 64, height: 64)
                    VStack(spacing: 2) {
                        Image(systemName: vehicle.vehicleType.icon)
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(accentTextColor)
                        Text(vehicle.lineName)
                            .lineBadgeFont(size: 13, weight: .bold)
                            .foregroundStyle(accentTextColor)
                            .padding(.horizontal, 4)
                    }
                    .frame(width: 64, height: 64)
                }
                .shadow(color: accentColor.opacity(0.35), radius: 8, x: 0, y: 4)

                VStack(alignment: .leading, spacing: 5) {
                    Text(vehicle.model.displayName)
                        .font(.caption)
                        .fontWeight(.semibold)
                        .foregroundStyle(.secondary)
                        .textCase(.uppercase)
                        .tracking(0.5)

                    if let dest = vehicle.destination {
                        HStack(spacing: 5) {
                            Image(systemName: "arrow.right")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.secondary)
                            Text(dest)
                                .font(.headline)
                                .fontWeight(.semibold)
                                .foregroundStyle(.primary)
                                .lineLimit(2)
                        }
                    } else {
                        Text("Ligne \(vehicle.lineName)")
                            .font(.headline)
                            .fontWeight(.semibold)
                    }

                    delayPill
                }

                Spacer()
            }
            .padding(.horizontal, 20)
            .padding(.top, 20)
            .padding(.bottom, 12)

            freshnessRow
                .padding(.horizontal, 20)
                .padding(.bottom, 16)
        }
        // Un fond, pas un découpage : les perches d'un trolleybus dépassent de la carte.
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .padding(.horizontal, 16)
        .padding(.top, 16)
    }

    @ViewBuilder
    private var fleetInfoSection: some View {
        if let fleet = vehicle.fleetNumber {
            VStack(alignment: .leading, spacing: 0) {
                HStack(alignment: .firstTextBaseline) {
                    Text("Véhicule")
                        .font(.footnote)
                        .fontWeight(.semibold)
                        .foregroundStyle(.secondary)
                        .textCase(.uppercase)
                        .tracking(0.4)
                    Spacer()
                }
                .padding(.horizontal, 20)
                .padding(.top, 24)
                .padding(.bottom, 12)

                VStack(alignment: .leading, spacing: 0) {
                    HStack(spacing: 14) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .fill(accentColor.opacity(0.12))
                                .frame(width: 40, height: 40)
                            Image(systemName: vehicle.vehicleType.icon)
                                .font(.body.weight(.medium))
                                .foregroundStyle(accentColor)
                        }
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Numéro de parc")
                                .font(.caption)
                                .foregroundStyle(.tertiary)
                            Text(fleet)
                                .font(.headline)
                            if let model = vehicleModel {
                                Text(model)
                                    .font(.subheadline)
                                    .foregroundStyle(.secondary)
                                Text("Source : bus-tracker.fr")
                                    .font(.caption2)
                                    .foregroundStyle(.tertiary)
                            }
                        }
                        Spacer()
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 14)
                    if vehicleModel != nil {
                        if !vehiclePhotos.isEmpty {
                            Divider().padding(.leading, 70)
                            VStack(alignment: .leading, spacing: 6) {
                                ScrollView(.horizontal, showsIndicators: false) {
                                    LazyHStack(spacing: 8) {
                                        ForEach(vehiclePhotos, id: \.self) { url in
                                            AsyncImage(url: url) { phase in
                                                switch phase {
                                                case .success(let image):
                                                    image
                                                        .resizable()
                                                        .aspectRatio(contentMode: .fill)
                                                case .failure:
                                                    Color(.systemFill)
                                                        .overlay {
                                                            Image(systemName: "photo")
                                                                .foregroundStyle(.tertiary)
                                                        }
                                                default:
                                                    Color(.systemFill)
                                                        .overlay { ProgressView() }
                                                }
                                            }
                                            .frame(width: 180, height: 112)
                                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                            .onTapGesture { selectedPhoto = url }
                                        }
                                    }
                                    .padding(.horizontal, 16)
                                }
                                Text("Source : Wikimedia Commons (CC-BY-SA)")
                                    .font(.caption2)
                                    .foregroundStyle(.tertiary)
                                    .padding(.horizontal, 16)
                            }
                            .padding(.vertical, 12)
                        }
                        if vehiclePhotos.isEmpty,
                           let model = vehicleModel,
                           let encodedQuery = "\(model) TCL SYTRAL".addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed),
                           let photosURL = URL(string: "https://www.google.com/search?q=\(encodedQuery)&tbm=isch") {
                            Divider().padding(.leading, 70)
                            Link(destination: photosURL) {
                                HStack(spacing: 8) {
                                    Image(systemName: "photo.on.rectangle")
                                        .font(.caption.weight(.medium))
                                    Text("Photos de ce véhicule")
                                        .font(.caption.weight(.medium))
                                    Spacer()
                                    Image(systemName: "arrow.up.right")
                                        .font(.caption2)
                                }
                                .foregroundStyle(.tint)
                                .padding(.horizontal, 16)
                                .padding(.vertical, 11)
                            }
                        }
                    }
                }
                .background(Color(.secondarySystemGroupedBackground))
                .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                .padding(.horizontal, 16)
            }
        }
    }

    /// Ligne "fraîcheur de la position" : âge de la dernière transmission TCL,
    /// mis à jour chaque seconde tant que la fiche est ouverte.
    @ViewBuilder
    private var freshnessRow: some View {
        if vehicle.recordedAt != nil {
            TimelineView(.periodic(from: .now, by: 1)) { _ in
                let age = vehicle.positionAge ?? 0
                let freshness = vehicle.positionFreshness
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Circle()
                            .fill(freshness.color)
                            .frame(width: 7, height: 7)
                        Text("Position transmise par TCL il y a \(Vehicle.formattedAge(age))")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .contentTransition(.numericText())
                    }
                    if freshness == .stale {
                        Text("TCL n'a rien envoyé de plus récent pour ce véhicule, sa position réelle a probablement changé.")
                            .font(.caption2)
                            .foregroundStyle(.tertiary)
                    }
                }
            }
        }
    }

    /// Ponctualité : orange seulement pour un écart à l'horaire (le vert est réservé au direct).
    private var delayPill: some View {
        let color: Color = vehicle.isOffSchedule ? .appWarning : .secondary
        let icon = vehicle.isOffSchedule ? "clock.badge.exclamationmark.fill" : "clock.fill"
        return HStack(spacing: 4) {
            Image(systemName: icon)
                .font(.caption2.weight(.semibold))
            Text(vehicle.delayText)
                .font(.caption.weight(.semibold))
        }
        .foregroundStyle(color)
        .padding(.horizontal, 10)
        .padding(.vertical, 4)
        .background(color.opacity(0.12), in: Capsule())
    }

    // MARK: Son arrêt

    /// Le seul arrêt que TCL donne pour un véhicule. Sans heure : l'horaire prévu de cet arrêt ne dit pas quand le véhicule y est passé.
    private func knownStopSection(title: String, name: String) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(title)
                .font(.footnote)
                .fontWeight(.semibold)
                .foregroundStyle(.secondary)
                .textCase(.uppercase)
                .tracking(0.4)
                .padding(.horizontal, 20)
                .padding(.top, 24)
                .padding(.bottom, 12)

            HStack(spacing: 12) {
                ZStack {
                    Circle()
                        .fill(accentColor.opacity(0.2))
                        .frame(width: 24, height: 24)
                    Circle()
                        .fill(accentColor)
                        .frame(width: 12, height: 12)
                }
                Text(name)
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                Spacer()
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 16)
            .background(Color(.secondarySystemGroupedBackground))
            .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
            .padding(.horizontal, 16)
        }
    }

    // MARK: Footer

    private var footerSection: some View {
        VStack(spacing: 0) {
            if let recordedAt = vehicle.recordedAt {
                HStack(spacing: 6) {
                    Image(systemName: "antenna.radiowaves.left.and.right")
                        .font(.caption2)
                    Text("Mis à jour à \(recordedAt.formatted(date: .omitted, time: .shortened))")
                        .font(.caption2)
                }
                .foregroundStyle(.tertiary)
                .frame(maxWidth: .infinity, alignment: .center)
                .padding(.top, 20)
            }
        }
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
