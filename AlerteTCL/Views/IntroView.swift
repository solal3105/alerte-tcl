import Shared
import SwiftUI

/// L'accueil (`Intro`, module partagé), posé par-dessus la carte : l'icône de l'application s'ouvre et son tram en sort en
/// 3D ; dans une carte en bas de l'écran, on fait connaissance, on choisit les lignes à suivre, puis on donne sa position ou
/// non. À la fin, tout le monde s'en va et la vraie carte apparaît (parité Android IntroOverlay.kt, règles dans DESIGN.md).
struct IntroView: View {
    /// La dernière étape est à l'écran, et rien n'y bouge plus : la carte peut se charger dessous.
    let onLastStep: () -> Void
    let onFinish: () -> Void

    @State private var progress: IntroProgress
    @State private var isOpen = false
    @State private var isLeaving = false
    @State private var cardHeight: CGFloat = 0
    /// La carte se découvre par un disque qui grandit, comme l'icône au début.
    @State private var hole = 0.0
    @ObservedObject private var location = LocationService.shared
    @EnvironmentObject private var viewModel: AlertViewModel
    @Environment(\.accessibilityReduceMotion) private var isStill

    init(steps: [IntroStep], onLastStep: @escaping () -> Void, onFinish: @escaping () -> Void) {
        self.onLastStep = onLastStep
        self.onFinish = onFinish
        _progress = State(initialValue: IntroProgress(steps: steps))
    }

    var body: some View {
        GeometryReader { geometry in
            let insets = geometry.safeAreaInsets
            let width = geometry.size.width + insets.leading + insets.trailing
            let height = geometry.size.height + insets.top + insets.bottom
            let mapCenter = insets.top + geometry.size.height / 2
            ZStack(alignment: .bottom) {
                Color(.systemBackground)
                if cardHeight > 0 {
                    IntroScene(
                        cast: progress.cast,
                        shot: progress.shot(width: width, height: height, statusBar: insets.top, card: cardHeight, mapCenter: mapCenter),
                        isStill: isStill, onOpen: { isOpen = true }, onGone: { progress = progress.without(id: $0) }
                    )
                }
                card(screen: height, homeBar: insets.bottom)
                    .offset(y: isOpen && !isLeaving ? 0 : cardHeight + 40)
                    .animation(.settling, value: isOpen && !isLeaving)
                if progress.canGoBack && !isLeaving {
                    MapGlassButton(systemImage: "chevron.left") { progress = progress.back() }
                        .accessibilityLabel("Retour")
                        .padding(.leading, 16)
                        .padding(.top, insets.top + 4)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                }
            }
            .frame(width: width, height: height)
            .clipShape(ScreenWithHole(opening: hole, center: CGPoint(x: width / 2, y: mapCenter)), style: FillStyle(eoFill: true))
            .ignoresSafeArea()
        }
        .task(id: isOpen && progress.isLast) {
            guard isOpen, progress.isLast else { return }
            try? await Task.sleep(for: .milliseconds(900))
            if !Task.isCancelled { onLastStep() }
        }
        .onChange(of: location.authorizationStatus) { _, answer in
            if answer != .notDetermined { finish(.position) }
        }
    }

    // MARK: La carte du bas

    private func card(screen: CGFloat, homeBar: CGFloat) -> some View {
        let shape = UnevenRoundedRectangle(topLeadingRadius: 34, topTrailingRadius: 34, style: .continuous)
        return ZStack(alignment: .bottom) {
            shape
                .fill(Color(.systemBackground))
                .shadow(color: .black.opacity(0.10), radius: 15, y: -6)
                .frame(height: cardHeight)
            // Chaque page est tout de suite à sa place ; la carte la découvre en changeant de hauteur
            ZStack(alignment: .bottom) {
                page(screen: screen, homeBar: homeBar)
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { cardHeight = $0 }
                    .id(progress.index)
                    .transition(.opacity)
            }
            .frame(maxHeight: .infinity, alignment: .bottom)
            .mask(alignment: .bottom) { shape.frame(height: cardHeight) }
        }
        .animation(.settling, value: cardHeight)
        .animation(.easeOut(duration: 0.22), value: progress.index)
    }

    private func page(screen: CGFloat, homeBar: CGFloat) -> some View {
        let step = progress.step
        let limits = IntroProgress.companion
        return AtMost(height: step == .lines ? limits.linesCardHeight(screenHeight: screen) : limits.tallestCard(screenHeight: screen)) {
            IntroCard(
                step: step, followsLines: !viewModel.subscriptionService.subscriptions.isEmpty,
                onMain: { answer(step) }, onSkip: { finish(step) }
            ) {
                if step == .lines {
                    IntroLines { progress = progress.choosing(line: $0, isChosen: $1, network: $2) }
                } else {
                    // Très grande taille de texte : le texte défile et les boutons restent à l'écran
                    ViewThatFits(in: .vertical) {
                        IntroText(step: step)
                        ScrollView { IntroText(step: step) }
                    }
                }
            }
            .padding(.bottom, max(homeBar, 16))
        }
    }

    // MARK: Avancer

    private func answer(_ step: IntroStep) {
        switch step {
        case .lines:
            Task {
                await NotificationService.shared.requestPermission()
                finish(step)
            }
        case .position:
            // La réponse au téléphone fait avancer
            location.requestPermission()
        default:
            finish(step)
        }
    }

    /// Passe à la suite ; sans effet si cette étape n'est plus à l'écran, comme après deux touchers.
    private func finish(_ step: IntroStep) {
        guard step == progress.step, !isLeaving else { return }
        guard progress.isLast else {
            progress = progress.next()
            return
        }
        progress = progress.ending(isLocated: location.isLocationAvailable)
        isLeaving = true
        onLastStep()
        guard !isStill else { return onFinish() }
        withAnimation(.easeInOut(duration: 0.5).delay(WelcomeStage.companion.MAP_OPENS_AFTER)) { hole = 1 } completion: { onFinish() }
    }
}

private extension Animation {
    static let settling = Animation.timingCurve(0.22, 1, 0.36, 1, duration: 0.55)
}

/// Laisse à son contenu la hauteur dont il a besoin, sans dépasser `height`.
private struct AtMost: Layout {
    let height: CGFloat

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        subviews.first?.sizeThatFits(room(for: proposal.width)) ?? .zero
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        subviews.first?.place(at: bounds.origin, proposal: room(for: bounds.width))
    }

    private func room(for width: CGFloat?) -> ProposedViewSize {
        ProposedViewSize(width: width, height: height)
    }
}

/// Tout l'écran, moins le disque par où la vraie carte apparaît, ouvert là où elle met notre position.
private struct ScreenWithHole: Shape {
    var opening: Double
    let center: CGPoint

    var animatableData: Double {
        get { opening }
        set { opening = newValue }
    }

    func path(in rect: CGRect) -> Path {
        let radius = opening * hypot(rect.width / 2, max(center.y - rect.minY, rect.maxY - center.y))
        var path = Path(rect)
        path.addEllipse(in: CGRect(x: center.x - radius, y: center.y - radius, width: 2 * radius, height: 2 * radius))
        return path
    }
}
