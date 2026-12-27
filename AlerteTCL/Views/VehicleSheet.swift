import Shared
import SwiftUI

/// La fiche d'un véhicule touché sur la carte : où il va et s'il est à l'heure, lui en 3D posé sur sa ligne, entre l'arrêt qu'il a derrière
/// lui et le prochain, la suite de son trajet, puis ce qu'on sait du véhicule (parité Android VehicleSheet).
struct VehicleSheet: View {
    /// Tel que la dernière position reçue le donne ; s'il quitte la carte, sa fiche garde la dernière connue.
    @State private var vehicle: Vehicle
    /// La fiche horaire de sa ligne dans son sens ; nulle tant qu'elle n'est pas lue, ou qu'il n'y en a pas.
    @State private var timetable: LineTimetable?
    private let liveViewModel: LiveVehiclesViewModel
    @Environment(\.dismiss) private var dismiss

    init(vehicle: Vehicle, liveViewModel: LiveVehiclesViewModel) {
        _vehicle = State(initialValue: vehicle)
        self.liveViewModel = liveViewModel
    }

    var body: some View {
        ScrollView {
            // L'en-tête défile avec le reste : en sautant, le véhicule passe devant
            VStack(alignment: .leading, spacing: 0) {
                VehicleHeading(vehicle: vehicle)
                journey
                if let number = vehicle.fleetNumber { AboutVehicle(fleetNumber: number) }
            }
            .padding(.top, 26)
            .padding(.bottom, 24)
        }
        .background(Color(.systemGroupedBackground))
        .overlay(alignment: .topTrailing) {
            CloseButton { dismiss() }
                // La fiche défile dessous
                .background(Color(.systemGroupedBackground), in: Circle())
                .padding(.top, 22)
                .padding(.trailing, 16)
        }
        .task {
            for await vehicles in liveViewModel.$vehicles.values {
                if let latest = vehicles.first(where: { $0.id == vehicle.id }) { vehicle = latest }
            }
        }
        .task(id: [vehicle.lineName, vehicle.direction]) { await readTimetable() }
    }

    /// Les heures d'arrivée ne changent qu'à la minute.
    private var journey: some View {
        TimelineView(.everyMinute) { context in
            let nowMs = context.date.epochMs
            let journey = VehicleJourney.companion.of(vehicle: vehicle.shared, timetable: timetable, nowEpochMs: nowMs)
            let lineColor = LineColorHelper.strokeColor(for: vehicle.lineName)
            VStack(alignment: .leading, spacing: 0) {
                JourneyScene(vehicle: vehicle, journey: journey, nowMs: nowMs, lineColor: lineColor)
                if journey.terminus != nil {
                    JourneyList(journey: journey, nowMs: nowMs, lineColor: lineColor)
                        .transition(.opacity)
                }
            }
        }
    }

    private func readTimetable() async {
        timetable = nil
        let asked = vehicle.shared
        await NetworkConfiguration.untilAnswered {
            do {
                let found = try await TimetableService.companion.shared.findForVehicle(vehicle: asked)
                guard !Task.isCancelled else { return false }
                withAnimation { timetable = found }
                return true
            } catch {
                return false
            }
        }
    }
}

