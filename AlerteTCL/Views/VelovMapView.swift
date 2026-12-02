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
    @State private var mapCameraPosition: MapCameraPosition = .region(MKCoordinateRegion(
        center: CLLocationCoordinate2D(latitude: 45.764043, longitude: 4.835659),
        span: MKCoordinateSpan(latitudeDelta: 0.03, longitudeDelta: 0.03)
    ))
    /// Niveau de zoom sur la grille partagée `MapStyle`, le même que sur Android.
    @State private var mapZoom: Double = 0
    @State private var hasSetInitialLocation = false
    @State private var transitLines: [TransitLine] = []
    /// La station de la fiche compacte.
    @State private var selected: VelovStation?
    /// La station de la fiche complète.
    @State private var detail: VelovStation?
    /// La zone du trajet que montrent la fiche et la carte.
    @State private var tripZone: VelovTripZone = .departure
    /// Station d'un lien reçu avant le relevé des stations.
    @State private var pendingVelovId: Int?
    /// Hauteur de la carte, de la barre d'état comprise à la barre d'onglets, et de la barre d'état : un
    /// trajet se cadre dans ce qui reste visible.
    @State private var mapHeight: CGFloat = 0
    @State private var statusBarHeight: CGFloat = 0
    /// Hauteur de ce qui est posé en bas de la carte (barre d'heure, fiche, bouton de position).
    @State private var bottomHeight: CGFloat = 0

    /// Place gardée sous les mentions de la carte quand la barre d'heure est là.
    private var timeBarReserve: CGFloat {
        viewModel.velovForecastAvailable ? VelovTimeBarFace<EmptyView>.height + 12 : 0
    }

    var body: some View {
        ZStack {
            map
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
                mapCameraPosition = .region(MKCoordinateRegion(center: DemoShowcase.center, span: MKCoordinateSpan(latitudeDelta: 0.006, longitudeDelta: 0.006)))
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
                Task { transitLines = (try? await TransitLineService.shared.fetchTransitLines()) ?? [] }
            }
        }
        .onDisappear { viewModel.onDisappear() }
        // Retour au premier plan pendant que l'onglet est affiché : recharger tout de suite.
        .onChange(of: scenePhase) { _, phase in
            if phase == .active && viewModel.isViewActive { viewModel.onAppear() }
        }
        .withInitialLocation(mapCameraPosition: $mapCameraPosition, hasSetInitialLocation: $hasSetInitialLocation)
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
        GeometryReader { geometry in
            Map(position: $mapCameraPosition) {
                ForEach(transitLines) { line in
                    MapPolyline(coordinates: line.clLocationCoordinates)
                        .stroke(line.lineColor.opacity(trip.isActive ? 0.35 : 0.85), lineWidth: line.lineWidth)
                }
                if let found = trip.plan?.trip, let from = trip.from, let to = trip.to {
                    tripContent(found, from: from, to: to)
                }
                if trip.plan?.trip == nil {
                    stationContent
                    if let to = trip.to {
                        Marker(to.name, systemImage: "mappin", coordinate: to.coordinate.clCoordinate)
                            .tint(Color.appError)
                    }
                }
                if locationService.currentLocation != nil {
                    UserAnnotation()
                }
            }
            .mapStyle(.standard(pointsOfInterest: .excludingAll))
            .mapControlVisibility(.hidden)
            // Les mentions de la carte restent au-dessus de la barre d'heure.
            .safeAreaPadding(.bottom, timeBarReserve)
            .ignoresSafeArea(edges: .top)
            .onMapCameraChange { context in
                mapZoom = MapStyle.shared.zoomLevel(longitudeDelta: context.region.span.longitudeDelta, widthPoints: Double(geometry.size.width))
                viewModel.updateZoomLevel(context.region.span)
                viewModel.updateVisibleRegion(context.region)
            }
            .onAppear { measure(geometry) }
            .onChange(of: geometry.size) { _, _ in measure(geometry) }
            .overlay {
                if let error = viewModel.error {
                    ServerErrorOverlay(error: error) {
                        Task { await viewModel.refreshLiveData() }
                    }
                }
            }
        }
    }

    /// Les stations : un point de loin, le carré avec le nombre compté (ou la fourchette prévue) dès le
    /// zoom des arrêts. Chaque annotation est identifiée par sa station : quand la barre d'heure glisse,
    /// seuls les marqueurs qui changent sont redessinés.
    @MapContentBuilder
    private var stationContent: some MapContent {
        let compact = mapZoom < MapStyle.shared.ZOOM_STOPS
        if let selected {
            Annotation("", coordinate: selected.clCoordinate, anchor: .center) {
                Circle()
                    .fill(Color.appAccent.opacity(0.22))
                    .frame(width: 68, height: 68)
                    .allowsHitTesting(false)
            }
        }
        ForEach(viewModel.visibleVelovMarkers) { marker in
            Annotation("", coordinate: marker.station.clCoordinate) {
                VelovMarker(marker: marker, compact: compact)
                    .equatable()
                    .onTapGesture { select(marker.station) }
            }
        }
    }

    /// Le trajet : la marche en pointillés jusqu'à la station de départ et depuis celle d'arrivée, un trait
    /// droit entre les deux, et toutes les stations de la zone montrée avec leur état à l'heure où l'on y
    /// sera (les toucher les choisit) ; de l'autre zone, seule la station retenue.
    @MapContentBuilder
    private func tripContent(_ found: VelovTrip, from: VelovPlace, to: VelovPlace) -> some MapContent {
        let departure = found.departure.chosen.station.clCoordinate
        let arrival = found.arrival.chosen.station.clCoordinate
        let shown = found.end(zone: tripZone)
        let other = found.end(zone: tripZone.other).chosen
        let symbol = velovFilterSymbol(VelovTripTexts.shared.symbol(zone: tripZone, filter: viewModel.velovFilter))
        MapPolyline(coordinates: [from.coordinate.clCoordinate, departure])
            .stroke(Color.appAccent, style: Self.walkStroke)
        MapPolyline(coordinates: [departure, arrival])
            .stroke(Color.appAccent.opacity(0.75), lineWidth: 4)
        MapPolyline(coordinates: [arrival, to.coordinate.clCoordinate])
            .stroke(Color.appAccent, style: Self.walkStroke)
        if from.kind != .position && from.kind != .station {
            Annotation("", coordinate: from.coordinate.clCoordinate, anchor: .center) {
                Circle()
                    .fill(Color.appAccent)
                    .frame(width: 14, height: 14)
                    .overlay(Circle().stroke(.white, lineWidth: 2.5))
            }
        }
        Marker(to.name, systemImage: "mappin", coordinate: to.coordinate.clCoordinate)
            .tint(Color.appError)
        ForEach(shown.options.filter { !$0.chosen && $0.station.id != other.station.id }, id: \.station.id) { option in
            Annotation("", coordinate: option.station.clCoordinate) {
                Image(uiImage: MarkerImageCache.velovMarker(label: option.label, availability: option.availability, symbol: symbol))
                    .onTapGesture { trip.choose(option.station, in: tripZone) }
            }
        }
        Annotation("", coordinate: other.station.clCoordinate) {
            VelovTripMarker(
                option: other,
                symbol: velovFilterSymbol(VelovTripTexts.shared.symbol(zone: tripZone.other, filter: viewModel.velovFilter)),
                caption: VelovTripTexts.shared.zone(zone: tripZone.other)
            )
        }
        Annotation("", coordinate: shown.chosen.station.clCoordinate) {
            VelovTripMarker(option: shown.chosen, symbol: symbol, caption: VelovTripTexts.shared.zone(zone: tripZone))
        }
    }

    private static let walkStroke = StrokeStyle(lineWidth: 3.5, lineCap: .round, dash: [0.5, 7])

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

    private func select(_ station: VelovStation) {
        selected = station
    }

    private func centerOnUser() {
        guard let location = locationService.currentLocation else {
            locationService.requestPermission()
            locationService.startUpdatingLocation()
            return
        }
        withAnimation(.spring(response: 0.5, dampingFraction: 0.7)) {
            mapCameraPosition = .region(MKCoordinateRegion(
                center: location.coordinate,
                span: MKCoordinateSpan(latitudeDelta: 0.01, longitudeDelta: 0.01)
            ))
        }
    }

    private func measure(_ geometry: GeometryProxy) {
        statusBarHeight = geometry.safeAreaInsets.top
        mapHeight = geometry.size.height + statusBarHeight
    }

    /// Ce qui identifie la zone montrée : la carte ne se recadre que si elle change, pas quand une station
    /// est choisie ni à chaque relevé.
    private var tripKey: String? {
        guard trip.plan?.trip != nil, let from = trip.from, let to = trip.to else { return nil }
        return "\(tripZone.name)-\(from.coordinate.latitude),\(from.coordinate.longitude)-\(to.coordinate.latitude),\(to.coordinate.longitude)"
    }

    /// Cadre la zone montrée, le lieu et toutes ses stations, dans la partie de la carte que la fiche du
    /// trajet laisse visible, sous la barre d'état.
    private func fitTrip() {
        guard let found = trip.plan?.trip, let from = trip.from, let to = trip.to, mapHeight > 0 else { return }
        let place = tripZone == .departure ? from : to
        let points = [place.coordinate.clCoordinate] + found.end(zone: tripZone).options.map(\.station.clCoordinate)
        let top = statusBarHeight + 24
        let visible = max(mapHeight - top - bottomHeight - 16, mapHeight * 0.25)
        withAnimation(.easeInOut(duration: 0.6)) {
            mapCameraPosition = .region(Self.region(around: points, visibleTop: top, visibleHeight: visible, mapHeight: mapHeight))
        }
    }

    /// La région où `points` tiennent dans la bande visible de la carte (de `visibleTop`, sur `visibleHeight`).
    private static func region(around points: [CLLocationCoordinate2D], visibleTop: CGFloat, visibleHeight: CGFloat, mapHeight: CGFloat) -> MKCoordinateRegion {
        let latitudes = points.map(\.latitude)
        let longitudes = points.map(\.longitude)
        let minLat = latitudes.min() ?? 0, maxLat = latitudes.max() ?? 0
        let minLng = longitudes.min() ?? 0, maxLng = longitudes.max() ?? 0
        let pointsSpan = max(maxLat - minLat, 0.003) * 1.3
        let latitudeSpan = pointsSpan * Double(mapHeight / visibleHeight)
        // Le centre de la bande visible est au-dessus du centre de la carte : la carte se centre plus bas.
        let bandCenter = Double((visibleTop + visibleHeight / 2) / mapHeight)
        let center = CLLocationCoordinate2D(
            latitude: (minLat + maxLat) / 2 - (0.5 - bandCenter) * latitudeSpan,
            longitude: (minLng + maxLng) / 2
        )
        return MKCoordinateRegion(center: center, span: MKCoordinateSpan(latitudeDelta: latitudeSpan, longitudeDelta: max(maxLng - minLng, 0.004) * 1.3))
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
        withAnimation(.spring(response: 0.5, dampingFraction: 0.7)) {
            mapCameraPosition = .region(MKCoordinateRegion(center: station.clCoordinate, span: MKCoordinateSpan(latitudeDelta: 0.005, longitudeDelta: 0.005)))
        }
        selected = station
    }
}

/// Une station retenue sur la carte : son marqueur cerclé d'accent et, à côté, « Départ » ou « Arrivée ».
private struct VelovTripMarker: View {
    let option: VelovTripOption
    let symbol: String
    let caption: String

    var body: some View {
        Image(uiImage: MarkerImageCache.velovMarker(label: option.label, availability: option.availability, symbol: symbol))
            .padding(2)
            .overlay(RoundedRectangle(cornerRadius: 11, style: .continuous).stroke(Color.appAccent, lineWidth: 3))
            .overlay(alignment: .trailing) {
                Text(caption)
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 10)
                    .frame(height: 26)
                    .glassSurface(Capsule())
                    .fixedSize()
                    .alignmentGuide(.trailing) { $0[.leading] - 6 }
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("\(caption) : \(option.title)")
    }
}
