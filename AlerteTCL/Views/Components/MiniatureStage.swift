import QuartzCore
import Shared
import UIKit

/// La miniature en 3D du véhicule suivi sur la carte (`LiveMiniature`) : sa toile va avec le marqueur de ce véhicule, et se repeint
/// à chaque image de l'écran tant qu'elle change.
@MainActor
final class MiniatureStage {
    let canvas = CAMetalLayer()
    /// Faux tant que sa première image n'est pas prête : le véhicule garde alors son marqueur.
    private(set) var isPainted = false
    private var stage: VehicleStage<LiveMiniature>?
    private lazy var clock = AnimationClock(rate: 60) { [weak self] time in
        self?.stage?.draw { $0.frame(now: time) }
    }

    /// - Parameter onPainted: appelé une fois, quand sa première image est prête.
    init(model: VehicleModel, line: String, onPainted: @escaping () -> Void) {
        let isStill = UIAccessibility.isReduceMotionEnabled
        stage = VehicleStage(file: MapMiniature.shared.file(model: model), layer: canvas) {
            LiveMiniature(model: $0, line: line, isStill: isStill)
        } onShown: { [weak self] in
            self?.isPainted = true
            onPainted()
        }
    }

    /// Comment la carte le montre à partir de maintenant.
    ///
    /// - Parameter glide: le temps qu'il a pour y venir ; 0 quand la carte bouge, il la suit alors sur-le-champ.
    func look(_ view: MiniatureView, light: StageLight, pixels: Int32, glide: TimeInterval) {
        let now = CACurrentMediaTime()
        stage?.act { $0.look(view: view, light: light, pixels: pixels, now: now, glide: glide) }
    }

    /// On le touche : il réagit.
    func touch() {
        stage?.act { $0.touch() }
    }

    /// Sa toile a pu perdre son image, en changeant de marqueur ou en arrière-plan : elle se repeint.
    func refresh() {
        stage?.act { $0.refresh() }
    }

    func start() {
        refresh()
        clock.start()
    }

    /// À appeler avant de s'en séparer, et quand la carte est cachée.
    func stop() {
        clock.stop()
    }
}
