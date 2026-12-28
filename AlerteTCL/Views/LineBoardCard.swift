import Shared
import SwiftUI

/// Une ligne à l'arrêt : une section de la liste, une rangée par sens. Tout vient de `LineBoard` (`StopBoard`, module partagé).
struct LineBoardCard: View {
    let line: StopLine
    /// Les coupures qui touchent l'arrêt : celle qui vaut pour tous les sens ne se dit qu'une fois, en dernière rangée.
    let cuts: [NetworkCuts.StopCut]
    let nowEpoch: Int64
    let onShowTimetable: (StopRow) -> Void
    /// Cadre la carte sur le véhicule d'un passage et l'arrêt.
    let onLocate: (Shared.Vehicle) -> Void

    var body: some View {
        Section {
            ForEach(line.rows, id: \.group.key) { row in
                DirectionRow(row: row, cuts: cuts, onShowTimetable: { onShowTimetable(row) }, onLocate: onLocate)
                if let cut = line.cut(row: row, cuts: cuts) { CutNoticeRow(stopCut: cut, nowEpoch: nowEpoch) }
            }
            if let cut = line.cut(cuts: cuts) { CutNoticeRow(stopCut: cut, nowEpoch: nowEpoch) }
        }
    }
}

/// Un sens de la ligne : où elle va et, à droite, dans combien de temps (délai ou état, jamais une heure passée) ; dessous, ses heures en une
/// phrase, puis le véhicule qui vient quand on l'a reconnu. Toucher le haut ouvre tous ses horaires, toucher le véhicule le montre sur la
/// carte. Seule une rangée à l'écran se recalcule chaque seconde : un grand pôle en compte une quarantaine.
private struct DirectionRow: View {
    let row: StopRow
    let cuts: [NetworkCuts.StopCut]
    let onShowTimetable: () -> Void
    let onLocate: (Shared.Vehicle) -> Void

    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            let nowMs = context.date.epochMs
            let board = row.board(cuts: cuts, nowEpochMs: nowMs)
            StopSheetRow {
                LineBadge(line: row.group.line, size: 13)
            } content: {
                VStack(alignment: .leading, spacing: 12) {
                    Button(action: onShowTimetable) {
                        passages(board, nowMs: nowMs)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityHint("Ouvre tous les horaires")
                    if let first = board.first, let approach = first.approach {
                        ApproachRow(approach: approach, location: first.location, line: row.group.line, nowMs: nowMs) { onLocate(approach.vehicle) }
                    }
                }
            }
        }
    }

    private func passages(_ board: LineBoard, nowMs: Int64) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(board.terminus)
                    .font(.headline)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if let first = board.first { PassageHeadline(status: first, nowMs: nowMs, font: .title3.weight(.semibold)) }
                // Celui des listes du système, qui ne sait pas partager une rangée avec un second bouton
                Image(systemName: "chevron.forward")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.tertiary)
                    .accessibilityHidden(true)
            }
            if let note = board.first?.destinationNote { Text(note) }
            Text(PassageTexts.shared.hours(board: board, nowEpochMs: nowMs) ?? row.noPassage)
                .monospacedDigit()
        }
        .font(.subheadline)
        .multilineTextAlignment(.leading)
    }
}

/// Le gros texte d'un passage : un délai, un mot (« À l'approche ») ou une heure. Seul le point vert qui le précède dit que le véhicule est
/// suivi en direct. Le même rendu sert à la fiche d'arrêt et à la fiche horaire.
struct PassageHeadline: View {
    let status: PassageStatus
    let nowMs: Int64
    /// Celle d'un délai ou d'une heure ; un mot, plus long, s'écrit comme un titre de rangée.
    let font: Font

