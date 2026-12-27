import SwiftUI
import MapKit
import Shared

// MARK: - Line Badge (réutilisable)

struct LineBadge: View {
    let line: String
    var size: CGFloat = 11
    @ObservedObject private var palette = LinePaletteObserver.shared
    
    private var bgColor: Color {
        LineColorHelper.backgroundColor(for: line)
    }
    
    private var textColor: Color {
        LineColorHelper.textColor(for: line)
    }
    
    private var needsBorder: Bool {
        LineColorHelper.needsBorder(for: line)
    }
    
    var body: some View {
        Text(line)
            .lineBadgeFont(size: size, weight: .bold)
            .foregroundStyle(textColor)
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(bgColor)
            .clipShape(Capsule())
            .overlay(
                Capsule()
                    .stroke(Color.appNeutralBorder, lineWidth: needsBorder ? 1 : 0)
            )
            // Le texte voisin se raccourcit avant le numéro de ligne.
            .layoutPriority(1)
    }
}

/// Police d'un numéro de ligne (`LineBadge`, `LineSquareBadge`) : elle suit la taille du texte
/// choisie dans les réglages du téléphone, jusqu'au double, et le numéro tient toujours sur une ligne,
/// entier. Le badge s'élargit pour « C20EX » ; si la place manque vraiment, le texte rapetisse au lieu
/// d'être coupé (« C1 » pour « C13 » avec les plus grandes tailles de texte).
private struct LineBadgeFont: ViewModifier {
    /// Au-delà, le badge déborderait des cartes et des listes qui l'accueillent.
    private static let maxScale: CGFloat = 2

    let size: CGFloat
    let weight: Font.Weight
    @ScaledMetric(relativeTo: .body) private var scale: CGFloat = 1

    func body(content: Content) -> some View {
        content
            .font(.system(size: size * min(scale, Self.maxScale), weight: weight))
            .lineLimit(1)
            .minimumScaleFactor(0.4)
    }
}

extension View {
    func lineBadgeFont(size: CGFloat, weight: Font.Weight) -> some View {
        modifier(LineBadgeFont(size: size, weight: weight))
    }
}

// MARK: - Prochains passages : une carte par sens

/// Un sens d'une ligne à l'arrêt, en une carte : le prochain passage en gros (délai ou état, jamais une
/// heure passée), où est son véhicule sur une mini-ligne, puis « Ensuite … · dernier … ». Tout vient de
/// `LineBoard` (`StopBoard`, module partagé), recalculé chaque seconde avec `nowMs`.
struct LineBoardCard: View {
    let board: LineBoard
    let nowMs: Int64
    /// La ligne ne passe pas ici dans ce sens, maintenant ou plus tard aujourd'hui.
    var cut: NetworkCuts.StopCut? = nil
    /// Ce qui s'écrit quand aucun passage n'est à montrer.
    let noPassage: String
    /// Cadre la carte sur le véhicule du passage et l'arrêt.
    let onLocate: (ApproachingVehicle) -> Void
    let onShowOnMap: () -> Void
    let onShowTimetable: () -> Void

