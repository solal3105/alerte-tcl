import SwiftUI
import Shared

// MARK: - Prévision Vélo'v : graphique, curseur d'heure, bloc de la fiche et panneau de la carte
//
// Tout ce qui s'écrit vient du module partagé (`VelovForecastSheet`, `VelovForecastMapPanel`) : ces
// vues ne calculent que des positions à l'écran.

/// Axe des heures commun au graphique et au curseur : une position, de 0 (maintenant) à 1 (dans 24 h),
/// y tombe à la même abscisse. La marge laissée de chaque côté vaut le rayon du pouce du curseur, qui
/// ne déborde donc jamais du graphique.
struct VelovForecastAxis {
    static let inset: CGFloat = 14
    let width: CGFloat

    private var span: CGFloat { max(1, width - 2 * Self.inset) }

    func x(_ position: Double) -> CGFloat {
        Self.inset + CGFloat(position) * span
    }

    /// L'échéance la plus proche d'une abscisse, de 0 à `lastStep`.
    func step(at x: CGFloat, lastStep: Int32) -> Int32 {
        let position = min(max(Double((x - Self.inset) / span), 0), 1)
        return Int32((position * Double(lastStep)).rounded())
    }
}

extension View {
    /// Carte d'une fiche de station Vélo'v (état du moment, prévision, voisines).
    func velovForecastCard() -> some View {
        padding(16).background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 22))
    }
}

// MARK: - Graphique

/// Les échelles du graphique d'un panneau dans un cadre de taille donnée : l'axe des heures et la
/// hauteur d'un compte, de 0 au haut de l'échelle. Les deux couches du graphique les partagent, comme
/// l'accolade que l'intro pose sur la fourchette.
struct VelovForecastChartScale {
    static let topInset: CGFloat = 10
    private static let bottomInset: CGFloat = 6

    let axis: VelovForecastAxis
    let plotHeight: CGFloat
    private let scaleMax: Double

    init(size: CGSize, panel: VelovForecastPanel) {
        axis = VelovForecastAxis(width: size.width)
        plotHeight = size.height - Self.topInset - Self.bottomInset
        scaleMax = Double(panel.scaleMax)
    }

    func y(_ value: Double) -> CGFloat {
        Self.topInset + plotHeight * CGFloat(1 - value / scaleMax)
    }

    func line(_ through: [CGPoint]) -> Path {
        var path = Path()
        path.addLines(through)
        return path
    }
}

/// Graphique des 24 heures d'une station, à l'accent : la valeur la plus probable (trait), la
/// fourchette 10-90 (bande claire) et la fourchette 30-70 (bande soutenue), de 0 au haut de l'échelle,
/// avec le trait de minuit et le repère de l'échéance choisie. Les courbes ne dépendent que du panneau
/// et ne sont pas redessinées quand le curseur glisse : seul le repère, en surimpression, suit.
struct VelovForecastChart: View {
    let panel: VelovForecastPanel
    /// L'échéance repérée ; nil pour les seules courbes (l'intro, avant que le curseur n'arrive).
    let step: Int32?

    static let height: CGFloat = 190

    var body: some View {
        VelovForecastChartCurves(panel: panel)
            .equatable()
            .overlay {
                if let step { VelovForecastChartCursor(panel: panel, step: step) }
            }
            .frame(height: Self.height)
            // Les repères sont tenus par la géométrie : leur texte grandit avec les réglages, jusqu'à un plafond.
            .dynamicTypeSize(...DynamicTypeSize.xxLarge)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(VelovTexts.shared.CHART_LABEL)
    }
}

/// Les courbes, les bandes, l'échelle et minuit : une couche qui ne change qu'avec le panneau (le
/// filtre ou un nouveau relevé), jamais avec l'échéance.
private struct VelovForecastChartCurves: View, Equatable {
    let panel: VelovForecastPanel

    private static let labelGap: CGFloat = 5

    /// Le module partagé garde un panneau par filtre : le même objet, ce sont les mêmes courbes.
    static func == (lhs: Self, rhs: Self) -> Bool { lhs.panel === rhs.panel }

