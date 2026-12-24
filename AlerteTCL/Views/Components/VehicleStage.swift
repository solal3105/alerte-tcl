import Foundation
import QuartzCore
import Shared

/// La scène d'un véhicule en 3D : une file à elle charge le modèle, l'anime et le peint, sans jamais faire attendre
/// l'interface. Si le téléphone n'y arrive pas, rien ne s'affiche et l'écran garde ce qu'il montre à la place. Parité
/// Android VehicleStage.
final class VehicleStage<Vehicle: LiveVehicle> {
    private let queue = DispatchQueue(label: "vehicule-3d", qos: .userInteractive, autoreleaseFrequency: .workItem)
    private let turn = DispatchSemaphore(value: 1)
    private let layer: CAMetalLayer
    private var onShown: (() -> Void)?
    private let onFailure: () -> Void
    private var renderer: VehicleRenderer?
    private var vehicle: Vehicle?
    private var light: StageLight

    /// - Parameters:
    ///   - prepare: fait le véhicule à partir de son modèle.
    ///   - onShown: appelé une fois, sur l'interface, quand la première image est à l'écran.
    ///   - onFailure: appelé sur l'interface si le téléphone ne sait pas dessiner la 3D.
    init(
        model: VehicleModel, light: StageLight, layer: CAMetalLayer, prepare: @escaping (Model3D) -> Vehicle,
        onShown: @escaping () -> Void, onFailure: @escaping () -> Void
    ) {
        self.layer = layer
        self.light = light
        self.onShown = onShown
        self.onFailure = onFailure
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

    /// Un geste du doigt, ou ce que l'écran demande au véhicule.
    func act(_ action: @escaping (Vehicle) -> Void) {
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
        DispatchQueue.main.async(execute: onFailure)
    }
}
