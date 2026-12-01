import SwiftUI
import Shared

// MARK: - Trajet Vélo'v : recherche, fiche du trajet, autres stations
//
// Tout ce qui s'écrit et se choisit vient du module partagé (`VelovTripSearch`, `VelovTripTexts`,
// `VelovTrip`) ; ces vues ne font que dessiner l'état de `VelovTripViewModel`.

/// « Où allez-vous ? » : le départ et l'arrivée, l'un sous l'autre, et ce que le texte tapé trouve, les
/// lieux de la recherche d'adresses d'abord, les stations Vélo'v ensuite.
struct VelovTripSearchView: View {
    @ObservedObject var trip: VelovTripViewModel
    @FocusState private var focused: VelovTripViewModel.Field?

    private var search: VelovTripSearch { VelovTripSearch.shared }

    var body: some View {
        NavigationStack {
            List {
                Section { fields }
                if trip.field == .from, trip.from?.kind != .position, let position = trip.myPosition {
                    Section {
                        VelovPlaceRow(place: position, detail: nil) { trip.choose(position) }
                    }
                }
                if !trip.places.isEmpty {
                    Section(search.PLACES) {
                        ForEach(Array(trip.places.enumerated()), id: \.offset) { _, place in
                            VelovPlaceRow(place: place, detail: search.detail(place: place, from: trip.here, station: nil)) {
                                trip.choose(place)
                            }
                        }
                    }
                }
                if !trip.stations.isEmpty {
                    Section(search.STATIONS) {
                        ForEach(trip.stations) { station in
                            let place = VelovPlace.companion.station(station: station)
                            VelovPlaceRow(place: place, detail: search.detail(place: place, from: trip.here, station: station)) {
                                trip.choose(place)
                            }
                        }
                    }
                }
                if let message {
                    Section {
                        Text(message)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                } else if trip.isLooking && trip.places.isEmpty {
                    Section {
                        ProgressView().frame(maxWidth: .infinity)
                    }
                }
            }
            .navigationTitle(search.TITLE)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(search.CANCEL) { trip.cancelSearch() }
                }
            }
        }
        .onAppear { focused = trip.field }
        .onChange(of: trip.field) { _, field in focused = field }
    }

    /// Le départ et l'arrivée : le bout en cours de recherche est un champ, l'autre un bouton qui y passe.
    private var fields: some View {
        HStack(spacing: 10) {
            VStack(spacing: 0) {
                field(.from)
                Divider().padding(.leading, 40)
                field(.to)
            }
            Button {
                trip.swap()
            } label: {
                Image(systemName: "arrow.up.arrow.down")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(Color.appAccent)
                    .frame(width: 40, height: 40)
                    .background(Color.appNeutralFill, in: Circle())
            }
            .buttonStyle(.borderless)
            .accessibilityLabel(search.SWAP)
        }
    }

    @ViewBuilder
    private func field(_ field: VelovTripViewModel.Field) -> some View {
        let place = field == .from ? trip.from : trip.to
        let placeholder = field == .from ? search.FROM_PLACEHOLDER : search.TO_PLACEHOLDER
        HStack(spacing: 14) {
            Group {
                if field == .to {
                    Image(systemName: "mappin")
                        .foregroundStyle(Color.appError)
                } else if place?.kind == .station {
                    Image(systemName: "bicycle")
                        .foregroundStyle(Color.appAccent)
                } else {
                    Circle()
                        .fill(Color.appAccent)
                        .frame(width: 12, height: 12)
                        .padding(3)
                        .background(Color.appAccent.opacity(0.25), in: Circle())
                }
            }
            .font(.body.weight(.semibold))
            .frame(width: 26)
            if trip.field == field {
                TextField(placeholder, text: Binding(get: { trip.query }, set: { trip.updateQuery($0) }))
                    .focused($focused, equals: field)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
            } else {
                Button {
                    trip.edit(field)
                } label: {
                    Text(place?.name ?? placeholder)
                        .foregroundStyle(place == nil ? .secondary : .primary)
                        .lineLimit(1)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.borderless)
            }
        }
        .frame(minHeight: 44)
    }

    /// Ce que dit la recherche quand elle n'a rien à proposer : la position inconnue, la recherche
    /// d'adresses qui ne répond pas, ou rien à ce nom.
    private var message: String? {
        if trip.field == .from, trip.from == nil, trip.myPosition == nil, trip.query.isEmpty { return search.NO_POSITION }
        if trip.searchFailed { return search.SEARCH_FAILED }
        let typed = trip.query.trimmingCharacters(in: .whitespacesAndNewlines)
        if typed.count >= Int(search.MIN_QUERY_LENGTH), !trip.isLooking, trip.places.isEmpty, trip.stations.isEmpty {
            return search.NOTHING_FOUND
        }
        return nil
    }
}

