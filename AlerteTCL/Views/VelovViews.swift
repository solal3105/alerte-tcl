import SwiftUI
import MapKit
import Shared

extension VelovStation: Identifiable {
    var clCoordinate: CLLocationCoordinate2D { CLLocationCoordinate2D(latitude: lat, longitude: lng) }
}
extension VelovFilter: Identifiable {
    public var id: String { name }
}
extension LatLng {
    var clCoordinate: CLLocationCoordinate2D { CLLocationCoordinate2D(latitude: latitude, longitude: longitude) }
}

/// Ouvre Plans sur l'itinéraire à pied jusqu'à une station.
@MainActor
func openWalkingDirections(to station: VelovStation) {
    let item = MKMapItem(placemark: MKPlacemark(coordinate: station.clCoordinate))
    item.name = "Vélo'v \(station.displayName)"
    item.openInMaps(launchOptions: [MKLaunchOptionsDirectionsModeKey: MKLaunchOptionsDirectionsModeWalking])
}

/// Pictogramme d'un filtre : un cycliste pour tous les vélos, un vélo pour les classiques, un éclair
/// pour les électriques, un P pour les places libres.
func velovFilterSymbol(_ filter: VelovFilter) -> String {
    if filter == .electric { return "bolt.fill" }
    if filter == .stands { return "parkingsign" }
    return filter == .mechanical ? "bicycle" : "figure.outdoor.cycle"
}

/// Les filtres de la carte Vélo'v, en capsules sous la recherche : ce que chaque station compte, tous ses
/// vélos, ses vélos classiques, ses vélos électriques ou ses places libres.
struct VelovFilterChips: View {
    let selected: VelovFilter
    let onSelect: (VelovFilter) -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(VelovFilter.companion.ordered) { filter in
                    let active = filter == selected
                    Button {
                        onSelect(filter)
                    } label: {
                        Text(filter.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(active ? Color.white : Color.primary)
                            .padding(.horizontal, 15)
                            .frame(height: 36)
                            .background(active ? Color.appAccent : Color.clear, in: Capsule())
                            .contentShape(Capsule())
                    }
                    .buttonStyle(.plain)
                    .glassSurface(Capsule())
                    .accessibilityLabel(filter.caption)
                    .accessibilityAddTraits(active ? .isSelected : [])
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 2)
        }
        .dynamicTypeSize(...DynamicTypeSize.xxLarge)
    }
}

/// Ce que le marqueur d'une station affiche sur la carte : son état réel à « Maintenant », ce qui y
/// est prévu (une fourchette, « 3–8 ») quand le curseur d'heure a bougé.
struct VelovMapMarker: Identifiable {
    let station: VelovStation
    /// Le texte du carré, tel quel : un nombre, ou la fourchette prévue mise en forme par le module partagé.
    let label: String
    let availability: AvailabilityColor
    /// Le filtre pour lequel le texte a été établi : le pictogramme du marqueur le suit.
    let filter: VelovFilter

    var id: Int32 { station.id }

    /// L'état réel de la station.
    init(station: VelovStation, filter: VelovFilter) {
        self.station = station
        self.label = "\(station.shownCount(filter: filter))"
        self.availability = station.availabilityFor(filter: filter)
        self.filter = filter
    }

    /// Une prévision calculée pour `filter`.
    init(forecast: VelovForecastMarker, filter: VelovFilter) {
        self.station = forecast.station
        self.label = forecast.label
        self.availability = forecast.availability
        self.filter = filter
    }
}

/// Marqueur d'une station sur la carte Vélo'v : un point à la couleur de disponibilité de loin,
/// le carré avec le texte du marqueur au zoom des arrêts. Comparable : quand le curseur d'heure
/// glisse, seuls les marqueurs dont le texte ou la couleur change sont redessinés.
struct VelovMarker: View, Equatable {
    let marker: VelovMapMarker
    let compact: Bool