    var body: some View {
        Canvas { context, size in
            let scale = VelovForecastChartScale(size: size, panel: panel)
            let axis = scale.axis
            let points = panel.points
            func curve(_ value: KeyPath<VelovForecastChartPoint, Double>) -> [CGPoint] {
                points.map { CGPoint(x: axis.x($0.position), y: scale.y($0[keyPath: value])) }
            }
            func band(_ lower: KeyPath<VelovForecastChartPoint, Double>, _ upper: KeyPath<VelovForecastChartPoint, Double>) -> Path {
                var path = scale.line(curve(upper) + curve(lower).reversed())
                path.closeSubpath()
                return path
            }

            // Le zéro et le haut de l'échelle, seul nombre écrit sur l'axe.
            for value in [0, Double(panel.scaleMax)] {
                let segment = scale.line([CGPoint(x: axis.x(0), y: scale.y(value)), CGPoint(x: axis.x(1), y: scale.y(value))])
                context.stroke(segment, with: .color(.appNeutralBorder), lineWidth: 1)
            }
            let labelY = VelovForecastChartScale.topInset + 2
            let scaleLabel = context.resolve(Text(verbatim: "\(panel.scaleMax)").font(.caption2).foregroundColor(.secondary))
            context.draw(scaleLabel, at: CGPoint(x: axis.x(1), y: labelY), anchor: .topTrailing)

            // Minuit : le nom du jour suit le trait, ou le précède quand il toucherait le nombre de l'échelle.
            if let midnight = panel.midnight {
                let midnightX = axis.x(midnight.position)
                let dashes = scale.line([
                    CGPoint(x: midnightX, y: VelovForecastChartScale.topInset),
                    CGPoint(x: midnightX, y: VelovForecastChartScale.topInset + scale.plotHeight),
                ])
                context.stroke(dashes, with: .color(.appNeutralBorder), style: StrokeStyle(lineWidth: 1, dash: [2, 3]))
                let dayLabel = context.resolve(Text(midnight.label).font(.caption2).foregroundColor(.secondary))
                let lastFreeX = axis.x(1) - scaleLabel.measure(in: size).width - Self.labelGap
                let fitsAfter = midnightX + Self.labelGap + dayLabel.measure(in: size).width <= lastFreeX
                context.draw(
                    dayLabel,
                    at: CGPoint(x: fitsAfter ? midnightX + Self.labelGap : midnightX - Self.labelGap, y: labelY),
                    anchor: fitsAfter ? .topLeading : .topTrailing
                )
            }

            context.fill(band(\.low, \.high), with: .color(Color.appAccent.opacity(0.16)))
            context.fill(band(\.midLow, \.midHigh), with: .color(Color.appAccent.opacity(0.30)))
            context.stroke(scale.line(curve(\.median)), with: .color(.appAccent), style: StrokeStyle(lineWidth: 2.4, lineCap: .round, lineJoin: .round))
        }
    }
}

/// Le repère de l'échéance, seule couche redessinée quand le curseur glisse : un trait qui descend
/// jusqu'au pouce du curseur, la fourchette large en gras et la valeur la plus probable en pastille.
private struct VelovForecastChartCursor: View {
    let panel: VelovForecastPanel
    let step: Int32

    private static let dotRadius: CGFloat = 5.5

    var body: some View {
        Canvas { context, size in
            let points = panel.points
            guard points.indices.contains(Int(step)) else { return }
            let scale = VelovForecastChartScale(size: size, panel: panel)
            let selected = points[Int(step)]
            let cursorX = scale.axis.x(selected.position)
            context.stroke(
                scale.line([CGPoint(x: cursorX, y: VelovForecastChartScale.topInset), CGPoint(x: cursorX, y: size.height)]),
                with: .color(.primary),
                lineWidth: 1.5
            )
            context.stroke(
                scale.line([CGPoint(x: cursorX, y: scale.y(selected.high)), CGPoint(x: cursorX, y: scale.y(selected.low))]),
                with: .color(.appAccent),
                style: StrokeStyle(lineWidth: 7, lineCap: .round)
            )
            let dot = Path(ellipseIn: CGRect(
                x: cursorX - Self.dotRadius, y: scale.y(selected.median) - Self.dotRadius,
                width: 2 * Self.dotRadius, height: 2 * Self.dotRadius
            ))
            context.fill(dot, with: .style(.background))
            context.stroke(dot, with: .color(.appAccent), lineWidth: 3)
        }
    }
}

