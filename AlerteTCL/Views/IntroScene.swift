import QuartzCore
import Shared
import SwiftUI

/// La scène de l'accueil : l'icône de l'application, dont le tram se réveille en 3D et dont le disque s'ouvre jusqu'à
/// remplir l'écran, puis les véhicules des lignes choisies. Tout vient de `WelcomeStage` (module partagé). Parité Android
/// IntroScene.
struct IntroScene: View {
    private let progress: IntroProgress
    private let area: StageArea
    private let isStill: Bool
    private let onOpen: () -> Void
    private let onGone: (Int32) -> Void

    @State private var stage: WelcomeStage
    @State private var isInIcon: Bool
    @State private var isMoving = true
    @Environment(\.colorScheme) private var colorScheme

    /// Ce que montre la scène : l'étape et la place qu'elle laisse aux véhicules.
    private struct Shot: Equatable {
        let step: IntroStep
        let area: StageArea
    }

    /// - Parameters:
    ///   - onOpen: l'icône s'ouvre ; la carte du bas peut monter.
    ///   - onGone: ce véhicule est sorti de l'image.
    init(progress: IntroProgress, area: StageArea, isStill: Bool, onOpen: @escaping () -> Void, onGone: @escaping (Int32) -> Void) {
        self.progress = progress
        self.area = area
        self.isStill = isStill
        self.onOpen = onOpen
        self.onGone = onGone
        _stage = State(initialValue: WelcomeStage(step: progress.step, area: area, startsInIcon: true, isStill: isStill))
        _isInIcon = State(initialValue: !isStill)
    }

    var body: some View {
        ZStack(alignment: .top) {
            TimelineView(.animation(paused: !isMoving)) { _ in
                let now = CACurrentMediaTime()
                IntroBackdrop(disc: stage.backdrop(now: now), night: colorScheme == .dark ? stage.opening(now: now) : 0)
            }
            ForEach(progress.cast.members, id: \.id) { member in
                StagedVehicle(member: member, stage: stage, onReady: { isInIcon = false }, onGone: { onGone(member.id) })
                    .frame(height: area.canvasHeight)
            }
            icon
        }
        .accessibilityHidden(true)
        .task(id: isInIcon) {
            guard !isInIcon else { return }
            stage.open(now: CACurrentMediaTime())
            if !isStill { try? await Task.sleep(for: .seconds(WelcomeStage.companion.OPENS_AFTER)) }
            onOpen()
        }
        .task(id: Shot(step: progress.step, area: area)) {
            stage.show(step: progress.step, area: area, now: CACurrentMediaTime())
            isMoving = true
            while !stage.isSettled(now: CACurrentMediaTime()), !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(100))
            }
            if !Task.isCancelled { isMoving = false }
        }
    }

    /// L'icône telle qu'on la touche sur le téléphone, jusqu'à la première image du même tram en 3D.
    private var icon: some View {
        let backdrop = IconBackdrop(width: area.width, height: area.height)
        return Image("IconeAccueil")
            .resizable()
            .frame(width: backdrop.size, height: backdrop.size)
            .position(x: backdrop.centerX, y: backdrop.centerY)
            .opacity(isInIcon ? 1 : 0)
            .animation(.linear(duration: 0.12), value: isInIcon)
            .allowsHitTesting(false)
    }
}

/// Un véhicule de la scène : il change de girouette ou s'en va quand `member` le dit, et réagit quand on le touche.
private struct StagedVehicle: View {
    private let member: WelcomeCast.Member
    private let onReady: () -> Void
    private let onGone: () -> Void
    @StateObject private var canvas: VehicleCanvasState<WelcomeVehicle>

    init(member: WelcomeCast.Member, stage: WelcomeStage, onReady: @escaping () -> Void, onGone: @escaping () -> Void) {
        self.member = member
        self.onReady = onReady
        self.onGone = onGone
        _canvas = StateObject(wrappedValue: VehicleCanvasState(model: member.vehicle.model) {
            WelcomeVehicle(model: $0, vehicle: member.vehicle, entrance: member.entrance, stage: stage)
        })
    }

    var body: some View {
        VehicleCanvas(state: canvas)
            .onChange(of: member.vehicle) { _, vehicle in
                canvas.act { $0.follow(line: vehicle.line, destination: vehicle.destination) }
            }
            .onChange(of: canvas.isShown || canvas.hasFailed) { _, _ in onReady() }
            .task {
                // L'icône attend un téléphone lent ; celui qui ne sait pas dessiner la 3D passe tout de suite à la suite
                try? await Task.sleep(for: .seconds(8))
                if !Task.isCancelled { onReady() }
            }
            .task(id: member.isLeaving) {
                guard member.isLeaving else { return }
                canvas.act { $0.leave() }
                try? await Task.sleep(for: .seconds(WelcomeVehicle.companion.GONE_AFTER))
                if !Task.isCancelled { onGone() }
            }
    }
}

/// Le disque vert de l'icône, son anneau, son secteur bleu et l'ombre peinte sous le tram ; `night` va de 0 à 1.
private struct IntroBackdrop: View {
    let disc: IconBackdrop.Disc
    let night: Double

    var body: some View {
        Canvas { context, _ in
            let center = CGPoint(x: disc.x, y: disc.y)
            let edge = square(around: center, disc.radius)
            let tip = CGPoint(x: disc.tipX, y: disc.tipY)
            let sector = Path { path in
                path.move(to: tip)
                path.addRelativeArc(center: center, radius: disc.ringRadius, startAngle: .degrees(disc.sectorStart), delta: .degrees(disc.sectorSweep))
                path.closeSubpath()
            }
            let heights: [CGFloat] = [0, 0.45, 1]
            for (isNight, opacity) in [(false, 1), (true, night)] where opacity > 0 {
                let green = AppColors.shared.iconGreen.map { Color(hex: $0.hex(darkTheme: isNight)) }
                let blue = AppColors.shared.iconBlue.map { Color(hex: $0.hex(darkTheme: isNight)) }
                let meadow = Gradient(stops: zip(green, heights).map { Gradient.Stop(color: $0, location: $1) })
                context.opacity = opacity
                context.fill(Path(ellipseIn: square(around: center, disc.ringRadius)), with: .linearGradient(meadow, startPoint: CGPoint(x: center.x, y: edge.minY), endPoint: CGPoint(x: center.x, y: edge.maxY)))
                context.fill(sector, with: .radialGradient(Gradient(colors: blue), center: tip, startRadius: 0.756 * disc.radius, endRadius: 1.428 * disc.radius))
            }
            context.opacity = 0.62 * (1 - 0.9 * night)
            context.stroke(Path(ellipseIn: square(around: center, (disc.radius + disc.ringRadius) / 2)), with: .color(.white), lineWidth: disc.ringRadius - disc.radius)
            if disc.shadow > 0 {
                context.opacity = disc.shadow
                context.clip(to: Path(ellipseIn: edge))
                context.draw(Image("IconeOmbre"), in: edge)
            }
        }
    }

    private func square(around center: CGPoint, _ radius: Double) -> CGRect {
        CGRect(x: center.x - radius, y: center.y - radius, width: 2 * radius, height: 2 * radius)
    }
}