    private var line: String { board.group.line }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 10) {
                LineBadge(line: line, size: 14)
                Text(board.terminus)
                    .font(.system(size: 17, weight: .semibold))
                    .lineLimit(1)
                Spacer(minLength: 4)
                if let label = TransportMode.detectFromLine(line).shared.showOnMapLabel {
                    iconButton("map", label: label, action: onShowOnMap)
                }
                iconButton("calendar", label: "Tous les horaires", action: onShowTimetable)
            }
            if let first = board.first {
                HStack(alignment: .lastTextBaseline, spacing: 10) {
                    PassageHeadline(status: first, nowMs: nowMs, size: 30)
                        .layoutPriority(1)
                    if let detail = PassageTexts.shared.headlineDetail(board: board, nowEpochMs: nowMs) {
                        Text(detail)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .lineLimit(2)
                    }
                }
                if let approach = first.approach {
                    Button {
                        onLocate(approach)
                    } label: {
                        VStack(alignment: .leading, spacing: 6) {
                            MiniLine(
                                line: line,
                                stopsBefore: Int(approach.stopsBefore),
                                vehicle: VehicleModel.companion.of(vehicle: approach.vehicle)
                            )
                            VehicleStatusLines(lead: first.location, vehicle: approach.vehicle, nowMs: nowMs)
                        }
                        .padding(.trailing, 8)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityHint("Montre ce véhicule sur la carte")
                }
                if let then = PassageTexts.shared.thenLine(board: board) {
                    Text(then)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            } else {
                Text(noPassage)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            if let cut {
                Divider()
                CutNoticeRow(stopCut: cut, nowEpoch: nowMs / 1000)
                    .padding(.trailing, 8)
            }
        }
        .padding(.leading, 16)
        .padding(.trailing, 8)
        .padding(.vertical, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }

    /// Lien de la carte (voir sur la carte, tous les horaires) : un pictogramme à l'accent.
    private func iconButton(_ systemImage: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(Color.appAccent)
                .frame(width: 40, height: 40)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

/// Le gros texte d'un passage, précédé de sa source : point vert qui pulse pour le direct, horloge grise
/// pour l'horaire prévu. Le même rendu sert à la fiche d'arrêt et à la fiche horaire.
struct PassageHeadline: View {
    let status: PassageStatus
    let nowMs: Int64
    let size: CGFloat

    var body: some View {
        // La source est posée devant le texte sans compter dans l'alignement : la ligne de base reste celle du texte.
        Text(status.headline(nowEpochMs: nowMs))
            .font(.system(size: size, weight: .bold, design: .rounded))
            .monospacedDigit()
            .foregroundStyle(status.phase.isLive ? Color.primary : Color.secondary)
            .lineLimit(1)
            .padding(.leading, size * 0.75)
            .overlay(alignment: .leading) { source }
    }

    @ViewBuilder
    private var source: some View {
        if status.phase.isLive {
            LiveDot()
                .frame(width: size * 0.375, height: size * 0.375)
                .accessibilityElement()
                .accessibilityLabel("Suivi en direct")
        } else {
            Image(systemName: "clock")
                .font(.system(size: size * 0.5, weight: .semibold))
                .foregroundStyle(.secondary)
                .accessibilityLabel("Horaire prévu")
        }
    }
}

/// Le point vert du direct. Le système le fait battre à lui seul, à une quinzaine d'images par seconde : avec un effet de SwiftUI,
/// l'application y travaillait à chaque image tant qu'une fiche restait ouverte.
private struct LiveDot: UIViewRepresentable {
    func makeUIView(context: Context) -> DotView {
        let dot = DotView()
        dot.backgroundColor = UIColor(Color.appSuccess)
        return dot
    }

    func updateUIView(_ dot: DotView, context: Context) {}

    final class DotView: UIView {
        override func layoutSubviews() {
            super.layoutSubviews()
            layer.cornerRadius = bounds.height / 2
        }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            guard window != nil, !UIAccessibility.isReduceMotionEnabled else { return }
            let beat = CABasicAnimation(keyPath: "opacity")
            beat.toValue = 0.35
            beat.duration = 0.9
            beat.autoreverses = true
            beat.repeatCount = .infinity
            beat.timingFunction = CAMediaTimingFunction(name: .easeInEaseOut)
            beat.preferredFrameRateRange = CAFrameRateRange(minimum: 10, maximum: 30, preferred: 15)
            beat.isRemovedOnCompletion = false
            layer.add(beat, forKey: "battement")
        }
    }
}

/// Une phrase sur un véhicule, `lead` (où il est) puis sa ponctualité, en orange seulement quand il
/// s'écarte de l'horaire ; dessous, en gris, l'âge de sa position quand elle date. Carte d'un passage
/// et bandeau d'un véhicule touché sur la carte.
struct VehicleStatusLines: View {
    let lead: String?
    let vehicle: Shared.Vehicle
    let nowMs: Int64

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            sentence
                .font(.subheadline)
                .lineLimit(2)
            if let staleness = vehicle.stalenessLine(nowEpochMs: nowMs) {
                Text(staleness)
                    .font(.footnote)
                    .foregroundStyle(.tertiary)
            }
        }
    }

    private var sentence: Text {
        let punctuality = Text(vehicle.delayText)
            .fontWeight(vehicle.isOffSchedule ? .semibold : .regular)
            .foregroundStyle(vehicle.isOffSchedule ? Color.appWarning : Color.secondary)
        guard let lead else { return punctuality }
        // Une espace insécable : le point ne commence jamais une ligne
        return Text("\(lead)\u{00A0}· \(punctuality)")
    }
}

/// Où est le véhicule : les derniers arrêts avant celui de l'usager (le plus gros, à droite), le
/// véhicule devant le prochain qu'il dessert.
private struct MiniLine: View {
    /// Arrêts dessinés au plus ; au-delà, la ligne commence par « … ».
    private static let maxStops = 3

    let line: String
    let stopsBefore: Int
    let vehicle: VehicleModel

    private var color: Color { LineColorHelper.backgroundColor(for: line) }

