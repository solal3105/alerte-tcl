import SwiftUI
import Shared

// MARK: - Coupures du réseau : briques de la page d'une ligne et des repères de la carte
//
// Tout ce qui est écrit ou décidé ici vient de `NetworkCuts` (module partagé) : ces vues ne font que
// dessiner. Règles dans DESIGN.md (« Coupures du réseau »). La carte est dans `NetworkCutsMapLayer`.

/// « Voir sur la carte » d'une coupure annoncée : la carte Transport la montre comme elle sera.
/// Absent (nil) hors de la carte Transport, et le bouton n'apparaît pas.
private struct ShowNetworkCutKey: EnvironmentKey {
    static let defaultValue: ((NetworkCut) -> Void)? = nil
}

extension EnvironmentValues {
    var showNetworkCut: ((NetworkCut) -> Void)? {
        get { self[ShowNetworkCutKey.self] }
        set { self[ShowNetworkCutKey.self] = newValue }
    }
}

extension MergedStop {
    /// Ses lignes coupées ici, maintenant ou plus tard aujourd'hui.
    func networkCuts(in file: NetworkCutsFile?, nowEpoch: Int64) -> [NetworkCuts.StopCut] {
        guard let file else { return [] }
        return NetworkCuts.shared.stopCuts(
            file: file, name: nom, position: coordinate.latLng,
            lines: allLines, nowEpoch: nowEpoch
        )
    }
}

/// Phrase d'une carte de passages quand la ligne ne passe pas ici, maintenant ou ce soir.
struct CutNoticeRow: View {
    let stopCut: NetworkCuts.StopCut
    let nowEpoch: Int64

    var body: some View {
        let now = stopCut.timing.phase == .now
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: now ? "minus.circle.fill" : "clock.fill")
                .font(.subheadline)
                .foregroundStyle(now ? Color.appError : Color.appWarning)
            Text(NetworkCuts.shared.stopNotice(stopCut: stopCut, nowEpoch: nowEpoch))
                .font(.subheadline)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

// MARK: - Fiche de ligne

/// Bloc d'une coupure dans la page d'une ligne : son état, ce qui ne circule pas et jusqu'à quand, où
/// sur un petit schéma, et le message de TCL.
struct CutLineBlockView: View {
    let block: NetworkCuts.LineBlock
    /// Le véhicule de la ligne est à côté : la première des coupures en cours.
    let hasVehicle: Bool
    /// « Voir sur la carte » : seulement pour une coupure à venir (celle en cours est déjà sur la carte).
    var onShowOnMap: (() -> Void)? = nil

    private var isNow: Bool { block.phase == .now }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if hasVehicle {
                LineNews(line: block.cut.ligne, isDisrupted: true) { news }
            } else {
                news
            }
            if let note = block.note {
                Label(note, systemImage: "exclamationmark.triangle")
                    .font(.footnote)
                    .foregroundStyle(Color.appWarning)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if !block.diagram.isEmpty {
                CutDiagram(stops: block.diagram, line: block.cut.ligne, isNow: isNow)
                    .padding(.top, 8)
            }
            if !block.cut.message.isEmpty {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Message de TCL")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(.secondary)
                    ExpandableMessage(text: block.cut.message)
                }
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color.appNeutralFill, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .padding(.top, 6)
            }
            if let onShowOnMap {
                Button(action: onShowOnMap) {
                    Label("Voir sur la carte", systemImage: "map")
                        .font(.subheadline.weight(.semibold))
                }
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
                .tint(Color.appAccent)
                .frame(maxWidth: .infinity)
                .padding(.top, 6)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }

