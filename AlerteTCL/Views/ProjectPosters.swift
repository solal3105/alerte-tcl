import Shared
import SwiftUI

/// Les autres projets de Solal, chacun sur une grande affiche à ses propres couleurs, qui l'ouvre. Leurs dessins et leurs
/// mouvements viennent du module partagé. Parité Android ProjectPosters.
struct ProjectPosters: View {
    var body: some View {
        VStack(spacing: 18) {
            NextLinePoster()
            BuildingSitesPoster()
            OpenWindowsPoster()
        }
    }
}

// MARK: - Prochaine ligne

private struct NextLinePoster: View {
    var body: some View {
        let project = OtherProject.prochaineLigne
        let poster = NetworkPoster.shared
        let red = Color(hex: poster.RED)
        Poster(project: project, background: red, duration: poster.DURATION) { clock, unit in
            let letters = Lettering(font: .custom(Self.font, fixedSize: 41 * unit), size: 41 * unit, lineHeight: 0.97, tracking: -0.03)
            let lines = poster.TITLE.components(separatedBy: "\n")
            AboutPicture(image: .networkMap)
            MovingDrawing(clock: clock) { Self.network(scale: unit * PosterFrame.shared.WIDTH / poster.WIDTH) }
            PosterBottom(unit: unit, font: .custom(Self.font, fixedSize: 17 * unit), button: .white, onButton: red) {
                VStack(alignment: .leading, spacing: 0) {
                    Lines(lines.dropLast().joined(separator: "\n"), letters)
                    HStack(spacing: 10 * unit) {
                        Lines(lines.last ?? "", letters)
                        TimelineView(.animation(minimumInterval: 0.1, paused: !clock.isRunning)) {
                            Year(year: Int(poster.year(t: clock.time(at: $0.date))), letters: letters, color: red, unit: unit)
                        }
                    }
                }
            } logo: {
                AboutPicture(image: .prochaineLigne).frame(width: 44 * unit, height: 44 * unit)
                Lines(
                    project.title.replacingOccurrences(of: " ", with: "\n"),
                    Lettering(font: .custom(Self.font, fixedSize: 19 * unit), size: 19 * unit, lineHeight: 0.95, tracking: -0.02)
                )
            }
            .foregroundStyle(.white)
        }
    }

    private static let font = "Figtree-Black"

    /// Le réseau, une ligne après l'autre, chacune par-dessus les précédentes, puis le bout de chacune. Une unité du plan mesure
    /// `scale` dans la page.
    private static func network(scale: Double) -> [MovingLayer] {
        let poster = NetworkPoster.shared
        let red = Color(hex: poster.RED)
        let lines = poster.lines.flatMap { line -> [MovingLayer] in
            let path = Path(line.points, scale: scale)
            return [(red, poster.CASING), (Color.white, poster.STROKE)].map { color, width in
                MovingLayer(layer: CAShapeLayer.line(path, color, width: width * scale), key: "strokeEnd") { line.drawn(t: $0) }
            }
        }
        let stops = poster.stops.map { stop -> MovingLayer in
            let radius = poster.STOP_RADIUS * scale
            let circle = Path(ellipseIn: CGRect(x: -radius, y: -radius, width: 2 * radius, height: 2 * radius))
            let layer = CAShapeLayer.line(circle, .white, width: poster.STOP_STROKE * scale)
            layer.fillColor = UIColor(red).cgColor
            layer.position = CGPoint(x: stop.at.x * scale, y: stop.at.y * scale)
            return MovingLayer(layer: layer, key: "transform.scale") { stop.scale(t: $0) }
        }
        return lines + stops
    }
}

/// L'année qui défile, sur une étiquette un peu penchée.
private struct Year: View {
    let year: Int
    let letters: Lettering
    let color: Color
    let unit: CGFloat

    var body: some View {
        let label = RoundedRectangle(cornerRadius: 8 * unit, style: .continuous)
        Lines("\(year)", letters)
            .foregroundStyle(color)
            .padding(.horizontal, 6.5 * unit)
            .background {
                ZStack {
                    label.fill(.black.opacity(0.3)).offset(y: 3 * unit)
                    label.fill(.white)
                }
                .padding(.vertical, -1.5 * unit)
            }
            .rotationEffect(.degrees(-2.5))
    }
}

