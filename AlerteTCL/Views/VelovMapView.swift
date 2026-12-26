import SwiftUI
import MapKit
import Shared

/// Onglet Vélo'v : la carte des stations, « Où allez-vous ? » et les filtres en haut, la barre d'heure de
/// la prévision en bas. Une station touchée ouvre sa fiche compacte, une destination choisie ouvre le
/// trajet : la carte se cadre sur la zone du départ, ou de l'arrivée, avec toutes ses stations et leur
/// état à l'heure où l'on y sera ; la marche en pointillés, un trait droit entre les stations retenues
/// (aucun itinéraire cyclable n'est calculé). Le réseau TCL reste en fond, rien d'autre.
struct VelovMapView: View {
    /// Lien vers une station (widget) : sa fiche compacte s'ouvre dès le relevé des stations.
    @Binding var link: WidgetLink?
    @StateObject private var viewModel = ParkingViewModel(type: .velov)
    @StateObject private var trip = VelovTripViewModel()
    @ObservedObject private var locationService = LocationService.shared
    @Environment(\.scenePhase) private var scenePhase
    @State private var move = MapMove.to(CLLocationCoordinate2D(latitude: 45.764043, longitude: 4.835659), span: 0.03, isAnimated: false)
    @State private var hasSetInitialLocation = false
    @State private var transitLines: [NetworkLine] = []
    /// La station de la fiche compacte.
    @State private var selected: VelovStation?
    /// La station de la fiche complète.
    @State private var detail: VelovStation?
    /// La zone du trajet que montrent la fiche et la carte.
    @State private var tripZone: VelovTripZone = .departure
    /// Station d'un lien reçu avant le relevé des stations.
    @State private var pendingVelovId: Int?
    /// Hauteur de ce qui est posé en bas de la carte (barre d'heure, fiche, bouton de position) : un trajet se cadre au-dessus.
    @State private var bottomHeight: CGFloat = 0

    /// Place gardée sous les mentions de la carte quand la barre d'heure est là.
    private var timeBarReserve: CGFloat {
        viewModel.velovForecastAvailable ? VelovTimeBar.height + 12 : 0
    }

    var body: some View {
        ZStack {
            map
            if let error = viewModel.error {
                ServerErrorOverlay(error: error) {
                    Task { await viewModel.refreshLiveData() }
                }
            }
            MapBottomFade()
            overlay
        }
        .sheet(item: $detail) { station in
            VelovStationSheet(station: station, viewModel: viewModel)
                .presentationDetents([.large])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: Binding(get: { trip.isSearching }, set: { if !$0 { trip.cancelSearch() } })) {
            VelovTripSearchView(trip: trip, results: trip.results)
                .presentationDragIndicator(.visible)
        }
        .onAppear {
            trip.attach(viewModel)
            #if DEBUG
            // Mode démo « velov… » : la carte est centrée sur la scène place Bellecour, puis la fiche
            // d'une station s'ouvre pour « velov-station ».
            if let demo = DemoShowcase.current, demo.hasPrefix("velov") {
                viewModel.selectVelovFilter(demo == "velov-electriques" ? .electric : .all)
                move = .to(DemoShowcase.center, span: 0.006, isAnimated: false)
                hasSetInitialLocation = true
                if demo == "velov-station" {
                    Task {
                        try? await Task.sleep(nanoseconds: 4_000_000_000)
                        selected = Shared.DemoShowcase.shared.velovStations().first
                    }
                }
            }
            #endif
            consumeLink()
            viewModel.onAppear()
            // Les tracés du réseau ne changent pas : chargés une fois, pas à chaque retour sur l'onglet.
            if transitLines.isEmpty {
                Task { transitLines = (try? await TransitLineService.companion.shared.fetchTransitLines()) ?? [] }
            }
        }
        .onDisappear { viewModel.onDisappear() }
        // Retour au premier plan pendant que l'onglet est affiché : recharger tout de suite.
        .onChange(of: scenePhase) { _, phase in
            if phase == .active && viewModel.isViewActive { viewModel.onAppear() }
        }
        .withInitialLocation(move: $move, hasSetInitialLocation: $hasSetInitialLocation)
        .onChange(of: link) { _, _ in
            consumeLink()
            resolvePendingVelov()
        }
        .onChange(of: viewModel.velovStations) { _, _ in resolvePendingVelov() }
        // Nouveau relevé ou autre filtre : le trajet se recalcule.
        .onChange(of: viewModel.velovOriginEpochMs) { _, _ in trip.refresh() }
        .onChange(of: viewModel.velovFilter) { _, _ in trip.refresh() }
        // Un trajet cherché de nouveau repart de la vue du départ.
        .onChange(of: trip.isSearching) { _, searching in
            if searching { tripZone = .departure }
        }
        .onChange(of: tripKey) { _, key in
            guard key != nil else { return }
            // La fiche du trajet prend sa hauteur avec la réponse : cadrer une fois qu'elle est posée.
            Task {
                try? await Task.sleep(for: .milliseconds(250))
                fitTrip()
            }
        }
    }