/// Un lieu proposé : son pictogramme, son nom et ce qui le situe (« Lyon 3e · 2,7 km »).
private struct VelovPlaceRow: View {
    let place: VelovPlace
    let detail: String?
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                VelovPlaceIcon(kind: place.kind)
                VStack(alignment: .leading, spacing: 2) {
                    Text(place.name)
                        .font(.body.weight(.semibold))
                        .foregroundStyle(.primary)
                    if let detail {
                        Text(detail)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                }
                .lineLimit(1)
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// Le disque d'un lieu proposé : la position, un arrêt de transport, un lieu ou une station Vélo'v.
private struct VelovPlaceIcon: View {
    let kind: VelovPlaceKind

    var body: some View {
        Image(systemName: symbol)
            .font(.system(size: 15, weight: .semibold))
            .foregroundStyle(.white)
            .frame(width: 36, height: 36)
            .background(fill, in: Circle())
    }

    private var symbol: String {
        switch kind {
        case .position: return "location.fill"
        case .transport: return "tram.fill"
        case .station: return "bicycle"
        default: return "mappin"
        }
    }

    private var fill: Color {
        switch kind {
        case .position: return .appAccent
        case .transport: return .appNeutral
        default: return .appError
        }
    }
}

// MARK: - Fiche du trajet

/// La fiche du trajet, posée en bas de la carte : l'arrivée et d'où l'on part, l'heure de départ et
/// d'arrivée, la station où prendre un vélo, le temps à vélo, la station où le rendre, la phrase qui dit
/// pourquoi d'autres stations plus proches ont été écartées, puis « Autres stations » et « Y aller à pied ».
struct VelovTripCard: View {
    @ObservedObject var trip: VelovTripViewModel
    let originEpochMs: Int64
    /// Sans prévision, seul un départ immédiat a un sens : le choix de l'heure disparaît.
    let forecastAvailable: Bool
    /// Ce que le départ compte : tous les vélos, une motorisation (les places comptent alors tous les vélos).
    let filter: VelovFilter
    let onOptions: () -> Void

    private var texts: VelovTripTexts { VelovTripTexts.shared }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            header
            timing
            if let plan = trip.plan {
                if let found = plan.trip {
                    legs(found)
                    if let note = found.note {
                        Text(note)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    actions(found)
                } else if let problem = plan.problem {
                    Text(problem)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            } else {
                ProgressView()
                    .frame(maxWidth: .infinity, minHeight: 120)
            }
        }
        .velovBottomCard()
    }

    /// L'arrivée en titre, d'où l'on part dessous ; les toucher rouvre la recherche.
    private var header: some View {
        HStack(alignment: .top, spacing: 12) {
            Button {
                trip.beginSearch()
            } label: {
                VStack(alignment: .leading, spacing: 2) {
                    Text(trip.to?.name ?? "")
                        .font(.title2.bold())
                        .foregroundStyle(.primary)
                        .lineLimit(2)
                    if let from = trip.from {
                        Text(texts.from(place: from))
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .multilineTextAlignment(.leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            VelovCloseButton(label: texts.CLOSE) { trip.close() }
        }
    }

    /// L'heure de départ, au choix quand la prévision existe, et l'heure d'arrivée estimée.
    private var timing: some View {
        HStack(spacing: 12) {
            let departure = texts.departure(originEpochMs: originEpochMs, step: trip.departureStep)
            if forecastAvailable {
                Menu {
                    ForEach(texts.departures(originEpochMs: originEpochMs), id: \.step) { option in
                        Button(option.label) { trip.selectDeparture(option.step) }
                    }
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "clock")
                        Text(departure)
                        Image(systemName: "chevron.down")
                            .font(.caption.weight(.bold))
                            .foregroundStyle(.secondary)
                    }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.primary)
                    .padding(.horizontal, 12)
                    .frame(height: 36)
                    .background(Color.appNeutralFill, in: Capsule())
                }
            } else {
                Text(departure)
                    .font(.subheadline.weight(.semibold))
            }
            if let arrival = trip.plan?.trip?.arrivalTime {
                Text(arrival)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }
        }
    }

    /// Prendre, rouler, rendre : chaque station avec son marqueur de carte.
    private func legs(_ found: VelovTrip) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            stop(found.departure, symbol: velovFilterSymbol(filter == .stands || filter == .all ? .mechanical : filter))
            Divider().padding(.leading, 52)
            HStack(spacing: 14) {
                Image(systemName: "bicycle")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(.secondary)
                    .frame(width: 38)
                Text(found.ride)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            Divider().padding(.leading, 52)
            stop(found.arrival, symbol: velovFilterSymbol(.stands))
        }
        .padding(14)
        .background(Color.appNeutralFill, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }

    private func stop(_ stop: VelovTripStop, symbol: String) -> some View {
        HStack(alignment: .top, spacing: 14) {
            Image(uiImage: MarkerImageCache.velovMarker(label: stop.label, availability: stop.availability, symbol: symbol))
                .frame(width: 38)
            VStack(alignment: .leading, spacing: 2) {
                Text(stop.title)
                    .font(.subheadline.weight(.semibold))
                Text(stop.detail)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .accessibilityElement(children: .combine)
    }

    private func actions(_ found: VelovTrip) -> some View {
        HStack(spacing: 12) {
            Button(action: onOptions) {
                Label(texts.OTHER_STATIONS, systemImage: "list.bullet")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
            Button {
                openWalkingDirections(to: found.departure.station)
            } label: {
                Label(texts.WALK_THERE, systemImage: "figure.walk")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
        }
        .font(.headline)
        .controlSize(.large)
        .tint(Color.appAccent)
    }
}

// MARK: - Autres stations

/// « Autres stations » : les stations proches du départ puis de l'arrivée, la plus proche d'abord, celle
/// du trajet cochée. En choisir une refait le trajet avec elle.
struct VelovTripOptionsView: View {
    let trip: VelovTrip
    let onDeparture: (VelovStation) -> Void
    let onArrival: (VelovStation) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section(VelovTripTexts.shared.TAKE_SECTION) {
                    ForEach(trip.departures, id: \.station.id) { option in
                        row(option) { onDeparture(option.station) }
                    }
                }
                Section(VelovTripTexts.shared.RETURN_SECTION) {
                    ForEach(trip.arrivals, id: \.station.id) { option in
                        row(option) { onArrival(option.station) }
                    }
                }
            }
            .navigationTitle(VelovTripTexts.shared.OTHER_STATIONS)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(VelovStationCard.shared.CLOSE) { dismiss() }.fontWeight(.semibold)
                }
            }
        }
    }

    private func row(_ option: VelovTripOption, choose: @escaping () -> Void) -> some View {
        Button {
            choose()
            dismiss()
        } label: {
            HStack(spacing: 12) {
                Image(uiImage: MarkerImageCache.velovDot(availability: option.availability))
                VStack(alignment: .leading, spacing: 2) {
                    Text(option.station.displayName)
                        .font(.body.weight(.semibold))
                        .foregroundStyle(.primary)
                    Text(option.detail)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                Spacer(minLength: 8)
                if option.chosen {
                    Image(systemName: "checkmark")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(Color.appAccent)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(option.chosen ? .isSelected : [])
    }
}