// MARK: - Open Projets

private struct BuildingSitesPoster: View {
    var body: some View {
        let project = OtherProject.openProjets
        let poster = CityPoster.shared
        let background = Color(hex: poster.BACKGROUND)
        let color = Color(hex: poster.TEXT)
        Poster(project: project, background: background, duration: poster.DURATION) { clock, unit in
            MovingDrawing(clock: clock) {
                let picture = CALayer()
                let width = PosterFrame.shared.WIDTH * unit
                picture.anchorPoint = CGPoint(x: 0.5, y: 0.4)
                picture.frame = CGRect(x: 0, y: 0, width: width, height: width * 1010 / 1120)
                Task { picture.contents = await AboutImage.partDieu.load()?.cgImage }
                return [MovingLayer(layer: picture, key: "transform.scale", value: poster.zoom)]
            }
            PosterBottom(unit: unit, font: .custom(Self.font, fixedSize: 17 * unit), button: color, onButton: background) {
                Lines(project.pitch, Lettering(font: .custom(Self.font, fixedSize: 29 * unit), size: 29 * unit, lineHeight: 1.08, tracking: -0.035))
            } logo: {
                AboutPicture(image: .openProjets).frame(width: 111 * unit, height: 42 * unit)
            }
            .foregroundStyle(color)
            .background(background)
        }
    }

    private static let font = "Geist-SemiBold"
}

// MARK: - Nadir

private struct OpenWindowsPoster: View {
    var body: some View {
        let project = OtherProject.nadir
        let poster = NightPoster.shared
        Poster(project: project, background: Color(token: poster.background), duration: poster.DURATION) { clock, unit in
            MovingDrawing(clock: clock) { Self.night(unit: unit) }
            PosterBottom(unit: unit, font: .system(size: 17 * unit, weight: .semibold), button: .white, onButton: .black) {
                Lines(project.pitch.uppercased(), Lettering(font: .system(size: 30 * unit, weight: .heavy), size: 30 * unit, lineHeight: 1, tracking: -0.045))
            } logo: {
                let shape = RoundedRectangle(cornerRadius: 11 * unit, style: .continuous)
                AboutPicture(image: .nadir)
                    .frame(width: 44 * unit, height: 44 * unit)
                    .clipShape(shape)
                    .overlay { shape.stroke(.white.opacity(0.16)) }
                Lines(project.title.uppercased(), Lettering(font: .system(size: 21 * unit, weight: .heavy), size: 21 * unit, lineHeight: 1, tracking: -0.01))
            }
            .foregroundStyle(.white)
        }
    }

    /// Les deux températures de la nuit, et les heures où ouvrir.
    private static func night(unit: Double) -> [MovingLayer] {
        let poster = NightPoster.shared
        let floor = poster.FLOOR * unit
        let open = CALayer()
        open.backgroundColor = UIColor(Color(hex: poster.OPEN).opacity(poster.OPEN_OPACITY)).cgColor
        open.anchorPoint = CGPoint(x: 0, y: 1)
        open.frame = CGRect(x: poster.OPENS * unit, y: 0, width: (poster.CLOSES - poster.OPENS) * unit, height: floor)
        let inside = Path(poster.inside, scale: unit)
        var underInside = inside
        underInside.addLine(to: CGPoint(x: poster.WIDTH * unit, y: floor))
        underInside.addLine(to: CGPoint(x: 0, y: floor))
        let veil = CAShapeLayer()
        veil.path = underInside.cgPath
        veil.fillColor = UIColor(Color(hex: poster.INSIDE).opacity(poster.INSIDE_OPACITY)).cgColor
        let outsideCurve = CAShapeLayer.line(Path(poster.outside, scale: unit), Color(hex: poster.OUTSIDE), width: poster.OUTSIDE_STROKE * unit)
        let insideCurve = CAShapeLayer.line(inside, Color(hex: poster.INSIDE), width: poster.INSIDE_STROKE * unit)
        return [
            MovingLayer(layer: open, key: "transform.scale.y", value: poster.openHours),
            MovingLayer(layer: veil, key: "opacity", value: poster.captions),
            MovingLayer(layer: outsideCurve, key: "strokeEnd") { _ in 1 },
            MovingLayer(layer: insideCurve, key: "strokeEnd", value: poster.insideDrawn)
        ] + poster.labels.map { MovingLayer(layer: caption($0, unit: unit), key: "opacity", value: poster.captions) }
    }

