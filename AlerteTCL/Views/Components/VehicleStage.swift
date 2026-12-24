import Foundation
import QuartzCore
import Shared

/// La scène d'un véhicule en 3D : une file à elle charge le modèle, l'anime et le peint, sans jamais faire attendre
/// l'interface. Si le téléphone n'y arrive pas, rien ne s'affiche et le dessin fixe reste en place. Parité Android
/// VehicleStage.
final class VehicleStage {
    private let queue = DispatchQueue(label: "vehicule-3d", qos: .userInteractive, autoreleaseFrequency: .workItem)
    private let turn = DispatchSemaphore(value: 1)
    private var onShown: (() -> Void)?
    private var renderer: VehicleRenderer?
    private var vehicle: LiveVehicle?
    private var light: StageLight
    private var lastTime: CFTimeInterval?

    /// - Parameter onShown: appelé une fois, quand la première image est à l'écran.
    init(model: VehicleModel, line: String, destination: String?, isStill: Bool, light: StageLight, layer: CAMetalLayer, onShown: @escaping () -> Void) {
        self.light = light
        self.onShown = onShown
        queue.async { [self] in
            guard let file = Model3D.companion.load(name: model.key) else { return }
            let vehicle = LiveVehicle(model: file, line: line, destination: destination, isStill: isStill)
            do {
                renderer = try VehicleRenderer(model: file, mouthIndices: vehicle.mouthIndices, layer: layer)
                self.vehicle = vehicle
            } catch {
                giveUp(error)
            }
        }
    }

    func setLight(_ light: StageLight) {
        queue.async { self.light = light }
    }

    /// Un geste du doigt.
    func act(_ action: @escaping (LiveVehicle) -> Void) {
        queue.async { [self] in
            if let vehicle { action(vehicle) }
        }
    }

    /// Peint l'image de l'instant `time` ; la saute si la précédente n'est pas finie.
    func draw(at time: CFTimeInterval, width: Int, height: Int) {
        guard width > 0, height > 0, turn.wait(timeout: .now()) == .success else { return }
        queue.async { [self] in
            defer { turn.signal() }
            guard let renderer, let vehicle else { return }
            // Après une pause, le véhicule reprend où il en était au lieu de sauter
            vehicle.advance(dt: lastTime.map { min(time - $0, 0.1) } ?? 0)
            lastTime = time
            let frame = vehicle.frame(light: light, width: Int32(width), height: Int32(height))
            do {
                if try renderer.draw(frame, width: width, height: height, onShown: onShown) { onShown = nil }
            } catch {
                giveUp(error)
            }
        }
    }

    private func giveUp(_ error: Error) {
        AppLogger.error("Le véhicule en 3D ne peut pas s'afficher : \(error)")
        renderer = nil
    }
}
