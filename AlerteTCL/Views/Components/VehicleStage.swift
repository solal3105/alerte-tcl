import Foundation
import QuartzCore
import Shared

/// La scène du véhicule d'une fiche : une file à elle charge le modèle, l'anime et le peint, sans jamais faire attendre
/// l'interface. Si le téléphone n'y arrive pas, rien ne s'affiche et le dessin fixe reste en place. Parité Android
/// VehicleStage.
final class VehicleStage {
    private let queue = DispatchQueue(label: "vehicule-3d", qos: .userInteractive, autoreleaseFrequency: .workItem)
    private let turn = DispatchSemaphore(value: 1)
    private let layer: CAMetalLayer
    private var onShown: (() -> Void)?
    private var renderer: VehicleRenderer?
    private var vehicle: LiveVehicle?
    private var light: StageLight

    /// - Parameters:
    ///   - prepare: fait le véhicule à partir de son modèle.
    ///   - onShown: appelé une fois, sur l'interface, quand la première image est à l'écran.
    init(model: VehicleModel, light: StageLight, layer: CAMetalLayer, prepare: @escaping (Model3D) -> LiveVehicle, onShown: @escaping () -> Void) {
        self.layer = layer
        self.light = light
        self.onShown = onShown
        queue.async { [self] in
            do {
                guard let file = Model3D.companion.load(name: model.key) else { throw VehicleRenderer.Failure.model }
                let vehicle = prepare(file)
                renderer = try VehicleRenderer(model: file, mouthIndices: vehicle.mouthIndices)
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
    func draw(at time: CFTimeInterval, size: CGSize) {
        let (width, height) = (Int(size.width), Int(size.height))
        guard width > 0, height > 0, turn.wait(timeout: .now()) == .success else { return }
        queue.async { [self] in
            defer { turn.signal() }
            guard let renderer, let vehicle else { return }
            let frame = vehicle.frame(now: time, light: light, width: Int32(width), height: Int32(height))
            do {
                if try renderer.draw(frame, width: width, height: height, on: layer, onShown: onShown) { onShown = nil }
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