    /// Un texte du dessin, posé sur sa ligne.
    private static func caption(_ label: NightPoster.Label, unit: Double) -> CALayer {
        let font = UIFont.monospacedSystemFont(ofSize: 15 * unit, weight: label.isHour ? .semibold : .regular)
        let text = NSAttributedString(string: label.text, attributes: [.font: font, .foregroundColor: UIColor(Color(hex: label.color))])
        let size = text.size()
        let left = label.x * unit - Double(size.width) * (label.isHour ? 0.5 : 1)
        let top = label.y * unit - Double(font.ascender)
        let caption = CATextLayer()
        caption.string = text
        // Sur un point entier, pour que les lettres restent nettes
        caption.frame = CGRect(x: left.rounded(), y: top.rounded(), width: Double(size.width).rounded(.up), height: Double(size.height).rounded(.up))
        return caption
    }
}

// MARK: - Ce qui bouge

/// L'horloge d'une affiche : elle part à `start`, quand on lit son titre, et s'arrête au bout de `duration` secondes.
private struct PosterClock: Equatable {
    let start: Date?
    let duration: Double
    let isOver: Bool

    var isRunning: Bool { start != nil && !isOver }
    func time(at date: Date) -> Double { isOver ? duration : min(duration, date.timeIntervalSince(start ?? date)) }
}

/// Un calque d'un dessin ; sa propriété `key` vaut `value` à chaque instant de l'affiche.
private struct MovingLayer {
    let layer: CALayer
    let key: String
    let value: (_ time: Double) -> Double

    /// Son mouvement, de l'instant `start` à l'instant `end`.
    func motion(from start: Double, to end: Double) -> CAAnimation {
        let steps = max(1, Int(30 * (end - start)))
        let motion = CAKeyframeAnimation(keyPath: key)
        motion.values = (0...steps).map { value(start + (end - start) * Double($0) / Double(steps)) }
        motion.duration = end - start
        return motion
    }
}

/// Un dessin qui bouge. Son mouvement est connu d'avance : il est confié en une fois au système, qui le joue de son côté.
/// L'application n'a rien à redessiner pendant ce temps, et la page défile sans à-coups.
private struct MovingDrawing: UIViewRepresentable {
    let clock: PosterClock
    /// Ses calques, du dessous vers le dessus.
    let layers: () -> [MovingLayer]

    func makeUIView(context: Context) -> MovingDrawingView {
        MovingDrawingView(layers(), scale: context.environment.displayScale)
    }

    func updateUIView(_ view: MovingDrawingView, context: Context) {
        view.follow(clock)
    }
}

private final class MovingDrawingView: UIView {
    private let parts: [MovingLayer]
    private var clock: PosterClock?

    /// - Parameter scale: les pixels d'un point de l'écran.
    init(_ parts: [MovingLayer], scale: CGFloat) {
        self.parts = parts
        super.init(frame: .zero)
        isUserInteractionEnabled = false
        layer.rasterizationScale = scale
        for part in parts {
            part.layer.contentsScale = scale
            layer.addSublayer(part.layer)
        }
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) n'est pas utilisé") }

    func follow(_ clock: PosterClock) {
        guard clock != self.clock else { return }
        self.clock = clock
        let time = clock.time(at: .now)
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        for part in parts {
            part.layer.setValue(part.value(clock.isRunning ? clock.duration : time), forKeyPath: part.key)
            if clock.isRunning { part.layer.add(part.motion(from: time, to: clock.duration), forKey: nil) }
        }
        // Fini, il ne change plus : le système n'en garde qu'une image
        layer.shouldRasterize = clock.isOver
        CATransaction.commit()
    }
}

