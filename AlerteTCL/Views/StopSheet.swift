import Shared
import SwiftUI

/// La fiche d'un arrêt touché sur la carte : une carte par ligne, celles qu'on suit d'abord, avec le prochain passage dans chaque sens et le
/// véhicule qui vient (parité Android StopSheet).
struct StopSheet: View {
    let stop: MergedStop
    /// Positions des véhicules, pour « où est mon bus » : `model` les reçoit, la fiche ne se redessine pas pour elles.
    let liveVM: LiveVehiclesViewModel
    /// Coupures du réseau : les horaires prévus pendant une coupure sont retirés et la carte de la ligne le dit.
    let networkCuts: NetworkCutsFile?
    let followedLines: [String]
    /// Montre sur la carte les véhicules d'une ligne dans un sens (le parent applique le filtre et referme la fiche).
    let onFocus: (StopLineFocus) -> Void
    /// Cadre la carte sur un véhicule en approche et l'arrêt.
    let onLocateVehicle: (Vehicle) -> Void
    @Environment(\.dismiss) private var dismiss
    @StateObject private var model: StopSheetModel
    @State private var stationNews: StationNews?
    @State private var showWidgetSheet = false
    @State private var timetableRequest: StopTimetableRequest?

    init(
        stop: MergedStop, liveVM: LiveVehiclesViewModel, networkCuts: NetworkCutsFile?, followedLines: [String],
        onFocus: @escaping (StopLineFocus) -> Void, onLocateVehicle: @escaping (Vehicle) -> Void
    ) {
        self.stop = stop
        self.liveVM = liveVM
        self.networkCuts = networkCuts
        self.followedLines = followedLines
        self.onFocus = onFocus
        self.onLocateVehicle = onLocateVehicle
        _model = StateObject(wrappedValue: StopSheetModel(stop: stop))
    }

    var body: some View {
        NavigationStack {
            page
                .background(Color(.systemGroupedBackground))
                // Son nom, en grand sur la page, est aussi celui du bouton qui y ramène
                .navigationTitle(stop.nom)
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(item: $timetableRequest) { request in
                    StopTimetableView(source: .request(request)) { onFocus(focus(on: request)) }
                }
        }
        .task {
            // Rafraîchit les passages toutes les 30 s tant que la fiche est ouverte (annulé automatiquement à sa fermeture).
            while !Task.isCancelled {
                await model.refresh()
                await NetworkConfiguration.pause(milliseconds: 30_000)
            }
        }
        .readsStationNews(into: $stationNews)
        .task { for await vehicles in liveVM.$vehicles.values { model.vehiclesMoved(vehicles) } }
        #if DEBUG
        .onReceive(model.$sheet) { sheet in
            // Modes démo « horaires-arret » / « horaires-course » : ouvrir la fiche horaire de la première ligne.
            guard ["horaires-arret", "horaires-course"].contains(DemoShowcase.current ?? ""), timetableRequest == nil, let row = sheet.rows.first else { return }
            timetableRequest = request(for: row.group)
        }
        #endif
        .sheet(isPresented: $showWidgetSheet) {
            AddToWidgetSheet(stopName: stop.nom, options: widgetOptions)
        }
    }