// MARK: - Curseur de la fiche

/// Le graphique de la fiche et son axe des heures, sur lesquels on fait glisser le doigt : une échéance
/// par quart d'heure, de 0 (« Maintenant ») à la dernière, posées aux abscisses du graphique
/// (`VelovForecastAxis`). Le repère du graphique montre l'échéance choisie ; dessous, la piste colorée
/// par palier sert d'axe des heures, sans pouce.
struct VelovForecastSlider<Chart: View>: View {
    let step: Int32
    /// Palier de chaque échéance, qui colore la piste.
    let trackLevels: [VelovChanceLevel]
    /// Heures écrites sous la piste.
    let ticks: [VelovForecastTick]
    /// Ce que VoiceOver lit comme valeur : l'heure de l'échéance et son chiffre.
    let valueText: String
    let onSelect: (Int32) -> Void
    @ViewBuilder let chart: Chart

    fileprivate static var lastStep: Int32 { VelovForecast.companion.STEP_COUNT }

    var body: some View {
        VStack(spacing: 6) {
            chart
            VelovForecastSliderFace(position: nil, trackLevels: trackLevels, ticks: ticks)
        }
        // Le doigt se pose sur tout le graphique, heures comprises, et le repère le suit.
        .overlay {
            GeometryReader { geometry in
                Color.clear
                    .contentShape(Rectangle())
                    .gesture(DragGesture(minimumDistance: 0).onChanged { drag in
                        select(VelovForecastAxis(width: geometry.size.width).step(at: drag.location.x, lastStep: Self.lastStep))
                    })
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(VelovTexts.shared.SLIDER_LABEL)
        .accessibilityValue(valueText)
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: select(step + 1)
            case .decrement: select(step - 1)
            @unknown default: break
            }
        }
    }

    private func select(_ candidate: Int32) {
        let bounded = min(max(candidate, 0), Self.lastStep)
        if bounded != step { onSelect(bounded) }
    }
}

/// La piste colorée par palier et les heures écrites dessous, avec un pouce posé à `position` (de 0 à 1
/// sur l'axe) quand il y en a un : l'intro en fait glisser un seul, la fiche n'en a pas.
struct VelovForecastSliderFace: View {
    let position: Double?
    let trackLevels: [VelovChanceLevel]
    let ticks: [VelovForecastTick]

    /// Place laissée à l'ombre du pouce, au-dessus et au-dessous.
    private static let shadowMargin: CGFloat = 3
    private static let thumbSize: CGFloat = 2 * VelovForecastAxis.inset

    /// Hauteur de la piste, et de son pouce quand il y en a un.
    private var trackHeight: CGFloat { position == nil ? VelovForecastSliderTrack.height : Self.thumbSize + 2 * Self.shadowMargin }

    var body: some View {
        VStack(spacing: 4) {
            VelovForecastSliderTrack(levels: trackLevels)
                .equatable()
                .overlay { if let position { VelovForecastSliderThumb(position: position, side: Self.thumbSize) } }
                .frame(height: trackHeight)
            VelovForecastSliderTicks(ticks: ticks)
                .equatable()
        }
        .dynamicTypeSize(...DynamicTypeSize.xxLarge)
    }
}

/// La piste colorée par palier, qui ne change qu'avec le panneau.
private struct VelovForecastSliderTrack: View, Equatable {
    let levels: [VelovChanceLevel]

    static let height: CGFloat = 8

    var body: some View {
        Canvas { context, size in
            let axis = VelovForecastAxis(width: size.width)
            let lastStep = Double(VelovForecast.companion.STEP_COUNT)
            let track = CGRect(x: axis.x(0), y: (size.height - Self.height) / 2, width: axis.x(1) - axis.x(0), height: Self.height)
            context.clip(to: Path(roundedRect: track, cornerRadius: Self.height / 2))
            // Le segment de rang i va de l'échéance i à la suivante, un rien plus large pour ne pas laisser de jour.
            for (rank, level) in levels.enumerated() {
                let from = axis.x(Double(rank) / lastStep)
                let to = axis.x(Double(rank + 1) / lastStep)
                context.fill(Path(CGRect(x: from, y: track.minY, width: to - from + 0.5, height: track.height)), with: .color(level.trackColor))
            }
        }
    }
}

