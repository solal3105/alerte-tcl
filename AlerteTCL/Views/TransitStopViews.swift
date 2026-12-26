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
    /// Fiche horaire connue : sans passage, on sait alors que rien n'est prévu.
    let timetableKnown: Bool
    /// Cadre la carte sur le véhicule du passage et l'arrêt.
    let onLocate: (ApproachingVehicle) -> Void
    var onShowOnMap: (() -> Void)? = nil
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
                if let onShowOnMap, let label = TransportMode.detectFromLine(line).shared.showOnMapLabel {
                    iconButton("map", label: label, action: onShowOnMap)
                }
                iconButton("calendar", label: "Tous les horaires", action: onShowTimetable)
            }
            if let first = board.first {
                HStack(alignment: .firstTextBaseline, spacing: 10) {
                    PassageHeadline(status: first, nowMs: nowMs, size: 30)
                        .layoutPriority(1)
                    if let detail = PassageTexts.shared.headlineDetail(board: board, nowEpochMs: nowMs, timeZoneId: StopApproach.shared.TIME_ZONE) {
                        Text(detail)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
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
                if let then = PassageTexts.shared.thenLine(board: board, timeZoneId: StopApproach.shared.TIME_ZONE) {
                    Text(then)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            } else {
                Text(PassageTexts.shared.noPassage(timetableKnown: timetableKnown))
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
        Text(status.headline(nowEpochMs: nowMs, timeZoneId: StopApproach.shared.TIME_ZONE))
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
            Image(systemName: "circle.fill")
                .font(.system(size: size * 0.32))
                .foregroundStyle(Color.appSuccess)
                .symbolEffect(.pulse)
                .accessibilityLabel("Suivi en direct")
        } else {
            Image(systemName: "clock")
                .font(.system(size: size * 0.5, weight: .semibold))
                .foregroundStyle(.secondary)
                .accessibilityLabel("Horaire prévu")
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
    /// Positions des véhicules, pour dire où est le bus de chaque passage (mises à jour toutes les 15 s).
    @ObservedObject var liveVM: LiveVehiclesViewModel
    /// Appelé quand l'utilisateur veut voir sur la carte les bus d'une ligne dans un sens
    /// (le parent applique le filtre et referme la fiche).
    var onFocus: ((StopLineFocus) -> Void)? = nil
    /// Appelé quand l'utilisateur touche le véhicule d'un passage (le parent le cadre avec l'arrêt).
    var onLocateVehicle: ((Vehicle) -> Void)? = nil
    /// Coupures du réseau : les horaires prévus pendant une coupure sont retirés et la carte du sens le dit.
    var networkCuts: NetworkCutsFile? = nil
    @Environment(\.dismiss) private var dismiss
    @State private var allPassages: [Passage] = []
    /// Les derniers reçus de chaque quai.
    @State private var passages: [Int32: [Passage]] = [:]
    /// Un groupe par ligne et par sens réel (module partagé) : le sens vient du quai du passage, le
    /// terminus du sens ; une rame qui s'arrête avant reste dans son sens. Les sens desservis sans
    /// passage annoncé sont présents aussi, vides, pour montrer la fiche horaire ; un sens qui ne fait
    /// qu'arriver ici (terminus) n'est pas affiché. Refaits par `regroup`, pas au dessin, qui revient chaque seconde.
    @State private var passageGroups: [PassageGroup] = []
    /// Vrai jusqu'à la première réponse : les suivantes remplacent les données en place, sans clignotement.
    @State private var isLoading = true
    @State private var showWidgetSheet = false
    /// Terminus par ligne et sens, pour déduire le sens d'une destination affichée.
    @State private var termini: [String: String] = [:]
    @State private var timetableRequest: StopTimetableRequest?
    /// Ce qu'on sait d'un sens une fois sa fiche horaire lue.
    private struct Direction {
        let timetable: LineTimetable
        /// La place de l'arrêt dans cette fiche.
        let stopIndexes: [KotlinInt]
        /// Les véhicules en route vers l'arrêt.
        let approaching: [ApproachingVehicle]
    }
    /// Les sens dont la fiche horaire est lue ; clé `PassageGroup.key`.
    @State private var directions: [String: Direction] = [:]
    /// Les fiches horaires arrivées depuis le dernier regroupement, demandées une fois par fiche ouverte.
    @State private var newTimetables: [String: LineTimetable] = [:]
    @State private var timetableLookups: Set<String> = []
    /// Les quais et les fiches horaires répondent chacun de leur côté, souvent au même instant : la fiche se redessine pour tous à la fois.
    @State private var regrouping = Throttle(interval: .milliseconds(200))

    /// Un choix par ligne et par sens pour les widgets : le quai qui sert ce sens, le terminus du sens.
    /// Les sens viennent des dessertes des quais, donc connus même sans passage annoncé.
    private var widgetOptions: [WidgetStop] {
        passageGroups.map { group in
            let stopId = group.stopId.map { Int(truncating: $0) } ?? Int(mergedStop.stops[0].id)
            return WidgetStop(stopId: stopId, stopName: mergedStop.nom, line: group.line, direction: group.terminus)
        }
    }

    private var stopIds: [KotlinInt] { mergedStop.stops.map { KotlinInt(value: $0.id) } }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    header

                    if isLoading {
                        loadingState
                    } else if passageGroups.isEmpty {
                        emptyState
                    } else {
                        boards
                        if !mergedStop.allLines.isEmpty {
                            widgetButton
                        }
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
                await loadAllPassages()
                #if DEBUG
                // Modes démo « horaires-arret » / « horaires-course » : ouvrir la fiche horaire de la première ligne.
                if ["horaires-arret", "horaires-course"].contains(DemoShowcase.current ?? ""), timetableRequest == nil, let group = passageGroups.first {
                    timetableRequest = timetableRequest(for: group)
                }
                #endif
                try? await Task.sleep(nanoseconds: 30_000_000_000)
            }
        }
        .task {
            termini = (try? await LineTermini.shared.all()) ?? [:]
            regroup()
        }
        // Nouvelles positions : les véhicules en route se recalculent dans chaque sens dont l'ordre des arrêts est connu.
        .onChange(of: liveVM.vehicles) { _, _ in directions = directions.mapValues { direction(by: $0.timetable) } }
        .sheet(isPresented: $showWidgetSheet) {
            AddToWidgetSheet(stopName: mergedStop.nom, options: widgetOptions)
        }
    }

    @MainActor
    private func loadAllPassages() async {
        // Charger les passages de TOUS les quais du groupe en parallèle, et afficher dès qu'un
        // quai a répondu : l'attente perçue est celle du plus rapide, pas du plus lent.
        await withTaskGroup(of: Void.self) { group in
            for stopId in mergedStop.stops.map(\.id) {
                group.addTask { @MainActor in
                    guard let received = try? await TransitStopService.companion.shared.fetchPassagesForStop(stopId: stopId) else { return }
                    passages[stopId] = received
                    let all = passages.values.joined().sorted { $0.heurepassage < $1.heurepassage }
                    guard all != allPassages else { return }
                    allPassages = all
                    regrouping(regroup)
                }
            }
        }
        // Tous ont répondu, sans aucun passage à montrer.
        if isLoading {
            regroup()
            isLoading = false
        }
    }

    /// Refait les groupes, quand les passages, les terminus ou les fiches horaires changent.
    private func regroup() {
        if !newTimetables.isEmpty {
            directions.merge(newTimetables.mapValues { direction(by: $0) }) { _, new in new }
            newTimetables = [:]
        }
        let dessertes = Dictionary(uniqueKeysWithValues: mergedStop.stops.map { (KotlinInt(value: $0.id), $0.desserte) })
        let known = StopPassages.shared.group(passages: allPassages, dessertes: dessertes, termini: termini)
        passageGroups = known.filter { group in
            guard group.passages.isEmpty, let timetable = directions[group.key]?.timetable else { return true }
            return !StopBoard.shared.isArrivalOnly(timetable: timetable, stopIds: stopIds, stopName: mergedStop.nom)
        }
        if !allPassages.isEmpty { isLoading = false }
        loadTimetables(for: known)
    }

    /// Charge l'ordre des arrêts de chaque ligne et sens connus (une seule requête par sens, gardée en cache).
    private func loadTimetables(for groups: [PassageGroup]) {
        for group in groups where !timetableLookups.contains(group.key) {
            timetableLookups.insert(group.key)
            Task { @MainActor in
                let timetable = try? await TimetableService.companion.shared.findForStopIds(
                    line: group.line, destination: group.terminus,
                    stopIds: stopIds,
                    stopName: mergedStop.nom, termini: termini
                )
                guard let timetable else { return }
                newTimetables[group.key] = timetable
                // Tant qu'aucun passage n'est là, rien n'est montré : elles attendent avec lui.
                if !isLoading { regrouping(regroup) }
            }
        }
    }

    private func direction(by timetable: LineTimetable) -> Direction {
        Direction(
            timetable: timetable,
            stopIndexes: timetable.stopIndexesForIds(stopIds: stopIds, stopName: mergedStop.nom),
            approaching: approaching(by: timetable)
        )
    }

    /// Véhicules en route vers l'arrêt dans le sens de cette fiche horaire.
    private func approaching(by timetable: LineTimetable) -> [ApproachingVehicle] {
        StopApproach.shared.approaching(
            vehicles: liveVM.vehicles.filter { $0.lineName == timetable.line }.map(\.shared), timetable: timetable,
            stopIds: stopIds, stopName: mergedStop.nom,
            nowEpochMs: Int64(Date().timeIntervalSince1970 * 1000), timeZoneId: StopApproach.shared.TIME_ZONE, limit: 3
        )
    }

    private func locate(_ approach: ApproachingVehicle) {
        guard let onLocateVehicle, let vehicle = liveVM.vehicles.first(where: { $0.id == approach.vehicle.id }) else { return }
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
                    if let commune = mergedStop.commune {
                        Text(commune)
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
                Task { await loadAllPassages() }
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
                ForEach(passageGroups, id: \.key) { group in
                    let direction = directions[group.key]
                    LineBoardCard(
                        board: StopBoard.shared.board(
                            group: group, approaching: direction?.approaching ?? [], timetable: direction?.timetable,
                            stopIndexes: direction?.stopIndexes ?? [], nowEpochMs: nowMs,
                            cutWindows: NetworkCuts.shared.windowsAt(cuts: stopCuts, line: group.line, directionCode: group.directionCode),
                            timeZoneId: StopApproach.shared.TIME_ZONE
                        ),
                        nowMs: nowMs,
                        cut: NetworkCuts.shared.noticeFor(cuts: stopCuts, line: group.line, directionCode: group.directionCode),
                        timetableKnown: direction != nil,
                        onLocate: locate,
                        onShowOnMap: onFocus == nil ? nil : { onFocus?(stopLineFocus(for: group)) },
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

    private var loadingState: some View {
        VStack(spacing: 12) {
            ProgressView()
                .scaleEffect(1.2)
            
            Text("Chargement des passages...")
                .font(.headline)
                .foregroundStyle(.secondary)
        }
        .padding(32)
        .frame(maxWidth: .infinity)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .shadow(color: .black.opacity(0.06), radius: 8, x: 0, y: 3)
    }
    
    private var emptyState: some View {
        VStack(spacing: 12) {
            Image(systemName: "clock.badge.questionmark")
                .font(.system(size: 40))
                .foregroundStyle(.secondary)
            
            Text("Aucune ligne connue")
                .font(.headline)
                .foregroundStyle(.secondary)
            
            Text("Nous ne savons pas encore quelles lignes passent ici. Réessayez dans un instant.")
                .font(.caption)
                .foregroundStyle(.tertiary)
                .multilineTextAlignment(.center)
        }
        .padding(32)
        .frame(maxWidth: .infinity)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .shadow(color: .black.opacity(0.06), radius: 8, x: 0, y: 3)
    }
}
