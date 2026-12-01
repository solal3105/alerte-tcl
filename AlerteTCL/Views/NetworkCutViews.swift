import SwiftUI
import Shared

// MARK: - Coupures du réseau : briques des fiches et de la feuille Trafic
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
            file: file, name: nom, position: LatLng(latitude: coordinate.latitude, longitude: coordinate.longitude),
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

/// Bloc en haut de la fiche d'une ligne : ce qui ne circule pas, quand, et où sur un petit schéma.
struct CutLineBlockView: View {
    let block: NetworkCuts.LineBlock
    /// « Voir sur la carte » : seulement pour une coupure à venir (celle en cours est déjà sur la carte).
    var onShowOnMap: (() -> Void)? = nil

    private var isNow: Bool { block.phase == .now }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: isNow ? "minus.circle.fill" : "calendar.badge.clock")
                    .font(.title3)
                    .foregroundStyle(isNow ? Color.appError : Color.secondary)
                VStack(alignment: .leading, spacing: 4) {
                    Text(block.headline)
                        .font(.headline)
                        .fixedSize(horizontal: false, vertical: true)
                    if let detail = block.detail {
                        Text(detail)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    if let note = block.note {
                        Label(note, systemImage: "exclamationmark.triangle")
                            .font(.footnote)
                            .foregroundStyle(Color.appWarning)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
            }
            if !block.diagram.isEmpty {
                CutDiagram(stops: block.diagram, line: block.cut.ligne, isNow: isNow)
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
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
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
                .background(Circle().fill(Color(.secondarySystemBackground)))
        } else {
            let size: CGFloat = stop.bound ? 18 : 13
            Circle()
                .fill(Color(.secondarySystemBackground))
                .overlay(Circle().strokeBorder(lineColor, lineWidth: 3))
                .frame(width: size, height: size)
        }
    }
}

// MARK: - Feuille Trafic

/// « Coupures annoncées » : ce que TCL a publié pour plus tard, par jours. Touchez une ligne pour sa fiche.
struct UpcomingCutsSection: View {
    let groups: [NetworkCuts.UpcomingGroup]
    let onSelect: (NetworkCut) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 4) {
                Text("Coupures annoncées")
                    .font(.title2)
                    .fontWeight(.bold)
                Text("Ce que TCL a déjà publié pour les prochains jours. Ce qui est coupé en ce moment est sur la carte.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            ForEach(groups, id: \.title) { group in
                VStack(alignment: .leading, spacing: 8) {
                    Text(group.title.uppercased())
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(.secondary)
                    VStack(spacing: 0) {
                        ForEach(Array(group.rows.enumerated()), id: \.offset) { index, row in
                            rowView(row)
                            if index < group.rows.count - 1 {
                                Divider().padding(.leading, 16)
                            }
                        }
                    }
                    .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                }
            }
        }
        .padding(.horizontal, 16)
    }

    private func rowView(_ row: NetworkCuts.UpcomingRow) -> some View {
        Button { onSelect(row.cut) } label: {
            HStack(spacing: 12) {
                LineBadge(line: row.cut.ligne, size: 14)
                VStack(alignment: .leading, spacing: 2) {
                    Text(row.title)
                        .font(.body.weight(.semibold))
                        .foregroundStyle(.primary)
                        .multilineTextAlignment(.leading)
                    Text(row.subtitle)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.leading)
                }
                Spacer(minLength: 4)
                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.tertiary)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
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

/// Feuille d'un repère où passent plusieurs lignes : chacune avec ce qui ne roule pas et jusqu'à quand.
/// Toucher une ligne ouvre sa fiche par-dessus.
struct CutMarkerSheet: View {
    let marker: NetworkCuts.CutMarker
    let nowEpoch: Int64
    @ObservedObject var viewModel: AlertViewModel
    @Environment(\.dismiss) private var dismiss
    @Environment(\.showNetworkCut) private var showNetworkCut
    @State private var line: TransportLine?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 0) {
                    let rows = NetworkCuts.shared.markerRows(marker: marker, nowEpoch: nowEpoch)
                    ForEach(Array(rows.enumerated()), id: \.offset) { index, row in
                        if index > 0 { Divider().padding(.leading, 68) }
                        rowView(row)
                    }
                }
                .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .padding(16)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle(NetworkCuts.shared.markerTitle(marker: marker))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Fermer") { dismiss() }
                        .fontWeight(.semibold)
                }
            }
        }
        .sheet(item: $line) { line in
            LineDetailSheet(line: line, viewModel: viewModel)
                .environment(\.showNetworkCut, showNetworkCut)
                .presentationDragIndicator(.visible)
        }
    }

    private func rowView(_ row: NetworkCuts.MarkerRow) -> some View {
        Button { line = TransportLine(named: row.cut.ligne) } label: {
            HStack(spacing: 14) {
                CutMarkerBadge(line: row.cut.ligne, height: 36)
                    .overlay(alignment: .topTrailing) { CutSignDot(sign: row.sign, diameter: 15).offset(x: 6, y: -6) }
                VStack(alignment: .leading, spacing: 2) {
                    Text(row.title)
                        .font(.body.weight(.semibold))
                        .foregroundStyle(.primary)
                    Text(row.text)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.leading)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 4)
                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.tertiary)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
