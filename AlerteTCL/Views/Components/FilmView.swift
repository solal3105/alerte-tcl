import AVFoundation
import Combine
import Shared
import SwiftUI

/// Un petit film de la mascotte (`Film`, module partagé) : son image fixe, qui s'anime quand c'est son tour. Le système lit la
/// vidéo de son côté : l'application ne calcule rien, et ce qu'elle fait au même moment ne la saccade pas. L'image reste fixe
/// avec « Réduire les animations » et hors de l'écran. Décoratif (parité Android FilmView).
struct FilmView: View {
    let film: Film
    var isPlaying = true
    /// Appelé quand le film est fini ; sans lui, le film recommence.
    var onEnd: (() -> Void)?
    @State private var isOnScreen = false
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var isStill

    var body: some View {
        FilmScreen(
            film: film, isNight: colorScheme == .dark,
            isPlaying: isPlaying && isOnScreen && scenePhase != .background && !isStill, onEnd: onEnd
        )
        .aspectRatio(film.width / film.height, contentMode: .fit)
        .frame(maxWidth: film.width, maxHeight: film.height)
        .onAppear { isOnScreen = true }
        .onDisappear { isOnScreen = false }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

private struct FilmScreen: UIViewRepresentable {
    let film: Film
    let isNight: Bool
    let isPlaying: Bool
    let onEnd: (() -> Void)?

    func makeUIView(context: Context) -> FilmScreenView { FilmScreenView() }

    func updateUIView(_ view: FilmScreenView, context: Context) {
        view.onEnd = onEnd
        view.show(film, isNight: isNight)
        if isPlaying { view.play() } else { view.stop() }
    }

    static func dismantleUIView(_ view: FilmScreenView, coordinator: ()) {
        view.stop()
    }
}

/// L'image fixe et, par-dessus, la vidéo : elles se remplacent quand la vidéo est prête, puis quand elle s'arrête.
private final class FilmScreenView: UIView {
    var onEnd: (() -> Void)?
    private let still = UIImageView()
    private let screen = AVPlayerLayer()
    private var movie: URL?
    private var signals: Set<AnyCancellable> = []

    /// Un film n'a pas de son : il ne coupe pas la musique qu'on écoute.
    private static let keepsMusic: Void = { try? AVAudioSession.sharedInstance().setCategory(.ambient) }()

    init() {
        super.init(frame: .zero)
        still.contentMode = .scaleAspectFit
        addSubview(still)
        // Le format qui garde la transparence de la vidéo
        screen.pixelBufferAttributes = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]
        layer.addSublayer(screen)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) n'est pas utilisé") }

    override func layoutSubviews() {
        super.layoutSubviews()
        still.frame = bounds
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        screen.frame = bounds
        CATransaction.commit()
    }

    func show(_ film: Film, isNight: Bool) {
        let movie = Bundle.main.url(forResource: film.key + (isNight ? "-nuit" : ""), withExtension: "mov", subdirectory: "Films")
        guard movie != self.movie else { return }
        stop()
        self.movie = movie
        still.image = UIImage(named: "Films/\(film.key)")
    }

    func play() {
        guard screen.player == nil, let movie else { return }
        _ = Self.keepsMusic
        let player = AVPlayer(url: movie)
        player.actionAtItemEnd = .none
        player.automaticallyWaitsToMinimizeStalling = false
        player.allowsExternalPlayback = false
        player.preventsDisplaySleepDuringVideoPlayback = false
        screen.player = player
        screen.publisher(for: \.isReadyForDisplay)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] isReady in self?.still.isHidden = isReady }
            .store(in: &signals)
        NotificationCenter.default.publisher(for: AVPlayerItem.didPlayToEndTimeNotification, object: player.currentItem)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] _ in self?.finish() }
            .store(in: &signals)
        player.play()
    }

    func stop() {
        signals.removeAll()
        still.isHidden = false
        screen.player = nil
    }

    private func finish() {
        if let onEnd { onEnd() } else { screen.player?.seek(to: .zero) }
    }
}