/// Sa ligne et où il va, sa ponctualité et l'âge de sa position, relu chaque seconde.
private struct VehicleHeading: View {
    let vehicle: Vehicle

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                LineBadge(line: vehicle.lineName, size: 16)
                Text(vehicle.destination ?? NetworkCuts.shared.lineName(line: vehicle.lineName))
                    .font(.title2.weight(.bold))
            }
            TimelineView(.periodic(from: .now, by: 1)) { context in
                let known = vehicle.shared
                VStack(alignment: .leading, spacing: 6) {
                    Punctuality(vehicle: known, age: known.ageLine(nowEpochMs: context.date.epochMs))
                        .font(.subheadline)
                    if known.positionFreshness(nowEpochMs: context.date.epochMs) == .stale {
                        Text(VehicleTexts.shared.STALE)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .padding(.leading, 20)
        // À droite, la place de la croix
        .padding(.trailing, 60)
    }
}

// MARK: - Où il est

/// Le véhicule posé sur sa ligne : l'arrêt derrière lui à gauche, celui où il va à droite. Quand il en passe un, la ligne avance sous lui.
private struct JourneyScene: View {
    let vehicle: Vehicle
    let journey: VehicleJourney
    let nowMs: Int64
    let lineColor: Color
    /// Le trajet dessiné, et combien d'arrêts il a passés depuis l'ouverture : les deux changent ensemble.
    @State private var shown: VehicleJourney
    @State private var passed = 0
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    init(vehicle: Vehicle, journey: VehicleJourney, nowMs: Int64, lineColor: Color) {
        self.vehicle = vehicle
        self.journey = journey
        self.nowMs = nowMs
        self.lineColor = lineColor
        _shown = State(initialValue: journey)
    }

    var body: some View {
        let measures = JourneyTrack.companion
        VStack(spacing: measures.BELOW) {
            LiveVehicleView(model: vehicle.model, line: vehicle.lineName, destination: vehicle.destination)
                .padding(.top, measures.ABOVE)
                .padding(.bottom, measures.RAIL - measures.SUNK)
                .background(alignment: .bottom) {
                    JourneyRail(journey: shown, passed: passed, color: lineColor, position: Double(passed))
                        .offset(y: (TrackStop.ahead.size - measures.RAIL) / 2)
                }
            HStack(alignment: .top, spacing: 16) {
                if let last = shown.last {
                    // Celui d'où il va partir se lit comme un arrêt à venir
                    label(shown.lastTitle(nowEpochMs: nowMs), last, shown.hasLeft(nowEpochMs: nowMs) ? .secondary : .primary, .leading)
                }
                if let next = shown.next { label(shown.nextTitle(nowEpochMs: nowMs), next.name, .primary, .trailing) }
            }
            .contentTransition(.opacity)
            .padding(.horizontal, measures.MARGIN)
        }
        .onChange(of: journey) { _, latest in
            withAnimation(reduceMotion ? nil : .easeInOut(duration: measures.SLIDE_SECONDS)) {
                if latest.follows(before: shown) { passed += 1 }
                shown = latest
            }
        }
    }

    /// Un arrêt, sous son anneau.
    private func label(_ title: String, _ name: String, _ color: Color, _ side: HorizontalAlignment) -> some View {
        VStack(alignment: side, spacing: 1) {
            Text(title)
                .font(.footnote)
                .foregroundStyle(.secondary)
            Text(name)
                .font(.callout.weight(.semibold))
                .foregroundStyle(color)
        }
        .multilineTextAlignment(side == .leading ? .leading : .trailing)
        .frame(maxWidth: .infinity, alignment: Alignment(horizontal: side, vertical: .top))
        .accessibilityElement(children: .combine)
    }
}

/// La ligne sous le véhicule : pâle derrière lui, pleine devant ; le passage de l'une à l'autre se fait sous lui. Quand il vient de passer un
/// arrêt, `position` rejoint `passed` peu à peu, et la ligne avance d'autant.
private struct JourneyRail: View, Animatable {
    let journey: VehicleJourney
    let passed: Int
    let color: Color
    var position: Double

    var animatableData: Double {
        get { position }
        set { position = newValue }
    }

    var body: some View {
        Canvas { context, size in
            let track = JourneyTrack(width: size.width, journey: journey, slide: Double(passed) - position)
            let y = Double(size.height) / 2
            var shades = [
                Gradient.Stop(color: color.opacity(JourneyTrack.companion.PASSED), location: 0.46),
                Gradient.Stop(color: color, location: 0.54)
            ]
            if track.fadesAhead { shades += [Gradient.Stop(color: color, location: 0.75), Gradient.Stop(color: color.opacity(0), location: 1)] }
            context.stroke(
                .rail(from: CGPoint(x: track.start, y: y), to: CGPoint(x: track.end, y: y)),
                with: .linearGradient(Gradient(stops: shades), startPoint: .zero, endPoint: CGPoint(x: size.width, y: 0)),
                lineWidth: JourneyTrack.companion.RAIL
            )
            for ring in track.rings {
                context.drawTrackStop(at: CGPoint(x: ring.x, y: y), size: ring.size, border: ring.border, color: color, opacity: ring.opacity)
            }
        }
        .frame(height: TrackStop.ahead.size)
        .accessibilityHidden(true)
    }
}

// MARK: - Où il va

/// La suite de son trajet, jusqu'au bout de sa course ; quand il reste beaucoup d'arrêts, ceux du milieu sont repliés.
private struct JourneyList: View {
    let journey: VehicleJourney
    let nowMs: Int64
    let lineColor: Color
    @State private var isUnfolded = false

    var body: some View {
        SheetSection(title: VehicleJourney.companion.THEN, note: VehicleJourney.companion.ESTIMATED) {
            VStack(spacing: 0) {
                rows(journey.nearest)
                if isUnfolded {
                    rows(journey.folded)
                } else if !journey.folded.isEmpty {
                    Button { withAnimation { isUnfolded = true } } label: {
                        row(nil) {
                            Text(journey.foldedTitle)
                                .foregroundStyle(Color.appAccent)
                        }
                    }
                    .buttonStyle(.plain)
                }
                if let terminus = journey.terminus { row(terminus, .listedEnd) }
            }
        }
    }

    private func rows(_ stops: [JourneyStop]) -> some View {
        ForEach(Array(stops.enumerated()), id: \.offset) { _, stop in row(stop, .listed) }
    }

    private func row(_ stop: JourneyStop, _ kind: TrackStop) -> some View {
        row(kind) {
            Text(stop.name)
                .fontWeight(kind == .listedEnd ? .semibold : .regular)
                .padding(.vertical, 4)
            if let time = stop.time(nowEpochMs: nowMs) {
                Spacer(minLength: 0)
                Text(time)
                    .monospacedDigit()
                    .foregroundStyle(.secondary)
                    .layoutPriority(1)
            }
        }
        .accessibilityElement(children: .combine)
    }

    private func row(_ kind: TrackStop?, @ViewBuilder content: () -> some View) -> some View {
        HStack(spacing: 10) {
            ListedStop(stop: kind, color: lineColor, comesFrom: true, goesOn: kind != .listedEnd)
            content()
        }
        .font(.callout)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 14)
        .listedStop()
    }
}