    var body: some View {
        let isLive = status.phase.isLive
        Text(status.headline(nowEpochMs: nowMs))
            .font(status.phase == .approaching ? .headline : font)
            .monospacedDigit()
            .lineLimit(1)
            .fixedSize()
            // Le point est posé devant le texte sans compter dans l'alignement : la ligne de base reste celle du texte
            .padding(.leading, isLive ? 16 : 0)
            .overlay(alignment: .leading) {
                if isLive {
                    LiveDot()
                        .frame(width: 9, height: 9)
                        .accessibilityElement()
                        .accessibilityLabel("Suivi en direct")
                }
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

// MARK: - Le véhicule qui vient

/// Le véhicule sur la voie, et ce qu'on sait de lui ; `location` dit la même chose à VoiceOver, avec le nom de l'arrêt.
private struct ApproachRow: View {
    let approach: ApproachingVehicle
    let location: String?
    let line: String
    let nowMs: Int64
    let onLocate: () -> Void

    var body: some View {
        Button(action: onLocate) {
            VStack(alignment: .leading, spacing: 8) {
                ApproachTrackView(
                    stopsBefore: approach.stopsBefore, model: VehicleModel.companion.of(vehicle: approach.vehicle),
                    lineColor: LineColorHelper.strokeColor(for: line)
                )
                HStack(spacing: 10) {
                    VehicleStatusLines(lead: approach.remaining, spokenLead: location, vehicle: approach.vehicle, nowMs: nowMs)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Image(systemName: "map")
                        .font(.body)
                        .foregroundStyle(Color.appAccent)
                        .accessibilityHidden(true)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityHint("Montre ce véhicule sur la carte")
    }
}

/// La voie qui mène à l'arrêt de l'usager, tout à droite, et le véhicule là où il en est. Il glisse d'un arrêt au suivant.
private struct ApproachTrackView: View {
    let stopsBefore: Int32
    let model: VehicleModel
    let lineColor: Color
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        GeometryReader { place in
            let track = ApproachTrack(width: place.size.width, stopsBefore: stopsBefore)
            ApproachDrawing(track: track, model: model, lineColor: lineColor, front: track.front)
                .animation(reduceMotion ? nil : .easeInOut(duration: JourneyTrack.companion.SLIDE_SECONDS), value: stopsBefore)
        }
        .frame(height: ApproachTrack.companion.HEIGHT)
        // La phrase qui suit dit la même chose
        .accessibilityHidden(true)
    }
}

/// La voie est pâle derrière le véhicule, dont l'avant est à `front` points du bord, pleine devant lui, et en pointillés là où des arrêts ne
/// sont pas dessinés.
private struct ApproachDrawing: View, Animatable {
    let track: ApproachTrack
    let model: VehicleModel
    let lineColor: Color
    var front: Double

    var animatableData: Double {
        get { front }
        set { front = newValue }
    }

    var body: some View {
        Canvas(renderer: draw)
            .overlay(alignment: .topLeading) {
                VehicleProfile(model: model)
                    .offset(x: front - ApproachTrack.companion.VEHICLE_WIDTH)
            }
    }

    private func draw(in context: inout GraphicsContext, size: CGSize) {
        let y = Double(size.height) - ApproachTrack.companion.AXIS
        let thickness = CGFloat(ApproachTrack.companion.RAIL)
        let passed = JourneyTrack.companion.PASSED
        let middle = front - ApproachTrack.companion.VEHICLE_WIDTH / 2
        let fade = Gradient(stops: [
            Gradient.Stop(color: lineColor.opacity(0), location: 0),
            Gradient.Stop(color: lineColor.opacity(passed), location: min(1, ApproachTrack.companion.FADE_IN / middle))
        ])
        context.stroke(
            .rail(from: CGPoint(x: 0, y: y), to: CGPoint(x: middle, y: y)),
            with: .linearGradient(fade, startPoint: .zero, endPoint: CGPoint(x: middle, y: 0)), lineWidth: thickness
        )
        let solidFrom = track.isCut ? track.stops[0].doubleValue : middle
        if track.isCut {
            context.stroke(
                .rail(from: CGPoint(x: middle, y: y), to: CGPoint(x: solidFrom, y: y)), with: .color(lineColor),
                style: StrokeStyle(lineWidth: thickness, dash: [thickness * 0.9])
            )
        }
        context.stroke(.rail(from: CGPoint(x: solidFrom, y: y), to: CGPoint(x: track.yours, y: y)), with: .color(lineColor), lineWidth: thickness)
        let before = TrackStop.beforeYours, yours = TrackStop.yours
        for x in track.stops.map(\.doubleValue) {
            context.drawTrackStop(at: CGPoint(x: x, y: y), size: before.size, border: before.border, color: lineColor, opacity: x < front ? passed : 1)
        }
        context.drawTrackStop(at: CGPoint(x: track.yours, y: y), size: yours.size, border: yours.border, color: lineColor)
    }
}

/// Où est un véhicule, `lead`, et dessous sa ponctualité et l'âge de sa position quand elle date. Carte d'un passage et bandeau d'un véhicule
/// touché sur la carte.
struct VehicleStatusLines: View {
    let lead: String?
    /// Ce que VoiceOver dit à la place de `lead`.
    var spokenLead: String? = nil
    let vehicle: Shared.Vehicle
    let nowMs: Int64

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            if let lead {
                Text(lead)
                    .accessibilityLabel(spokenLead ?? lead)
            }
            Punctuality(vehicle: vehicle, age: vehicle.stalenessLine(nowEpochMs: nowMs))
        }
        .font(.subheadline)
        .multilineTextAlignment(.leading)
    }
}

/// La ponctualité d'un véhicule, en orange seulement quand il s'écarte de l'horaire, puis l'`age` de sa position.
struct Punctuality: View {
    let vehicle: Shared.Vehicle
    let age: String?

    var body: some View {
        let punctuality = Text(vehicle.delayText)
            .fontWeight(vehicle.isOffSchedule ? .semibold : .regular)
            .foregroundStyle(vehicle.isOffSchedule ? Color.appWarning : Color.primary)
        // Une espace insécable : le point ne commence jamais une ligne
        let sentence = age.map { Text("\(punctuality)\u{00A0}· \($0)") } ?? punctuality
        sentence
            .monospacedDigit()
            .foregroundStyle(.secondary)
    }
}