    private var page: some View {
        let lines = model.sheet.lines(followed: followedLines)
        let equipment = stationNews.map { stop.equipment(in: $0, nowEpoch: Int64(Date().timeIntervalSince1970)) }
        return ScrollViewReader { list in
            VStack(spacing: 0) {
                header(liftAlert: equipment?.alert) { withAnimation { list.scrollTo(Self.equipmentCard, anchor: .top) } }
                if lines.count >= Int(Shared.StopSheet.companion.LINES_WITH_SHORTCUTS) {
                    shortcuts(lines.map(\.line)) { line in withAnimation { list.scrollTo(line, anchor: .top) } }
                }
                ScrollView {
                    VStack(spacing: 10) {
                        if let notice = model.sheet.notice {
                            StopNoticeView(notice: notice) { Task { await model.retry() } }
                        } else {
                            cards(lines)
                        }
                        if let equipment, equipment.isAnythingOut {
                            StopEquipmentCard(equipment: equipment).id(Self.equipmentCard)
                        }
                        if model.sheet.notice == nil {
                            if let allClear = equipment?.allClear {
                                Text(allClear)
                                    .font(.footnote)
                                    .foregroundStyle(.secondary)
                                    .multilineTextAlignment(.center)
                                    .padding(.top, 6)
                            }
                            widgetButton
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 6)
                    .padding(.bottom, 24)
                }
            }
        }
    }

    private static let equipmentCard = "équipements"

    private func header(liftAlert: String?, onShowLifts: @escaping () -> Void) -> some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(stop.nom)
                    .font(.title2.weight(.bold))
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader)
                HStack(spacing: 6) {
                    if !stop.commune.isEmpty { Text(stop.commune) }
                    if stop.pmr && liftAlert == nil {
                        Image(systemName: "figure.roll")
                            .accessibilityLabel("Accessible en fauteuil roulant")
                    }
                }
                .font(.subheadline)
                .foregroundStyle(.secondary)
                if let liftAlert { StopLiftAlert(text: liftAlert, onShowDetails: onShowLifts) }
            }
            Spacer(minLength: 0)
            CloseButton { dismiss() }
        }
        .padding(.leading, 20)
        .padding(.trailing, 16)
        .padding(.top, 22)
        .padding(.bottom, 8)
    }

    /// Les lignes de l'arrêt : toucher un badge mène à sa carte.
    private func shortcuts(_ lines: [String], onSelect: @escaping (String) -> Void) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 0) {
                ForEach(lines, id: \.self) { line in
                    Button { onSelect(line) } label: {
                        LineBadge(line: line, size: 13)
                            .padding(.horizontal, 3)
                            .padding(.vertical, 8)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(NetworkCuts.shared.lineName(line: line))
                }
            }
            .padding(.horizontal, 17)
        }
    }

    /// Une carte par ligne, recalculée chaque seconde : aucun délai ne reste figé entre deux rafraîchissements. Seules celles qui sont à
    /// l'écran existent : un grand pôle en compte une vingtaine.
    private func cards(_ lines: [StopLine]) -> some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            let nowMs = context.date.epochMs
            let stopCuts = stop.networkCuts(in: networkCuts, nowEpoch: nowMs / 1000)
            LazyVStack(spacing: 10) {
                ForEach(lines, id: \.line) { line in
                    LineBoardCard(
                        line: line, cuts: stopCuts, nowMs: nowMs,
                        onShowTimetable: { timetableRequest = request(for: $0.group) }, onLocate: locate
                    )
                }
            }
        }
    }

    /// Ajout de l'arrêt à un widget, sous les passages et sans fond : l'essentiel de la fiche reste en haut.
    private var widgetButton: some View {
        Button {
            showWidgetSheet = true
        } label: {
            Label("Ajouter au widget", systemImage: "plus.rectangle.on.rectangle")
                .font(.subheadline.weight(.medium))
                .foregroundStyle(Color.appAccent)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func locate(_ approaching: Shared.Vehicle) {
        guard let vehicle = liveVM.vehicles.first(where: { $0.id == approaching.id }) else { return }
        onLocateVehicle(vehicle)
    }

    private func request(for group: PassageGroup) -> StopTimetableRequest {
        StopTimetableRequest(
            line: group.line, directionCode: group.directionCode, destination: group.terminus,
            stopIds: stop.stops.map { Int($0.id) }.sorted(), stopName: stop.nom
        )
    }

    private func focus(on request: StopTimetableRequest) -> StopLineFocus {
        StopLineFocus(
            line: request.line, direction: request.directionCode, destination: request.destination, stopName: stop.nom,
            latitude: stop.coordinate.latitude, longitude: stop.coordinate.longitude, vehicleId: nil, vehicleModel: nil
        )
    }

    /// Un choix par ligne et par sens pour les widgets : le quai qui sert ce sens, le terminus du sens.
    /// Les sens viennent des dessertes des quais, donc connus même sans passage annoncé.
    private var widgetOptions: [WidgetStop] {
        model.sheet.rows.map(\.group).map { group in
            let stopId = group.stopId.map { Int(truncating: $0) } ?? Int(stop.stops[0].id)
            return WidgetStop(stopId: stopId, stopName: stop.nom, line: group.line, direction: group.terminus)
        }
    }
}

/// Ce qui tient lieu de passages dans la fiche d'un arrêt : l'attente, ou la raison pour laquelle il n'y a rien à montrer.
private struct StopNoticeView: View {
    let notice: StopNotice
    let onRetry: () -> Void

    var body: some View {
        VStack(spacing: 10) {
            if let symbol {
                Image(systemName: symbol)
                    .font(.system(size: 36))
            } else {
                ProgressView()
            }
            Text(notice.title)
                .font(.subheadline.weight(.medium))
            if let detail = notice.detail {
                Text(detail)
                    .font(.footnote)
            }
            if notice == .failed {
                Button("Réessayer", action: onRetry)
                    .buttonStyle(.bordered)
                    .tint(Color.appAccent)
            }
        }
        .foregroundStyle(.secondary)
        .multilineTextAlignment(.center)
        .padding(28)
        .frame(maxWidth: .infinity)
    }

    /// Aucun pendant l'attente, qui montre une roue.
    private var symbol: String? {
        switch notice {
        case .failed: "wifi.exclamationmark"
        case .arrivalOnly: "figure.walk.arrival"
        case .noneAnnounced: "clock.badge.questionmark"
        default: nil
        }
    }
}
