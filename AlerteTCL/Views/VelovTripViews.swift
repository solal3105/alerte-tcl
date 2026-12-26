import SwiftUI
import Shared

// MARK: - Trajet Vélo'v : recherche et fiche du trajet
//
// Tout ce qui s'écrit et se choisit vient du module partagé (`VelovTripSearch`, `VelovTripTexts`,
// `VelovTrip`) ; ces vues ne font que dessiner l'état de `VelovTripViewModel`.

/// « Où allez-vous ? » : le départ et l'arrivée, l'un sous l'autre, et ce que le texte tapé trouve, les
/// lieux de la recherche d'adresses d'abord, les stations Vélo'v ensuite.
struct VelovTripSearchView: View {
    @ObservedObject var trip: VelovTripViewModel
    @ObservedObject var results: VelovTripSearchResults
    @FocusState private var focused: VelovTripField?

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
                if !results.places.isEmpty {
                    Section(search.PLACES) {
                        ForEach(Array(results.places.enumerated()), id: \.offset) { _, place in
                            VelovPlaceRow(place: place, detail: search.detail(place: place, from: trip.here, station: nil)) {
                                trip.choose(place)
                            }
                        }
                    }
                }
                if !results.stations.isEmpty {
                    Section(search.STATIONS) {
                        ForEach(results.stations) { station in
                            let place = VelovPlace.companion.station(station: station)
                            VelovPlaceRow(place: place, detail: search.detail(place: place, from: trip.here, station: station)) {
                                trip.choose(place)
                            }
                        }
                    }
                }
                if message == search.NOTHING_FOUND {
                    NothingFound(text: search.NOTHING_FOUND)
                        .listRowBackground(Color.clear)
                } else if let message {
                    Section {
                        Text(message)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                } else if results.isLooking && results.places.isEmpty {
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
    private func field(_ field: VelovTripField) -> some View {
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
                TextField(placeholder, text: Binding(get: { results.query }, set: { trip.updateQuery($0) }))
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
        if trip.field == .from, trip.from == nil, trip.myPosition == nil, results.query.isEmpty { return search.NO_POSITION }
        if results.searchFailed { return search.SEARCH_FAILED }
        let typed = results.query.trimmingCharacters(in: .whitespacesAndNewlines)
        if typed.count >= Int(search.MIN_QUERY_LENGTH), !results.isLooking, results.places.isEmpty, results.stations.isEmpty {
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

/// La fiche du trajet, posée en bas de la carte : l'arrivée et d'où l'on part, la barre d'heure du départ
/// (quand la prévision existe), l'heure d'arrivée, puis une vue par bout du trajet, « Départ » et
/// « Arrivée ». Chacune dit en une phrase l'état des stations proches à l'heure où l'on y sera et liste la
/// station retenue puis les plus proches ; en toucher une la choisit. La carte montre la même zone.
struct VelovTripCard: View {
    @ObservedObject var trip: VelovTripViewModel
    let originEpochMs: Int64
    /// Sans prévision, seul un départ immédiat a un sens : la barre d'heure disparaît.
    let forecastAvailable: Bool
    /// Ce que le départ compte : tous les vélos, une motorisation (les places comptent alors tous les vélos).
    let filter: VelovFilter
    @Binding var zone: VelovTripZone

    private var texts: VelovTripTexts { VelovTripTexts.shared }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            header
            if forecastAvailable {
                VStack(alignment: .leading, spacing: 6) {
                    Text(texts.LEAVE_AT)
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(.secondary)
                    VelovTimeBar(originEpochMs: originEpochMs, step: trip.departureStep, framed: false) {
                        trip.selectDeparture($0)
                    }
                }
            }
            if let plan = trip.plan {
                if let found = plan.trip {
                    Text(found.timing)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                    Picker(texts.zone(zone: zone), selection: $zone) {
                        Text(texts.zone(zone: .departure)).tag(VelovTripZone.departure)
                        Text(texts.zone(zone: .arrival)).tag(VelovTripZone.arrival)
                    }
                    .pickerStyle(.segmented)
                    end(found.end(zone: zone))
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

    /// Un bout du trajet : le bilan de ses stations, la retenue puis les plus proches, et pourquoi les plus
    /// proches ont été écartées.
    private func end(_ end: VelovTripEnd) -> some View {
        let symbol = velovFilterSymbol(texts.symbol(zone: zone, filter: filter))
        return VStack(alignment: .leading, spacing: 10) {
            Text(end.summary)
                .font(.subheadline.weight(.semibold))
                .fixedSize(horizontal: false, vertical: true)
            VStack(spacing: 0) {
                ForEach(Array(end.listed.enumerated()), id: \.element.station.id) { index, option in
                    if index > 0 { Divider().padding(.leading, 52) }
                    row(option, symbol: symbol)
                }
            }
            .padding(.horizontal, 12)
            .background(Color.appNeutralFill, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            if let note = end.note {
                Text(note)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func row(_ option: VelovTripOption, symbol: String) -> some View {
        Button {
            trip.choose(option.station, in: zone)
        } label: {
            HStack(spacing: 14) {
                Image(uiImage: MarkerImageCache.velovMarker(label: option.label, availability: option.availability, symbol: symbol))
                    .frame(width: 38)
                VStack(alignment: .leading, spacing: 2) {
                    Text(option.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                        .lineLimit(1)
                    Text(option.detail)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                if option.chosen {
                    Image(systemName: "checkmark")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(Color.appAccent)
                }
            }
            .padding(.vertical, 10)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(option.chosen ? .isSelected : [])
    }
}
