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
        Poster(project: project, background: red, duration: poster.DURATION) { time, unit in
            let letters = Lettering(font: .custom(Self.font, fixedSize: 41 * unit), size: 41 * unit, lineHeight: 0.97, tracking: -0.03)
            let lines = poster.TITLE.components(separatedBy: "\n")
            AboutPicture(image: .networkMap)
            Network(time: time)
            PosterBottom(unit: unit, font: .custom(Self.font, fixedSize: 17 * unit), button: .white, onButton: red) {
                VStack(alignment: .leading, spacing: 0) {
                    Lines(lines.dropLast().joined(separator: "\n"), letters)
                    HStack(spacing: 10 * unit) {
                        Lines(lines.last ?? "", letters)
                        Year(year: Int(poster.year(t: time)), letters: letters, color: red, unit: unit)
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
}

/// Le réseau, une ligne après l'autre, chacune par-dessus les précédentes.
private struct Network: View {
    let time: Double

    var body: some View {
        Canvas { context, size in
            let poster = NetworkPoster.shared
            let red = Color(hex: poster.RED)
            context.fit(poster.WIDTH, in: size)
            for (line, path) in Self.lines {
                let drawn = line.drawn(t: time)
                guard drawn > 0 else { continue }
                let begun = path.trimmedPath(from: 0, to: drawn)
                context.stroke(begun, with: .color(red), style: .round(poster.CASING))
                context.stroke(begun, with: .color(.white), style: .round(poster.STROKE))
            }
            for stop in Self.stops {
                let scale = stop.scale(t: time)
                guard scale > 0 else { continue }
                let radius = poster.STOP_RADIUS * scale
                let circle = Path(ellipseIn: CGRect(x: stop.at.x - radius, y: stop.at.y - radius, width: 2 * radius, height: 2 * radius))
                context.fill(circle, with: .color(red))
                context.stroke(circle, with: .color(.white), style: .round(poster.STOP_STROKE * scale))
            }
        }
    }

    private static let lines = NetworkPoster.shared.lines.map { ($0, Path($0.points)) }
    private static let stops = NetworkPoster.shared.stops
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
        Poster(project: project, background: background, duration: poster.DURATION) { time, unit in
            AboutPicture(image: .partDieu)
                .aspectRatio(1120 / 1010, contentMode: .fit)
                .scaleEffect(poster.zoom(t: time), anchor: UnitPoint(x: 0.5, y: 0.4))
                .frame(maxHeight: .infinity, alignment: .top)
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
        Poster(project: project, background: Color(token: poster.background), duration: poster.DURATION) { time, unit in
            Night(time: time)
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
}

/// Les deux températures de la nuit, et les heures où ouvrir.
private struct Night: View {
    let time: Double

    var body: some View {
        Canvas { context, size in
            let poster = NightPoster.shared
            let captions = poster.captions(t: time)
            let band = poster.FLOOR * poster.openHours(t: time)
            context.fit(poster.WIDTH, in: size)
            context.fill(
                Path(CGRect(x: poster.OPENS, y: poster.FLOOR - band, width: poster.CLOSES - poster.OPENS, height: band)),
                with: .color(Color(hex: poster.OPEN).opacity(poster.OPEN_OPACITY))
            )
            context.fill(Self.underInside, with: .color(Color(hex: poster.INSIDE).opacity(poster.INSIDE_OPACITY * captions)))
            context.stroke(Self.outside, with: .color(Color(hex: poster.OUTSIDE)), style: .round(poster.OUTSIDE_STROKE))
            context.stroke(Self.inside.trimmedPath(from: 0, to: poster.insideDrawn(t: time)), with: .color(Color(hex: poster.INSIDE)), style: .round(poster.INSIDE_STROKE))
            context.opacity = captions
            for label in poster.labels {
                let text = context.resolve(
                    Text(label.text)
                        .font(.system(size: 15, weight: label.isHour ? .semibold : .regular, design: .monospaced))
                        .foregroundStyle(Color(hex: label.color))
                )
                let place = text.measure(in: size)
                let anchor = UnitPoint(x: label.isHour ? 0.5 : 1, y: text.firstBaseline(in: place) / place.height)
                context.draw(text, at: CGPoint(x: label.x, y: label.y), anchor: anchor)
            }
        }
    }

    private static let outside = Path(NightPoster.shared.outside)
    private static let inside = Path(NightPoster.shared.inside)
    private static let underInside: Path = {
        let poster = NightPoster.shared
        var path = inside
        path.addLine(to: CGPoint(x: poster.WIDTH, y: poster.FLOOR))
        path.addLine(to: CGPoint(x: 0, y: poster.FLOOR))
        return path
    }()
}

private extension GraphicsContext {
    /// Un dessin large de `width` tient dans `size`.
    mutating func fit(_ width: Double, in size: CGSize) {
        let scale = size.width / CGFloat(width)
        scaleBy(x: scale, y: scale)
    }
}

private extension StrokeStyle {
    static func round(_ width: Double) -> StrokeStyle {
        StrokeStyle(lineWidth: width, lineCap: .round, lineJoin: .round)
    }
}

// MARK: - Le cadre et les textes des affiches

/// Une affiche. `content` reçoit le temps écoulé depuis qu'on lit son titre, puis la longueur dans la page d'un de ses points
/// (`PosterFrame`). Elle s'anime une seule fois, pendant `duration` secondes, et se montre finie si les animations sont réduites.
private struct Poster<Content: View>: View {
    let project: OtherProject
    let background: Color
    let duration: Double
    @ViewBuilder let content: (_ time: Double, _ unit: CGFloat) -> Content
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
                TimelineView(.animation(paused: isStill || isOver || seenAt == nil)) { timeline in
                    ZStack(alignment: .bottom) { content(time(at: timeline.date), unit) }
                }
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

    private func time(at date: Date) -> Double {
        isStill || isOver ? duration : min(duration, date.timeIntervalSince(seenAt ?? date))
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