    /// L'état de la ligne, ce qui ne circule pas et jusqu'à quand.
    private var news: some View {
        VStack(alignment: .leading, spacing: 8) {
            LineStatusTitle(sign: block.sign, title: block.status ?? "Coupure annoncée")
            Text(block.headline)
                .font(.body)
                .fixedSize(horizontal: false, vertical: true)
            if let detail = block.detail {
                Text(detail)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}

/// Schéma de la ligne : arrêts desservis en anneaux à la couleur de la ligne, tronçon coupé en
/// pointillé gris et arrêts barrés quand c'est maintenant, en tirets à sa couleur quand c'est à venir.
private struct CutDiagram: View {
    let stops: [NetworkCuts.DiagramStop]
    let line: String
    let isNow: Bool

    private static let height: CGFloat = 64
    private static let rowY: CGFloat = 10

    var body: some View {
        GeometryReader { geo in
            let xs = positions(width: geo.size.width)
            let lineColor = LineColorHelper.backgroundColor(for: line)
            ZStack(alignment: .topLeading) {
                ForEach(Array(stops.dropLast().enumerated()), id: \.offset) { i, stop in
                    segment(from: xs[i], to: xs[i + 1], stop: stop, lineColor: lineColor)
                }
                ForEach(Array(stops.enumerated()), id: \.offset) { i, stop in
                    node(stop, lineColor: lineColor)
                        .position(x: xs[i], y: Self.rowY)
                    let labelWidth = geo.size.width / CGFloat(stops.count)
                    Text(stop.name)
                        .font(.caption.weight(stop.bound ? .semibold : .regular))
                        .foregroundStyle(stop.cut && isNow ? Color.secondary : Color.primary)
                        .multilineTextAlignment(.center)
                        .lineLimit(2)
                        .frame(width: labelWidth)
                        .position(x: min(max(xs[i], labelWidth / 2), geo.size.width - labelWidth / 2), y: Self.rowY + 30)
                }
            }
        }
        .frame(height: Self.height)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(stops.map(\.name).joined(separator: ", "))
    }

    private func positions(width: CGFloat) -> [CGFloat] {
        let inset: CGFloat = 12
        guard stops.count > 1 else { return [width / 2] }
        let step = (width - 2 * inset) / CGFloat(stops.count - 1)
        return stops.indices.map { inset + CGFloat($0) * step }
    }

    @ViewBuilder
    private func segment(from a: CGFloat, to b: CGFloat, stop: NetworkCuts.DiagramStop, lineColor: Color) -> some View {
        let gap: CGFloat = stop.gapAfter ? 18 : 0
        let mid = (a + b) / 2
        let style: StrokeStyle = !stop.cutAfter
            ? StrokeStyle(lineWidth: 4, lineCap: .round)
            : isNow
                ? StrokeStyle(lineWidth: 3, lineCap: .round, dash: [0.1, 7])
                : StrokeStyle(lineWidth: 4, lineCap: .butt, dash: [7, 5])
        let color = stop.cutAfter && isNow ? Color.appCutTrace : lineColor
        Path { p in
            p.move(to: CGPoint(x: a, y: Self.rowY)); p.addLine(to: CGPoint(x: mid - gap / 2, y: Self.rowY))
            p.move(to: CGPoint(x: mid + gap / 2, y: Self.rowY)); p.addLine(to: CGPoint(x: b, y: Self.rowY))
        }
        .stroke(color, style: style)
        if stop.gapAfter {
            Text("…")
                .font(.caption)
                .foregroundStyle(.secondary)
                .position(x: mid, y: Self.rowY - 2)
        }
    }

    @ViewBuilder
    private func node(_ stop: NetworkCuts.DiagramStop, lineColor: Color) -> some View {
        if stop.cut && isNow {
            Image(systemName: "xmark.circle")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(.secondary)
                .background(Circle().fill(Color(.secondarySystemGroupedBackground)))
        } else {
            let size: CGFloat = stop.bound ? 18 : 13
            Circle()
                .fill(Color(.secondarySystemGroupedBackground))
                .overlay(Circle().strokeBorder(lineColor, lineWidth: 3))
                .frame(width: size, height: size)
        }
    }
}

// MARK: - Repères de la carte

/// Badge carré d'une ligne sur un repère de coupure et dans sa feuille : plus compact que `LineBadge`,
/// il reste lisible posé sur le plan. Dimensions dans `MapStyle` (module partagé), les mêmes sur Android.
struct CutMarkerBadge: View {
    let line: String
    var height: CGFloat = CGFloat(MapStyle.shared.CUT_MARKER_BADGE)

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: height * 0.2, style: .continuous)
        Text(line)
            .font(.system(size: height * CGFloat(MapStyle.shared.cutMarkerFontScale(line: line)), weight: .heavy))
            .lineLimit(1)
            .minimumScaleFactor(0.5)
            .foregroundStyle(LineColorHelper.textColor(for: line))
            .frame(width: CGFloat(MapStyle.shared.cutMarkerBadgeWidth(line: line, height: Double(height))), height: height)
            .background(LineColorHelper.backgroundColor(for: line), in: shape)
            .overlay { if LineColorHelper.needsBorder(for: line) { shape.strokeBorder(Color.appNeutralBorder, lineWidth: 1) } }
    }
}

/// Signe d'un repère : rond rouge barré (ne circule pas), rond orange « ! » (perturbé sans qu'on sache
/// où ni quand), rond orange à l'horloge (coupé plus tard dans la journée), cerclé pour se détacher.
struct CutSignDot: View {
    let sign: NetworkCuts.Sign
    var diameter: CGFloat = CGFloat(MapStyle.shared.CUT_MARKER_SIGN)