/// Un pouce blanc ombré, posé à sa place sur l'axe.
private struct VelovForecastSliderThumb: View {
    let position: Double
    let side: CGFloat

    var body: some View {
        Canvas { context, size in
            let thumbX = VelovForecastAxis(width: size.width).x(position)
            let thumb = Path(ellipseIn: CGRect(x: thumbX - side / 2, y: (size.height - side) / 2, width: side, height: side))
            context.drawLayer { layer in
                layer.addFilter(.shadow(color: .black.opacity(0.3), radius: 2, x: 0, y: 1))
                layer.fill(thumb, with: .color(.white))
            }
        }
    }
}

/// Les heures écrites sous la piste, chacune centrée sur son abscisse, sauf « Maintenant », qui part du
/// début de la piste.
private struct VelovForecastSliderTicks: View, Equatable {
    let ticks: [VelovForecastTick]

    var body: some View {
        // Une ligne à la hauteur du texte, sur laquelle chaque heure est posée à son abscisse.
        Text(verbatim: " ")
            .font(.caption2)
            .frame(maxWidth: .infinity)
            .hidden()
            .overlay {
                GeometryReader { geometry in
                    let axis = VelovForecastAxis(width: geometry.size.width)
                    ZStack(alignment: .leading) {
                        ForEach(ticks, id: \.position) { tick in
                            Text(tick.label)
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                                .fixedSize()
                                .alignmentGuide(.leading) { tick.position == 0 ? 0 : $0.width / 2 }
                                .offset(x: axis.x(tick.position))
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
                }
            }
    }
}

// MARK: - Fiche d'une station

/// Le bloc de prévision d'une fiche de station : le filtre de la carte, l'heure et le chiffre de
/// l'échéance, le graphique des 24 heures et son curseur, la période à risque. Sans `panel` ni
/// `readout` (prévision en cours de calcul), il garde sa place, vide.
struct VelovForecastCard: View {
    let panel: VelovForecastPanel?
    let readout: VelovForecastReadout?
    let filter: VelovFilter
    let onSelectFilter: (VelovFilter) -> Void
    let onSelectStep: (Int32) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            VelovForecastFilterPicker(filter: filter, onSelect: onSelectFilter)
                .equatable()

            VelovForecastReading(readout: readout)

            if let panel, let readout {
                VelovForecastSlider(
                    step: readout.step,
                    trackLevels: panel.trackLevels,
                    ticks: panel.ticks,
                    valueText: "\(readout.time), \(readout.count)",
                    onSelect: onSelectStep
                ) {
                    VelovForecastChart(panel: panel, step: readout.step)
                }
                if let risk = panel.risk {
                    Divider()
                    VelovForecastRiskLine(text: risk)
                }
            } else {
                VStack(spacing: 6) {
                    Color.clear.frame(height: VelovForecastChart.height)
                    VelovForecastSliderFace(position: nil, trackLevels: [], ticks: [])
                        .hidden()
                }
            }
        }
        .velovForecastCard()
    }
}

/// L'heure d'une échéance, le chiffre principal et ce que vaut sa fourchette ; à droite, la chance d'en
/// trouver au moins un. Sur la fiche, les trois lignes gardent leur place même vides (« Maintenant » n'a ni
/// fourchette ni chance, `readout` est nil le temps du calcul) : le graphique et le curseur ne bougent pas
/// sous le doigt. La fiche compacte la reprend quand la barre d'heure de la carte n'est pas à « Maintenant ».
struct VelovForecastReading: View {
    let readout: VelovForecastReadout?

    var body: some View {
        HStack(alignment: .lastTextBaseline, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(readout?.time ?? " ")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(.secondary)
                Text(readout?.count ?? " ")
                    .font(.title.bold())
                    .minimumScaleFactor(0.6)
                Text(readout?.reliability ?? " ")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
            if let chance = readout?.chance {
                VStack(alignment: .trailing, spacing: 2) {
                    Text(chance.text)
                        .font(.title.bold())
                    Text(chance.level.label)
                        .font(.footnote.weight(.semibold))
                }
                .foregroundStyle(chance.level.color)
                .fixedSize()
            }
        }
        .lineLimit(1)
        .monospacedDigit()
        .accessibilityElement(children: .combine)
    }
}