    // MARK: - Carte

    private var map: some View {
        PlacesMap(
            move: move, places: tripPlaces ?? stationPlaces, shapes: transitLines.map { $0.shape(opacity: trip.isActive ? 0.35 : 0.85) } + tripShapes,
            pin: trip.to.map { MapPin(name: $0.name, coordinate: $0.coordinate.clCoordinate) }, bottomMargin: timeBarReserve
        )
        .ignoresSafeArea()
    }

    /// Les stations : un point de loin, le carré avec le nombre compté (ou la fourchette prévue) dès le zoom des arrêts.
    private var stationPlaces: [MapPlace] {
        var places = viewModel.velovMarkers.map { marker in
            let symbol = velovFilterSymbol(marker.filter == .all ? .mechanical : marker.filter)
            return place(marker.station) { detail in
                detail == .city
                    ? MarkerImageCache.velovDot(availability: marker.availability)
                    : MarkerImageCache.velovMarker(label: marker.label, availability: marker.availability, symbol: symbol)
            } onTap: { selected = marker.station }
        }
        if let selected {
            places.append(MapPlace(id: "choix", coordinate: selected.clCoordinate, order: 100) { _ in MarkerImageCache.velovSelection })
        }
        return places
    }

    /// Un trajet : toutes les stations de la zone montrée avec leur état à l'heure où l'on y sera (les toucher les choisit) ; de
    /// l'autre zone, seule la station retenue.
    private var tripPlaces: [MapPlace]? {
        guard let found = trip.plan?.trip, let from = trip.from else { return nil }
        let shown = found.end(zone: tripZone)
        let other = found.end(zone: tripZone.other).chosen
        let symbol = velovFilterSymbol(VelovTripTexts.shared.symbol(zone: tripZone, filter: viewModel.velovFilter))
        var places = shown.options.filter { !$0.chosen && $0.station.id != other.station.id }.map { option in
            place(option.station) { _ in
                MarkerImageCache.velovMarker(label: option.label, availability: option.availability, symbol: symbol)
            } onTap: { trip.choose(option.station, in: tripZone) }
        }
        places += [chosenPlace(other, in: tripZone.other), chosenPlace(shown.chosen, in: tripZone)]
        if from.kind != .position && from.kind != .station {
            places.append(MapPlace(id: "départ", coordinate: from.coordinate.clCoordinate, name: from.name) { _ in MarkerImageCache.velovTripStart })
        }
        return places
    }

    /// Une station garde son repère d'une vue à l'autre : seule son image change.
    private func place(_ station: VelovStation, order: Float = 500, image: @escaping (MapDetail) -> UIImage, onTap: (() -> Void)? = nil) -> MapPlace {
        MapPlace(id: "station \(station.id)", coordinate: station.clCoordinate, name: station.displayName, order: order, image: image, onTap: onTap)
    }

    private func chosenPlace(_ option: VelovTripOption, in zone: VelovTripZone) -> MapPlace {
        let symbol = velovFilterSymbol(VelovTripTexts.shared.symbol(zone: zone, filter: viewModel.velovFilter))
        let caption = VelovTripTexts.shared.zone(zone: zone)
        return place(option.station, order: 700, image: { _ in
            MarkerImageCache.velovTripMarker(label: option.label, availability: option.availability, symbol: symbol, caption: caption)
        })
    }

    /// La marche en pointillés jusqu'à la station de départ et depuis celle d'arrivée, un trait droit entre les deux.
    private var tripShapes: [MapShape] {
        guard let found = trip.plan?.trip, let from = trip.from, let to = trip.to else { return [] }
        let stops = [from.coordinate.clCoordinate, found.departure.chosen.station.clCoordinate, found.arrival.chosen.station.clCoordinate, to.coordinate.clCoordinate]
        return zip(stops, stops.dropFirst()).enumerated().map { index, ends in
            let isRide = index == 1
            return MapShape(
                id: "trajet \(index) \(ends)", paths: { [[ends.0, ends.1]] }, color: .appAccent, width: isRide ? 4 : 3.5,
                opacity: isRide ? 0.75 : 1, dash: isRide ? [] : [0.5, 7]
            )
        }
    }