    var body: some View {
        Circle()
            .fill(sign == .stopped ? Color.appError : Color.appWarning)
            .overlay { glyph.fill(.white) }
            .frame(width: diameter, height: diameter)
            .padding(CGFloat(MapStyle.shared.CUT_MARKER_RING))
            .background(Color.appCutMarkerRing, in: Circle())
    }

    /// Le dessin blanc du signe, dans un carré de côté [diameter].
    private var glyph: Path {
        let d = diameter
        if sign == .stopped {
            return Path(roundedRect: CGRect(x: d * 0.275, y: d * 0.44, width: d * 0.45, height: d * 0.125), cornerRadius: d * 0.06)
        }
        if sign == .later {
            var hands = Path()
            hands.move(to: CGPoint(x: d * 0.5, y: d * 0.3))
            hands.addLine(to: CGPoint(x: d * 0.5, y: d * 0.52))
            hands.addLine(to: CGPoint(x: d * 0.66, y: d * 0.61))
            return hands.strokedPath(StrokeStyle(lineWidth: d * 0.13, lineCap: .round, lineJoin: .round))
        }
        var bang = Path(roundedRect: CGRect(x: d * 0.445, y: d * 0.2, width: d * 0.11, height: d * 0.34), cornerRadius: d * 0.055)
        bang.addEllipse(in: CGRect(x: d * 0.44, y: d * 0.63, width: d * 0.12, height: d * 0.12))
        return bang
    }
}

/// Repère d'une coupure sur la carte : le badge de la ligne et son signe en haut à droite, ou, pour
/// plusieurs lignes au même endroit, deux badges et « +N » dans une même pastille. Rendu en image par
/// `NetworkCutsMapLayer` ; la marge autour garde le centre de l'image au centre des badges.
struct CutMarkerView: View {
    let marker: NetworkCuts.CutMarker

    private var ring: CGFloat { CGFloat(MapStyle.shared.CUT_MARKER_RING) }
    private var overflow: CGFloat { CGFloat(MapStyle.shared.CUT_MARKER_SIGN_OVERFLOW) }

    var body: some View {
        HStack(spacing: ring) {
            ForEach(marker.badges, id: \.self) { CutMarkerBadge(line: $0) }
            if marker.more > 0 {
                Text("+\(marker.more)")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(.primary)
                    .padding(.horizontal, 5)
                    .frame(minWidth: CGFloat(MapStyle.shared.CUT_MARKER_BADGE), minHeight: CGFloat(MapStyle.shared.CUT_MARKER_BADGE))
                    .background(Color.appNeutralFill, in: RoundedRectangle(cornerRadius: 5, style: .continuous))
            }
        }
        .padding(ring)
        .background(Color.appCutMarkerRing, in: RoundedRectangle(cornerRadius: 7, style: .continuous))
        .overlay(alignment: .topTrailing) { CutSignDot(sign: marker.sign).offset(x: overflow, y: -overflow) }
        .compositingGroup()
        .shadow(color: .black.opacity(0.3), radius: 2, y: 1.5)
        .padding(overflow + 6)
    }
}

/// Repère groupé touché, présenté dans une feuille.
struct CutMarkerSelection: Identifiable {
    let marker: NetworkCuts.CutMarker
    var id: String { marker.key }
}

/// Repère d'une seule ligne touché : la page de cette ligne, présentée dans une feuille.
struct CutLineSelection: Identifiable {
    let line: String
    var id: String { line }
}

/// Feuille d'un repère où passent plusieurs lignes : la cause quand TCL la donne, puis chaque ligne avec
/// ce qui ne roule pas et jusqu'à quand. Toucher une ligne ouvre sa page dans la même feuille.
struct CutMarkerSheet: View {
    let marker: NetworkCuts.CutMarker
    let nowEpoch: Int64

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                if let cause = NetworkCuts.shared.markerCause(marker: marker) {
                    Text(cause)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.horizontal, 20)
                        .padding(.top, 8)
                        .padding(.bottom, 4)
                }
                LinesGroup(NetworkCuts.shared.markerRows(marker: marker, nowEpoch: nowEpoch)) { row in
                    NavigationLink(value: LinesRoute.line(row.cut.ligne)) {
                        LineSignRow(line: row.cut.ligne, sign: row.sign, title: row.title, text: row.text)
                            .padding(.leading, 16)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.top, 10)
            }
            .padding(.bottom, 24)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle(NetworkCuts.shared.markerTitle(marker: marker))
        .navigationBarTitleDisplayMode(.inline)
    }
}
