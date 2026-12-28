import Shared
import SwiftUI

/// La fiche d'un arrêt touché sur la carte : une liste du système, une section par ligne, celles qu'on suit d'abord, avec le prochain passage dans chaque sens et le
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

    /// Relue chaque minute, pour les coupures qui commencent et les retours annoncés ; les délais, eux, avancent dans leur rangée.
    private var page: some View {
        TimelineView(.everyMinute) { context in
            page(nowEpoch: context.date.epochMs / 1000)
        }
    }

    private func page(nowEpoch: Int64) -> some View {
        let lines = model.sheet.lines(followed: followedLines)
        let stopCuts = stop.networkCuts(in: networkCuts, nowEpoch: nowEpoch)
        let equipment = stationNews.map { stop.equipment(in: $0, nowEpoch: nowEpoch) }
        return ScrollViewReader { list in
            VStack(spacing: 0) {
                header(liftAlert: equipment?.alert) { withAnimation { list.scrollTo(StopEquipmentCard.firstRow, anchor: .top) } }
                if lines.count >= Int(Shared.StopSheet.companion.LINES_WITH_SHORTCUTS) {
                    shortcuts(lines) { line in withAnimation { list.scrollTo(line.rows[0].group.key, anchor: .top) } }
                }
                List {
                    if let notice = model.sheet.notice {
                        StopNoticeView(notice: notice) { Task { await model.retry() } }
                            .listRowBackground(Color.clear)
                    }
                    Group {
                        ForEach(lines, id: \.line) { line in
                            LineBoardCard(
                                line: line, cuts: stopCuts, nowEpoch: nowEpoch,
                                onShowTimetable: { timetableRequest = request(for: $0.group) }, onLocate: locate
                            )
                        }
                        if let equipment, equipment.isAnythingOut { StopEquipmentCard(equipment: equipment) }
                        if model.sheet.notice == nil {
                            Section {
                                widgetButton
                            } footer: {
                                if let allClear = equipment?.allClear { Text(allClear) }
                            }
                        }
                    }
                    // Dans une feuille à mi-hauteur, le système met sinon un gris derrière les rangées, et tout s'y lit moins bien
                    .listRowBackground(Color(.secondarySystemGroupedBackground))
                }
                .listStyle(.insetGrouped)
                .listSectionSpacing(.compact)
                .contentMargins(.top, 8, for: .scrollContent)
            }
        }
    }

    /// Celle des sections d'une liste du système : le nom de l'arrêt s'aligne sur leur bord.
    private static let margin: CGFloat = 20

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
        .padding(.horizontal, Self.margin)
        .padding(.top, 22)
        .padding(.bottom, 8)
    }

    /// Les lignes de l'arrêt : toucher un badge mène à sa carte.
    private func shortcuts(_ lines: [StopLine], onSelect: @escaping (StopLine) -> Void) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 0) {
                ForEach(lines, id: \.line) { line in
                    Button { onSelect(line) } label: {
                        LineBadge(line: line.line, size: 13)
                            .padding(.horizontal, 3)
                            .padding(.vertical, 8)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(NetworkCuts.shared.lineName(line: line.line))
                }
            }
            // Le premier badge s'aligne sur le nom de l'arrêt, malgré la marge qui l'agrandit sous le doigt
            .padding(.horizontal, Self.margin - 3)
        }
    }

    /// Ajout de l'arrêt à un widget, en dernière rangée : l'essentiel de la fiche reste en haut.
    private var widgetButton: some View {
        Button {
            showWidgetSheet = true
        } label: {
            StopSheetRow {
                Image(systemName: "plus.rectangle.on.rectangle")
            } content: {
                Text("Ajouter au widget")
            }
            .foregroundStyle(Color.appAccent)
        }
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

/// Une rangée de la fiche d'un arrêt : son signe (badge de ligne ou pictogramme) dans une colonne de même largeur partout, et tous les textes
/// partent du même bord. Avec un très grand texte, le signe passe au-dessus et laisse toute la largeur.
struct StopSheetRow<Mark: View, Content: View>: View {
    @ViewBuilder let mark: Mark
    @ViewBuilder let content: Content
    @ScaledMetric(relativeTo: .body) private var markWidth: CGFloat = 46
    @Environment(\.dynamicTypeSize) private var textSize

    var body: some View {
        if textSize.isAccessibilitySize {
            VStack(alignment: .leading, spacing: 8) {
                mark
                content.frame(maxWidth: .infinity, alignment: .leading)
            }
        } else {
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                mark.frame(width: markWidth)
                content
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .alignmentGuide(.listRowSeparatorLeading) { $0[.leading] }
            }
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