    // MARK: - Au-dessus de la carte

    private var overlay: some View {
        VStack(spacing: 0) {
            if !trip.isActive {
                MapTopBar {
                    VStack(spacing: 10) {
                        searchCapsule
                        VelovFilterChips(selected: viewModel.velovFilter) { viewModel.selectVelovFilter($0) }
                    }
                    .padding(.top, 8)
                }
                .transition(.move(edge: .top).combined(with: .opacity))
            }
            Spacer(minLength: 0)
            bottom
        }
        .animation(.spring(response: 0.35, dampingFraction: 0.85), value: trip.isActive)
        .animation(.spring(response: 0.35, dampingFraction: 0.85), value: selected?.id)
        .animation(.default, value: viewModel.velovForecastAvailable)
    }

    /// « Où allez-vous ? », qui ouvre la recherche du trajet.
    private var searchCapsule: some View {
        Button {
            selected = nil
            trip.beginSearch()
        } label: {
            HStack(spacing: 12) {
                Image(systemName: "magnifyingglass")
                    .font(.body.weight(.semibold))
                Text(VelovTripSearch.shared.TITLE)
                Spacer(minLength: 0)
            }
            .font(.body)
            .foregroundStyle(.secondary)
            .padding(.horizontal, 18)
            .frame(height: 50)
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .glassSurface(Capsule())
        .padding(.horizontal, 16)
    }

    /// Le bouton de position, puis la fiche du trajet, la fiche compacte d'une station ou la barre d'heure.
    private var bottom: some View {
        VStack(alignment: .trailing, spacing: 12) {
            MapGlassButton(systemImage: "location.fill", action: centerOnUser)
                .padding(.trailing, 4)
            Group {
                if trip.isActive {
                    VelovTripCard(
                        trip: trip,
                        originEpochMs: viewModel.velovOriginEpochMs,
                        forecastAvailable: viewModel.velovForecastAvailable,
                        filter: viewModel.velovFilter,
                        zone: $tripZone
                    )
                } else if let selected {
                    VelovStationCardView(
                        station: selected,
                        viewModel: viewModel,
                        onClose: { self.selected = nil },
                        onDetails: { detail = selected },
                        onStart: {
                            self.selected = nil
                            trip.start(from: selected)
                        }
                    )
                    .id(selected.id)
                } else if viewModel.velovForecastAvailable {
                    VelovTimeBar(originEpochMs: viewModel.velovOriginEpochMs, step: viewModel.velovForecastStep) {
                        viewModel.selectVelovForecastStep($0)
                    }
                }
            }
            .transition(.move(edge: .bottom).combined(with: .opacity))
        }
        .padding(.horizontal, 12)
        .padding(.bottom, 10)
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { bottomHeight = $0 }
    }

    // MARK: - Actions

    private func centerOnUser() {
        guard let location = locationService.currentLocation else {
            locationService.requestPermission()
            locationService.startUpdatingLocation()
            return
        }
        move = .to(location.coordinate, span: 0.01)
    }

    /// Ce qui identifie la zone montrée : la carte ne se recadre que si elle change, pas quand une station
    /// est choisie ni à chaque relevé.
    private var tripKey: String? {
        guard trip.plan?.trip != nil, let from = trip.from, let to = trip.to else { return nil }
        return "\(tripZone.name)-\(from.coordinate.latitude),\(from.coordinate.longitude)-\(to.coordinate.latitude),\(to.coordinate.longitude)"
    }

    /// Cadre la zone montrée, le lieu et toutes ses stations, au-dessus de la fiche du trajet.
    private func fitTrip() {
        guard let found = trip.plan?.trip, let from = trip.from, let to = trip.to else { return }
        let place = tripZone == .departure ? from : to
        let points = [place.coordinate.clCoordinate] + found.end(zone: tripZone).options.map(\.station.clCoordinate)
        move = .fitting(points, padding: UIEdgeInsets(top: 24, left: 16, bottom: bottomHeight - timeBarReserve, right: 16))
    }

    // MARK: - Liens

    private func consumeLink() {
        guard case .velov(let id) = link else { return }
        pendingVelovId = id
        link = nil
    }

    private func resolvePendingVelov() {
        guard let id = pendingVelovId, let station = viewModel.velovStations.first(where: { Int($0.id) == id }) else { return }
        pendingVelovId = nil
        trip.close()
        move = .to(station.clCoordinate, span: 0.005)
        selected = station
    }
}