/// La période à risque d'une station, sur la fiche et la fiche compacte : un triangle et sa phrase
/// (« Souvent vide de 23 h à 9 h »), à la couleur de l'avertissement.
struct VelovForecastRiskLine: View {
    let text: String

    var body: some View {
        Label(text, systemImage: "exclamationmark.triangle.fill")
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(Color.appWarning)
    }
}

/// Le sélecteur de filtre de la fiche, laissé tel quel quand seul le curseur bouge.
private struct VelovForecastFilterPicker: View, Equatable {
    let filter: VelovFilter
    let onSelect: (VelovFilter) -> Void

    static func == (lhs: Self, rhs: Self) -> Bool { lhs.filter == rhs.filter }

    var body: some View {
        Picker(VelovTexts.shared.FILTER_LABEL, selection: Binding(get: { filter }, set: onSelect)) {
            ForEach(VelovFilter.companion.ordered) { Text($0.title).tag($0) }
        }
        .pickerStyle(.segmented)
    }
}

// MARK: - Carte

/// La barre d'heure des Vélo'v : une seule ligne, l'heure choisie à gauche, la piste au milieu, une croix
/// à droite qui ramène à « Maintenant ». Sur la carte, en verre, elle règle l'heure des marqueurs ; dans la
/// fiche d'un trajet, sur un aplat (`framed` faux, jamais de verre dans du verre), l'heure de départ. Elle
/// tient elle-même l'échéance sous le doigt : l'heure s'affiche aussitôt, ce qu'elle règle suit.
struct VelovTimeBar: View {
    /// Heure où les stations ont été relevées : le départ du curseur.
    let originEpochMs: Int64
    let framed: Bool
    let onSelect: (Int32) -> Void
    @State private var step: Int32

    init(originEpochMs: Int64, step: Int32, framed: Bool = true, onSelect: @escaping (Int32) -> Void) {
        self.originEpochMs = originEpochMs
        self.framed = framed
        self.onSelect = onSelect
        _step = State(initialValue: step)
    }

    private static var lastStep: Int32 { VelovForecast.companion.STEP_COUNT }

    var body: some View {
        let panel = VelovForecastMapPanel.companion.at(originEpochMs: originEpochMs, step: step)
        VelovTimeBarFace(
            panel: panel,
            position: Double(step) / Double(Self.lastStep),
            onDrag: { select(Int32(($0 * Double(Self.lastStep)).rounded())) },
            onReset: { select(0) },
            framed: framed
        )
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(VelovTexts.shared.SLIDER_LABEL)
        .accessibilityValue(panel.spoken)
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: select(step + 1)
            case .decrement: select(step - 1)
            @unknown default: break
            }
        }
        // La barre montrée, la prévision est vue : la pastille « Nouveau » n'a plus lieu d'être.
        .onAppear { NewBadgesViewModel.shared.markVelovForecastSeen() }
    }

    private func select(_ candidate: Int32) {
        let bounded = min(max(candidate, 0), Self.lastStep)
        guard bounded != step else { return }
        step = bounded
        onSelect(bounded)
    }
}

/// Ce que l'on voit de la barre d'heure, posée à `position` (de 0 à 1) : celle de la carte, sous le doigt,
/// ou celle de l'intro, qui glisse seule (sans `onDrag` ni `onReset`, avec un doigt dessiné dans
/// `trackOverlay`, posé sur la piste).
struct VelovTimeBarFace<TrackOverlay: View>: View {
    let panel: VelovForecastMapPanel
    let position: Double
    let onDrag: ((Double) -> Void)?
    let onReset: (() -> Void)?
    /// Vrai : une capsule de verre posée sur la carte ; faux : un aplat, pour une barre posée dans une fiche.
    let framed: Bool
    private let trackOverlay: TrackOverlay

    static var height: CGFloat { 50 }
    /// Largeur de l'heure : « Maintenant » y tient, et la piste ne bouge pas quand l'heure change.
    private static var labelWidth: CGFloat { 92 }

    init(panel: VelovForecastMapPanel, position: Double, onDrag: ((Double) -> Void)?, onReset: (() -> Void)?, framed: Bool = true, @ViewBuilder trackOverlay: () -> TrackOverlay) {
        self.panel = panel
        self.position = position
        self.onDrag = onDrag
        self.onReset = onReset
        self.framed = framed
        self.trackOverlay = trackOverlay()
    }