// MARK: - Le véhicule

/// Son modèle, son numéro de parc et ses photos, à mesure que les deux sites qui les donnent répondent.
private struct AboutVehicle: View {
    let fleetNumber: String
    @State private var model: String?
    /// Nulles tant que Wikimedia n'a pas répondu.
    @State private var photos: [VehiclePhoto]?
    @State private var opened: VehiclePhoto?

    var body: some View {
        SheetSection(title: VehicleTexts.shared.ABOUT) {
            VStack(alignment: .leading, spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    if let model {
                        Text(model)
                            .font(.callout.weight(.semibold))
                    }
                    Text(VehicleTexts.shared.fleetNumber(number: fleetNumber))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                .padding(.horizontal, 16)
                if let photos, let model {
                    if photos.isEmpty {
                        Link(VehicleTexts.shared.PHOTOS, destination: .trusted(Shared.WikimediaService.companion.otherPhotosUrl(model: model)))
                            .font(.subheadline)
                            .foregroundStyle(Color.appAccent)
                            .padding(.horizontal, 16)
                    } else {
                        strip(photos)
                    }
                    Text(VehicleTexts.shared.sources(hasPhotos: !photos.isEmpty))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .padding(.horizontal, 16)
                }
            }
            .padding(.vertical, 13)
        }
        .task(id: fleetNumber) {
            guard let found = await BusTrackerService.shared.fetchVehicleModel(fleetNumber: fleetNumber) else { return }
            withAnimation { model = found }
            let urls = await WikimediaService.shared.fetchPhotos(for: found)
            withAnimation { photos = urls.map(VehiclePhoto.init) }
        }
        .fullScreenCover(item: $opened) { photo in
            VehiclePhotoView(photo: photo, contentMode: .fit)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .overlay(alignment: .topTrailing) {
                    CloseButton { opened = nil }
                        .padding(16)
                }
                .background(Color.black)
                .environment(\.colorScheme, .dark)
        }
    }

    /// Les photos sur une bande ; en toucher une la montre en grand.
    private func strip(_ photos: [VehiclePhoto]) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(spacing: 8) {
                ForEach(photos) { photo in
                    Button { opened = photo } label: {
                        VehiclePhotoView(photo: photo, contentMode: .fill)
                            .frame(width: 180, height: 112)
                            .background(Color.appNeutralFill)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
        }
    }
}

private struct VehiclePhoto: Identifiable {
    let url: URL
    var id: URL { url }
}

/// Une photo de Wikimedia, sur la bande ou en grand.
private struct VehiclePhotoView: View {
    let photo: VehiclePhoto
    let contentMode: ContentMode

    var body: some View {
        AsyncImage(url: photo.url) { phase in
            if let image = phase.image {
                image
                    .resizable()
                    .aspectRatio(contentMode: contentMode)
            } else if phase.error != nil {
                Image(systemName: "photo")
                    .foregroundStyle(.secondary)
            } else {
                ProgressView()
            }
        }
        .accessibilityLabel(VehicleTexts.shared.PHOTOS)
    }
}

/// Une partie de la fiche : son titre, ce que vaut ce qu'elle dit, et sa carte.
private struct SheetSection<Content: View>: View {
    let title: String
    var note: String? = nil
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline) {
                Text(title)
                    .fontWeight(.semibold)
                    .accessibilityAddTraits(.isHeader)
                Spacer(minLength: 8)
                if let note { Text(note) }
            }
            .font(.footnote)
            .foregroundStyle(.secondary)
            .padding(.horizontal, 20)
            content
                .frame(maxWidth: .infinity, alignment: .leading)
                .linesGroup()
        }
        .padding(.top, 20)
    }
}