private extension CAShapeLayer {
    /// Un trait arrondi le long de `path`.
    static func line(_ path: Path, _ color: Color, width: Double) -> CAShapeLayer {
        let line = CAShapeLayer()
        line.path = path.cgPath
        line.fillColor = nil
        line.strokeColor = UIColor(color).cgColor
        line.lineWidth = width
        line.lineCap = .round
        line.lineJoin = .round
        return line
    }
}

// MARK: - Le cadre et les textes des affiches

/// Une affiche. `content` reçoit son horloge, puis la longueur dans la page d'un de ses points (`PosterFrame`). Elle s'anime une
/// seule fois, pendant `duration` secondes, et se montre finie si les animations sont réduites.
private struct Poster<Content: View>: View {
    let project: OtherProject
    let background: Color
    let duration: Double
    @ViewBuilder let content: (_ clock: PosterClock, _ unit: CGFloat) -> Content
    @State private var seenAt: Date?
    @State private var isOver = false
    @Environment(\.accessibilityReduceMotion) private var isStill
    @Environment(\.openURL) private var openURL

    var body: some View {
        Button {
            openURL(.trusted(project.address(phone: .iphone)))
        } label: {
            GeometryReader { place in
                let unit = place.size.width / Self.size.width
                ZStack(alignment: .bottom) { content(PosterClock(start: seenAt, duration: duration, isOver: isStill || isOver), unit) }
                    .id(unit)
                    .background(background)
                    .clipShape(.rect(cornerRadius: 36 * unit, style: .continuous))
            }
            .aspectRatio(Self.size, contentMode: .fit)
        }
        .buttonStyle(PosterStyle())
        .accessibilityLabel(project.spoken)
        .onGeometryChange(for: Bool.self) { $0.showsPosterTitle } action: { showsTitle in
            if showsTitle, seenAt == nil { seenAt = .now }
        }
        .task(id: seenAt) {
            guard seenAt != nil else { return }
            try? await Task.sleep(for: .seconds(duration))
            isOver = !Task.isCancelled
        }
    }

    private static var size: CGSize { CGSize(width: PosterFrame.shared.WIDTH, height: PosterFrame.shared.HEIGHT) }
}

private struct PosterStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.975 : 1)
            .animation(.spring(response: 0.35, dampingFraction: 0.6), value: configuration.isPressed)
    }
}

private extension GeometryProxy {
    /// On voit cette affiche jusqu'au bas de son titre, au-dessus de la barre d'onglets.
    var showsPosterTitle: Bool {
        guard let page = bounds(of: .scrollView) else { return false }
        return size.height * PosterFrame.shared.TITLE_BOTTOM <= page.maxY
    }
}

/// Le bas d'une affiche : son titre, puis le logo du projet et le bouton qui l'ouvre.
private struct PosterBottom<Title: View, Logo: View>: View {
    let unit: CGFloat
    let font: Font
    let button: Color
    let onButton: Color
    @ViewBuilder let title: Title
    @ViewBuilder let logo: Logo

    var body: some View {
        VStack(alignment: .leading, spacing: 20 * unit) {
            title
            HStack(spacing: 11 * unit) {
                logo
                Spacer(minLength: 0)
                Text(About.shared.OPEN_PROJECT)
                    .font(font)
                    .foregroundStyle(onButton)
                    .padding(.horizontal, 20 * unit)
                    .frame(height: 38 * unit)
                    .background(button, in: .capsule)
            }
        }
        .padding(.horizontal, 22 * unit)
        .padding(.vertical, 20 * unit)
    }
}

/// Les lettres d'une affiche ; leur interligne et leur écart, plus serrés que la police ne les veut, sont en parts de leur
/// taille.
private struct Lettering {
    let font: Font
    let size: CGFloat
    let lineHeight: CGFloat
    let tracking: CGFloat
}

/// Des lignes d'affiche : c'est la place donnée à chacune qui les resserre.
private struct Lines: View {
    private let lines: [String]
    private let letters: Lettering

    init(_ text: String, _ letters: Lettering) {
        lines = text.components(separatedBy: "\n")
        self.letters = letters
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(lines, id: \.self) { line in
                Text(line)
                    .font(letters.font)
                    .tracking(letters.tracking * letters.size)
                    .fixedSize()
                    .frame(height: letters.lineHeight * letters.size)
            }
        }
    }
}