    var body: some View {
        Group {
            if framed {
                bar.glassSurface(Capsule())
            } else {
                bar.background(Color.appNeutralFill, in: Capsule())
            }
        }
        .dynamicTypeSize(...DynamicTypeSize.xLarge)
    }

    private var bar: some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 0) {
                Text(panel.time)
                    .font(.headline)
                    .monospacedDigit()
                if let day = panel.day {
                    Text(day)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            .lineLimit(1)
            .minimumScaleFactor(0.8)
            .frame(width: Self.labelWidth, alignment: .leading)

            VelovTimeBarTrack(position: position, marks: panel.marks.map(\.doubleValue))
                .overlay {
                    if let onDrag {
                        GeometryReader { geometry in
                            Color.clear
                                .contentShape(Rectangle())
                                .gesture(DragGesture(minimumDistance: 0).onChanged { drag in
                                    onDrag(VelovTimeBarTrack.position(at: drag.location.x, width: geometry.size.width))
                                })
                        }
                    }
                }
                .overlay { trackOverlay }

            // La croix garde sa place quand elle s'efface : la piste ne change pas de longueur.
            Button { onReset?() } label: {
                Image(systemName: "xmark")
                    .font(.footnote.weight(.bold))
                    .foregroundStyle(.secondary)
                    .frame(width: 30, height: 30)
                    .background(Color.appNeutralFill, in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(VelovTexts.shared.BACK_TO_NOW)
            .opacity(panel.canReset ? 1 : 0)
            .disabled(!panel.canReset || onReset == nil)
        }
        .padding(.leading, 18)
        .padding(.trailing, 10)
        .frame(height: Self.height)
    }
}

extension VelovTimeBarFace where TrackOverlay == EmptyView {
    init(panel: VelovForecastMapPanel, position: Double, onDrag: ((Double) -> Void)?, onReset: (() -> Void)?, framed: Bool = true) {
        self.init(panel: panel, position: position, onDrag: onDrag, onReset: onReset, framed: framed) { EmptyView() }
    }
}

/// La piste fine de la barre d'heure : remplie à l'accent jusqu'au pouce, marquée d'un trait toutes les
/// 6 h, le pouce blanc par-dessus.
struct VelovTimeBarTrack: View {
    let position: Double
    let marks: [Double]

    private static let thumb: CGFloat = 24
    private static let line: CGFloat = 4
    private static var inset: CGFloat { thumb / 2 }

    /// La place, de 0 à 1, d'une abscisse sur une piste de largeur `width`.
    static func position(at x: CGFloat, width: CGFloat) -> Double {
        min(max(Double((x - inset) / max(1, width - 2 * inset)), 0), 1)
    }

    /// L'abscisse du pouce posé à `place` (de 0 à 1) sur une piste de largeur `width`.
    static func x(_ place: Double, width: CGFloat) -> CGFloat {
        inset + CGFloat(place) * max(1, width - 2 * inset)
    }

    var body: some View {
        Canvas { context, size in
            func x(_ place: Double) -> CGFloat { Self.x(place, width: size.width) }
            let span = x(1) - x(0)
            let midY = size.height / 2
            let track = CGRect(x: x(0), y: midY - Self.line / 2, width: span, height: Self.line)
            context.fill(Path(roundedRect: track, cornerRadius: Self.line / 2), with: .color(.appNeutralBorder))
            context.fill(Path(roundedRect: CGRect(x: x(0), y: track.minY, width: x(position) - x(0), height: Self.line), cornerRadius: Self.line / 2), with: .color(.appAccent))
            for mark in marks {
                context.fill(Path(CGRect(x: x(mark) - 0.75, y: midY - 5, width: 1.5, height: 10)), with: .color(.secondary))
            }
            let thumb = Path(ellipseIn: CGRect(x: x(position) - Self.thumb / 2, y: midY - Self.thumb / 2, width: Self.thumb, height: Self.thumb))
            context.drawLayer { layer in
                layer.addFilter(.shadow(color: .black.opacity(0.3), radius: 2, x: 0, y: 1))
                layer.fill(thumb, with: .color(.white))
            }
        }
        .frame(height: Self.thumb + 6)
    }
}
