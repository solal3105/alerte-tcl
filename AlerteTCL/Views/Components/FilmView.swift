import AVFoundation
import Combine
import Shared
import SwiftUI

/// Un petit film de la mascotte (`Film`, module partagé) : son image fixe, qui s'anime quand c'est son tour. Le système lit la
/// vidéo de son côté : l'application ne calcule rien, et ce qu'elle fait au même moment ne la saccade pas. L'image reste fixe
/// avec « Réduire les animations » et hors de l'écran. Décoratif (parité Android FilmView).
struct FilmView: View {
    let film: Film
    /// Sa largeur à l'écran, si ce n'est pas la sienne.
    var width: CGFloat?
    var isPlaying = true
    /// Appelé quand le film est fini ; sans lui, le film recommence.
    var onEnd: (() -> Void)?
    @State private var isOnScreen = false
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var isStill

    var body: some View {
        let shape = CGFloat(film.width / film.height)
        let shownWidth = width ?? CGFloat(film.width)
        FilmScreen(film: film, isNight: colorScheme == .dark, isPlaying: isPlaying && isOnScreen && !isStill, onEnd: onEnd)
            .aspectRatio(shape, contentMode: .fit)
            .frame(maxWidth: shownWidth, maxHeight: shownWidth / shape)
            .onAppear { isOnScreen = true }
            .onDisappear { isOnScreen = false }
            .allowsHitTesting(film.answersFrom != nil)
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

/// L'image fixe et, par-dessus, la vidéo : elles se remplacent quand la vidéo est prête, puis quand elle s'arrête. En
/// arrière-plan, la vidéo attend, et reprend où elle en était.
final class FilmScreenView: UIView {
    /// La vidéo remplace l'image fixe.
    var onShown: (() -> Void)?
    var onEnd: (() -> Void)?
    private let still = UIImageView()
    private let screen = AVPlayerLayer()
    private var movie: URL?
    private var start = CMTime.zero
    private var answer: CMTime?
    private var opening: Task<Void, Never>?
    private var signals: Set<AnyCancellable> = []

    /// Un film n'a pas de son : il ne coupe pas la musique qu'on écoute.
    nonisolated private static let keepsMusic: Void = { try? AVAudioSession.sharedInstance().setCategory(.ambient) }()

    init() {
        super.init(frame: .zero)
        still.contentMode = .scaleAspectFit
        addSubview(still)
        // Le format qui garde la transparence de la vidéo
        screen.pixelBufferAttributes = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]
        layer.addSublayer(screen)
        addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(touch)))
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
        let movie = Bundle.main.url(forResource: film.key + (isNight && film.hasNight ? "-nuit" : ""), withExtension: "mov", subdirectory: "Films")
        guard movie != self.movie else { return }
        stop()
        self.movie = movie
        start = Self.time(film.loopsFrom)
        answer = film.answersFrom.map { Self.time($0.doubleValue) }
        still.image = UIImage(named: "Films/\(film.key)")
    }

    /// Ouvrir une vidéo prend du temps au système : l'interface n'attend pas, l'image fixe reste en place jusque-là.
    func play() {
        guard opening == nil, let movie else { return }
        opening = Task { [weak self] in
            let video = await Task.detached(priority: .userInitiated) {
                _ = Self.keepsMusic
                let video = AVURLAsset(url: movie)
                _ = try? await video.load(.duration, .tracks)
                return video
            }.value
            if !Task.isCancelled { self?.play(video) }
        }
    }

    private func play(_ video: AVAsset) {
        let player = AVPlayer(playerItem: AVPlayerItem(asset: video))
        player.actionAtItemEnd = .none
        player.automaticallyWaitsToMinimizeStalling = false
        player.allowsExternalPlayback = false
        player.preventsDisplaySleepDuringVideoPlayback = false
        screen.player = player
        screen.publisher(for: \.isReadyForDisplay)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] isReady in
                self?.still.isHidden = isReady
                if isReady { self?.onShown?() }
            }
            .store(in: &signals)
        on(AVPlayerItem.didPlayToEndTimeNotification, of: player.currentItem) { $0.finish() }
        on(UIApplication.didEnterBackgroundNotification) { $0.screen.player?.pause() }
        on(UIApplication.willEnterForegroundNotification) { $0.screen.player?.play() }
        player.play()
    }

    func stop() {
        opening?.cancel()
        opening = nil
        signals.removeAll()
        still.isHidden = false
        screen.player = nil
    }

    private func on(_ signal: Notification.Name, of sender: AnyObject? = nil, _ action: @escaping (FilmScreenView) -> Void) {
        NotificationCenter.default.publisher(for: signal, object: sender)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] _ in
                if let self { action(self) }
            }
            .store(in: &signals)
    }

    private func finish() {
        if let onEnd { onEnd() } else { seek(to: start) }
    }

    /// On le touche : s'il n'est pas déjà occupé, il réagit.
    @objc private func touch() {
        if let answer, let player = screen.player, player.currentTime() >= start { seek(to: answer) }
    }

    private func seek(to moment: CMTime) {
        screen.player?.seek(to: moment, toleranceBefore: .zero, toleranceAfter: .zero)
    }

    private static func time(_ seconds: Double) -> CMTime { CMTime(seconds: seconds, preferredTimescale: 600) }
}