    var body: some View {
        HStack(spacing: 0) {
            if stopsBefore > Self.maxStops {
                Text("…")
                    .foregroundStyle(.tertiary)
                    .padding(.trailing, 4)
            }
            VehicleProfile(model: vehicle, width: 50, height: 32)
            ForEach(0..<min(stopsBefore, Self.maxStops), id: \.self) { _ in
                segment
                Circle()
                    .strokeBorder(color, lineWidth: 2)
                    .frame(width: 9, height: 9)
            }
            segment
            Circle()
                .strokeBorder(color, lineWidth: 3.5)
                .frame(width: 14, height: 14)
        }
        .frame(height: 32)
        // La phrase qui suit dit la même chose.
        .accessibilityHidden(true)
    }

    private var segment: some View {
        Rectangle()
            .fill(color.opacity(0.45))
            .frame(maxWidth: .infinity)
            .frame(height: 3)
    }
}

// MARK: - Fiche d'un arrêt (passages de tous les quais fusionnés)

struct MergedStopDetailSheet: View {
    let mergedStop: MergedStop
    /// Positions des véhicules, pour dire où est le bus de chaque passage : `model` les reçoit, la fiche ne se redessine pas pour elles.
    let liveVM: LiveVehiclesViewModel
    /// Coupures du réseau : les horaires prévus pendant une coupure sont retirés et la carte du sens le dit.
    let networkCuts: NetworkCutsFile?
    /// Appelé quand l'utilisateur veut voir sur la carte les bus d'une ligne dans un sens
    /// (le parent applique le filtre et referme la fiche).
    let onFocus: (StopLineFocus) -> Void
    /// Appelé quand l'utilisateur touche le véhicule d'un passage (le parent le cadre avec l'arrêt).
    let onLocateVehicle: (Vehicle) -> Void
    @Environment(\.dismiss) private var dismiss
    @StateObject private var model: StopSheetModel
    @State private var showWidgetSheet = false
    @State private var timetableRequest: StopTimetableRequest?

    init(
        mergedStop: MergedStop, liveVM: LiveVehiclesViewModel, networkCuts: NetworkCutsFile?,
        onFocus: @escaping (StopLineFocus) -> Void, onLocateVehicle: @escaping (Vehicle) -> Void
    ) {
        self.mergedStop = mergedStop
        self.liveVM = liveVM
        self.networkCuts = networkCuts
        self.onFocus = onFocus
        self.onLocateVehicle = onLocateVehicle
        _model = StateObject(wrappedValue: StopSheetModel(stop: mergedStop))
    }

