import QuartzCore

/// Une horloge calée sur les images de l'écran. Un minuteur ordinaire dérive de quelques millisecondes à chaque top, et cela se
/// voit sur un véhicule qui avance lentement.
@MainActor
final class AnimationClock: NSObject {
    private let rate: Float
    private let onTick: (CFTimeInterval) -> Void
    private var link: CADisplayLink?

    /// - Parameters:
    ///   - rate: le nombre de tops par seconde.
    ///   - onTick: reçoit l'instant du top suivant, celui où l'image préparée maintenant aura fini de se montrer.
    init(rate: Float, onTick: @escaping (CFTimeInterval) -> Void) {
        self.rate = rate
        self.onTick = onTick
    }

    var isRunning: Bool { link != nil }

    func start() {
        guard link == nil else { return }
        let link = CADisplayLink(target: self, selector: #selector(tick))
        link.preferredFrameRateRange = CAFrameRateRange(minimum: rate, maximum: rate, preferred: rate)
        link.add(to: .main, forMode: .common)
        self.link = link
    }

    /// À appeler avant de se séparer de l'horloge : tant qu'elle bat, le système la garde.
    func stop() {
        link?.invalidate()
        link = nil
    }

    @objc private func tick(_ link: CADisplayLink) {
        onTick(link.targetTimestamp)
    }
}