    static func == (lhs: VelovMarker, rhs: VelovMarker) -> Bool {
        lhs.compact == rhs.compact && lhs.marker.id == rhs.marker.id && lhs.marker.label == rhs.marker.label
            && lhs.marker.availability == rhs.marker.availability && lhs.marker.filter == rhs.marker.filter
    }

    /// Deux images pré-rendues et gardées (`MarkerImageCache`) : ni ombre ni forme recalculée par marqueur.
    var body: some View {
        Image(uiImage: compact
            ? MarkerImageCache.velovDot(availability: marker.availability)
            : MarkerImageCache.velovMarker(
                label: marker.label,
                availability: marker.availability,
                symbol: velovFilterSymbol(marker.filter == .all ? .mechanical : marker.filter)
            )
        )
    }
}

/// Fiche complète d'une station Vélo'v, ouverte par « Détails » sur la fiche compacte : son état réel, ce
/// qui y est prévu dans les 24 heures, l'itinéraire à pied. Une voisine « plus sûre » s'ouvre à la suite,
/// avec le retour du système.
struct VelovStationSheet: View {
    let station: VelovStation
    @ObservedObject var viewModel: ParkingViewModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            VelovStationPage(station: station, viewModel: viewModel, step: viewModel.velovForecastStep) { dismiss() }
        }
    }
}

/// Une station dans la fiche. Le filtre est celui de la carte (le changer ici le change là-bas) ;
/// l'échéance part de celle de la carte, puis n'appartient qu'au bloc de prévision de cette page.
private struct VelovStationPage: View {
    @ObservedObject var viewModel: ParkingViewModel
    let close: () -> Void
    /// L'échéance à l'ouverture de la page.
    let step: Int32
    /// La station telle que le dernier relevé la donne : la page suit les rafraîchissements de la carte.
    @State private var station: VelovStation
    @State private var forecast: VelovForecastSheet?
    /// Vrai tant que la prévision n'a pas répondu : sa place est réservée, la fiche ne saute pas.
    @State private var isForecastPending = true

    init(station: VelovStation, viewModel: ParkingViewModel, step: Int32, close: @escaping () -> Void) {
        self.viewModel = viewModel
        self.close = close
        self.step = step
        _station = State(initialValue: station)
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                VelovStationTitle(station: station)
                    .padding(.horizontal, 4)
                VelovNowTile(station: station)
                if forecast != nil || (isForecastPending && viewModel.velovForecastAvailable) {
                    VelovForecastSection(forecast: forecast, viewModel: viewModel, step: step, close: close)
                }
                Button {
                    openWalkingDirections(to: station)
                } label: {
                    Label("Itinéraire à pied", systemImage: "figure.walk")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                }
                .buttonStyle(.borderedProminent)
                .tint(Color.appAccent)
            }
            .padding(.horizontal, 16)
            .padding(.top, 4)
            .padding(.bottom, 20)
        }
        .background(.ultraThinMaterial)
        .navigationTitle("Station Vélo'v")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button("Fermer", action: close).fontWeight(.semibold)
            }
        }
        // À chaque relevé des stations : même échéance, nouvelle heure de départ, comme sur la carte.
        // La prévision affichée reste en place jusqu'à ce que la nouvelle arrive.
        .task(id: viewModel.velovOriginEpochMs) {
            let current = viewModel.velovStation(id: station.id) ?? station
            station = current
            let sheet = await viewModel.velovForecastSheet(for: current)
            guard !Task.isCancelled else { return }
            forecast = sheet
            isForecastPending = false
        }
    }
}

/// Le nom d'une station et, dessous, la marche depuis la position et sa taille (« 3 min à pied · 24 bornes »).
private struct VelovStationTitle: View {
    let station: VelovStation
    @ObservedObject private var locationService = LocationService.shared