    /// Un choix par ligne et par sens pour les widgets : le quai qui sert ce sens, le terminus du sens.
    /// Les sens viennent des dessertes des quais, donc connus même sans passage annoncé.
    private var widgetOptions: [WidgetStop] {
        model.sheet.rows.map(\.group).map { group in
            let stopId = group.stopId.map { Int(truncating: $0) } ?? Int(mergedStop.stops[0].id)
            return WidgetStop(stopId: stopId, stopName: mergedStop.nom, line: group.line, direction: group.terminus)
        }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    header

                    if let notice = model.sheet.notice {
                        StopNoticeView(notice: notice) { Task { await model.retry() } }
                    } else {
                        boards
                        widgetButton
                    }
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 24)
            }
            .background(.ultraThinMaterial)
            .navigationTitle("")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") {
                        dismiss()
                    }
                    .fontWeight(.semibold)
                }
            }
            .navigationDestination(item: $timetableRequest) { request in
                StopTimetableView(source: .request(request))
            }
        }
        .task {
            // Rafraîchit les passages toutes les 30 s tant que la fiche est ouverte
            // (annulé automatiquement à la fermeture du sheet).
            while !Task.isCancelled {
                await model.refresh()
                await NetworkConfiguration.pause(milliseconds: 30_000)
            }
        }
        .task { for await vehicles in liveVM.$vehicles.values { model.vehiclesMoved(vehicles) } }
        #if DEBUG
        .onReceive(model.$sheet) { sheet in
            // Modes démo « horaires-arret » / « horaires-course » : ouvrir la fiche horaire de la première ligne.
            guard ["horaires-arret", "horaires-course"].contains(DemoShowcase.current ?? ""), timetableRequest == nil, let row = sheet.rows.first else { return }
            timetableRequest = timetableRequest(for: row.group)
        }
        #endif
        .sheet(isPresented: $showWidgetSheet) {
            AddToWidgetSheet(stopName: mergedStop.nom, options: widgetOptions)
        }
    }

    private func locate(_ approach: ApproachingVehicle) {
        guard let vehicle = liveVM.vehicles.first(where: { $0.id == approach.vehicle.id }) else { return }
        onLocateVehicle(vehicle)
    }

    private func stopLineFocus(for group: PassageGroup) -> StopLineFocus {
        StopLineFocus(
            line: group.line,
            direction: group.directionCode,
            destination: group.terminus,
            stopName: mergedStop.nom,
            latitude: mergedStop.coordinate.latitude,
            longitude: mergedStop.coordinate.longitude,
            vehicleId: nil,
            vehicleModel: nil
        )
    }

    private func timetableRequest(for group: PassageGroup) -> StopTimetableRequest {
        StopTimetableRequest(
            line: group.line,
            directionCode: group.directionCode,
            destination: group.terminus,
            stopIds: mergedStop.stops.map { Int($0.id) }.sorted(),
            stopName: mergedStop.nom
        )
    }

    /// En-tête sur une ligne : le premier passage reste visible sans défiler.
    private var header: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(mergedStop.nom)
                    .font(.title3.weight(.bold))
                    .lineLimit(2)
                HStack(spacing: 6) {
                    if !mergedStop.commune.isEmpty {
                        Text(mergedStop.commune)
                    }
                    if mergedStop.pmr {
                        Image(systemName: "figure.roll")
                            .accessibilityLabel("Accessible PMR")
                    }
                }
                .font(.subheadline)
                .foregroundStyle(.secondary)
            }
            Spacer(minLength: 8)
            Button {
                Task { await model.refresh() }
            } label: {
                Image(systemName: "arrow.clockwise")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(Color.appAccent)
                    .frame(width: 40, height: 40)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Rafraîchir les passages")
        }
    }

    /// Une carte par ligne et sens, recalculée chaque seconde : aucun délai ne reste figé entre deux rafraîchissements. Seules celles qui sont à
    /// l'écran existent : un grand pôle en compte une trentaine.
    private var boards: some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            let nowMs = Int64(context.date.timeIntervalSince1970 * 1000)
            let stopCuts = mergedStop.networkCuts(in: networkCuts, nowEpoch: nowMs / 1000)
            LazyVStack(spacing: 10) {
                ForEach(model.sheet.rows, id: \.group.key) { row in
                    let group = row.group
                    LineBoardCard(
                        board: row.board(cuts: stopCuts, nowEpochMs: nowMs),
                        nowMs: nowMs,
                        cut: NetworkCuts.shared.noticeFor(cuts: stopCuts, line: group.line, directionCode: group.directionCode),
                        noPassage: row.noPassage,
                        onLocate: locate,
                        onShowOnMap: { onFocus(stopLineFocus(for: group)) },
                        onShowTimetable: { timetableRequest = timetableRequest(for: group) }
                    )
                }
            }
        }
    }

    /// Ajout de l'arrêt à un widget, sous les passages : l'essentiel de la fiche reste en haut.
    private var widgetButton: some View {
        Button {
            showWidgetSheet = true
        } label: {
            Label("Ajouter au widget", systemImage: "plus.rectangle.on.rectangle")
                .font(.subheadline.weight(.semibold))
                .frame(maxWidth: .infinity)
                .padding(.vertical, 6)
        }
        .buttonStyle(.bordered)
        .tint(Color.appAccent)
        .padding(.top, 4)
    }
}

/// Ce qui tient lieu de passages dans la fiche d'un arrêt : l'attente, ou la raison pour laquelle il n'y a rien à montrer.
private struct StopNoticeView: View {
    let notice: StopNotice
    let onRetry: () -> Void

    var body: some View {
        VStack(spacing: 12) {
            if let symbol {
                Image(systemName: symbol)
                    .font(.system(size: 40))
                    .foregroundStyle(.secondary)
            } else {
                ProgressView()
                    .scaleEffect(1.2)
            }
            Text(notice.title)
                .font(.headline)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
            if let detail = notice.detail {
                Text(detail)
                    .font(.caption)
                    .foregroundStyle(.tertiary)
                    .multilineTextAlignment(.center)
            }
            if notice == .failed {
                Button("Réessayer", action: onRetry)
                    .buttonStyle(.bordered)
                    .tint(Color.appAccent)
            }
        }
        .padding(32)
        .frame(maxWidth: .infinity)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .shadow(color: .black.opacity(0.06), radius: 8, x: 0, y: 3)
    }

    /// Aucun pendant l'attente, qui montre une roue.
    private var symbol: String? {
        switch notice {
        case .failed: return "wifi.exclamationmark"
        case .arrivalOnly: return "figure.walk.arrival"
        case .noneAnnounced: return "clock.badge.questionmark"
        default: return nil
        }
    }
}