    var body: some View {
        let here = locationService.currentLocation.map { LatLng(latitude: $0.coordinate.latitude, longitude: $0.coordinate.longitude) }
        let subtitle = VelovStationCard.shared.subtitle(station: station, from: here)
        VStack(alignment: .leading, spacing: 2) {
            Text(station.displayName)
                .font(.title2.bold())
                .lineLimit(2)
            if !subtitle.isEmpty {
                Text(subtitle)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

/// L'état réel de la station, sur la fiche compacte comme sur la fiche complète : vélos classiques, vélos
/// électriques et places libres côte à côte, chacun en pictogramme et nombre avec son mot dessous, ou
/// « Station fermée ». Un aplat, jamais du verre : la fiche compacte en est déjà.
struct VelovNowTile: View {
    let station: VelovStation

    var body: some View {
        Group {
            if station.open {
                HStack(spacing: 0) {
                    ForEach(Array(VelovFilter.companion.detailed.enumerated()), id: \.element.id) { rank, filter in
                        if rank > 0 {
                            Divider().frame(height: 36)
                        }
                        let count = station.shownCount(filter: filter)
                        VStack(spacing: 0) {
                            HStack(spacing: 6) {
                                Image(systemName: velovFilterSymbol(filter))
                                    .font(.system(size: 16, weight: .semibold))
                                Text(verbatim: "\(count)")
                                    .font(.title.bold())
                                    .monospacedDigit()
                            }
                            Text(VelovTexts.shared.unit(filter: filter, count: count))
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                                .minimumScaleFactor(0.8)
                        }
                        .frame(maxWidth: .infinity)
                        .accessibilityElement(children: .combine)
                    }
                }
            } else {
                Text(station.stateText)
                    .font(.headline)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity)
            }
        }
        .padding(.vertical, 12)
        .padding(.horizontal, 6)
        .background(Color.appNeutralFill, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }
}

/// La fiche compacte d'une station, posée en bas de la carte au toucher, la carte restant visible
/// au-dessus (`VelovStationCard`, module partagé) : le nom, l'état du moment (ou, quand la barre d'heure
/// est ailleurs, ce qui y est prévu à cette heure-là), les 24 heures en bande colorée et la période à
/// risque, puis « À pied » et « Partir d'ici ». Glissée vers le haut ou « Détails », elle ouvre la fiche
/// complète ; vers le bas, elle se ferme.
struct VelovStationCardView: View {
    let station: VelovStation
    @ObservedObject var viewModel: ParkingViewModel
    let onClose: () -> Void
    let onDetails: () -> Void
    let onStart: () -> Void
    @State private var forecast: VelovForecastSheet?

    var body: some View {
        let current = viewModel.velovStation(id: station.id) ?? station
        let filter = viewModel.velovFilter
        let step = viewModel.velovForecastStep
        let panel = forecast?.panel(filter: filter)
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .top, spacing: 12) {
                VelovStationTitle(station: current)
                VelovCloseButton(label: VelovStationCard.shared.CLOSE, action: onClose)
            }
            if step > 0, let readout = forecast?.readout(filter: filter, step: step) {
                VelovForecastReading(readout: readout)
                    .padding(14)
                    .background(Color.appNeutralFill, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            } else {
                VelovNowTile(station: current)
            }
            if let panel {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(alignment: .firstTextBaseline) {
                        Text(VelovStationCard.shared.NEXT_HOURS)
                            .font(.headline)
                        Spacer(minLength: 8)
                        Button(VelovStationCard.shared.DETAILS, action: onDetails)
                            .font(.subheadline.weight(.semibold))
                    }
                    VelovForecastSliderFace(position: nil, trackLevels: panel.trackLevels, ticks: panel.ticks)
                    if let risk = panel.risk {
                        VelovForecastRiskLine(text: risk)
                            .padding(.top, 2)
                    }
                }
            }
            HStack(spacing: 12) {
                Button {
                    openWalkingDirections(to: current)
                } label: {
                    Label(VelovStationCard.shared.WALK, systemImage: "figure.walk")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
                Button(action: onStart) {
                    Label(VelovStationCard.shared.START_HERE, systemImage: "point.topleft.down.to.point.bottomright.curvepath")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
            }
            .font(.headline)
            .controlSize(.large)
            .tint(Color.appAccent)
        }
        .velovBottomCard()
        .gesture(DragGesture(minimumDistance: 20).onEnded { drag in
            if drag.translation.height > 60 { onClose() }
            if drag.translation.height < -60, panel != nil { onDetails() }
        })
        // Nouvelle station ou nouveau relevé : la prévision se recalcule, l'ancienne reste en place d'ici là.
        .task(id: "\(station.id)-\(viewModel.velovOriginEpochMs)") {
            guard viewModel.velovForecastAvailable else {
                forecast = nil
                return
            }
            let sheet = await viewModel.velovForecastSheet(for: current)
            guard !Task.isCancelled else { return }
            forecast = sheet
        }
    }
}

/// La croix ronde qui ferme une fiche posée sur la carte.
struct VelovCloseButton: View {
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: "xmark")
                .font(.subheadline.weight(.bold))
                .foregroundStyle(.secondary)
                .frame(width: 32, height: 32)
                .background(Color.appNeutralFill, in: Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

extension View {
    /// Une fiche posée en bas de la carte Vélo'v (station, trajet) : du verre, une poignée en haut.
    func velovBottomCard() -> some View {
        padding(.horizontal, 18)
            .padding(.top, 22)
            .padding(.bottom, 18)
            .overlay(alignment: .top) {
                Capsule()
                    .fill(Color.appNeutralBorder)
                    .frame(width: 36, height: 5)
                    .padding(.top, 8)
            }
            .glassSurface(RoundedRectangle(cornerRadius: 30, style: .continuous))
    }
}

/// Le bloc de prévision d'une page et ses voisines « plus sûres ». Il garde seul l'échéance du curseur :
/// en glissant, lui seul se redessine, pas l'en-tête ni l'état du moment.
private struct VelovForecastSection: View {
    let forecast: VelovForecastSheet?
    @ObservedObject var viewModel: ParkingViewModel
    let close: () -> Void
    @State private var step: Int32

    init(forecast: VelovForecastSheet?, viewModel: ParkingViewModel, step: Int32, close: @escaping () -> Void) {
        self.forecast = forecast
        self.viewModel = viewModel
        self.close = close
        _step = State(initialValue: step)
    }

    var body: some View {
        let filter = viewModel.velovFilter
        let readout = forecast?.readout(filter: filter, step: step)
        VStack(spacing: 14) {
            VelovForecastCard(
                panel: forecast?.panel(filter: filter),
                readout: readout,
                filter: filter,
                onSelectFilter: { viewModel.selectVelovFilter($0) },
                onSelectStep: { step = $0 }
            )
            if let neighbours = readout?.saferNearby, !neighbours.isEmpty {
                saferNearby(neighbours)
            }
        }
    }

    /// « Plus sûr à côté » : les voisines où la chance est meilleure à la même échéance.
    private func saferNearby(_ neighbours: [VelovForecastNeighbour]) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(VelovForecastSheet.companion.SAFER_NEARBY_TITLE)
                .font(.headline)
            ForEach(Array(neighbours.enumerated()), id: \.element.station.id) { rank, neighbour in
                if rank > 0 { Divider() }
                NavigationLink {
                    VelovStationPage(station: neighbour.station, viewModel: viewModel, step: step, close: close)
                } label: {
                    HStack(spacing: 12) {
                        VStack(alignment: .leading, spacing: 1) {
                            Text(neighbour.station.displayName)
                                .font(.subheadline.weight(.semibold))
                            Text(neighbour.detail)
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                        Spacer(minLength: 8)
                        Text(neighbour.chance.text)
                            .font(.title3.bold())
                            .monospacedDigit()
                            .foregroundStyle(neighbour.chance.level.color)
                        Image(systemName: "chevron.right")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(.tertiary)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .velovForecastCard()
    }
}
