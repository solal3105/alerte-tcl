import Foundation
import QuartzCore
import Shared

/// La scène d'un véhicule en 3D : une file à elle charge le modèle, l'anime et le peint, sans jamais faire attendre l'interface.
/// Si le téléphone n'y arrive pas, rien ne s'affiche et ce que l'interface montrait en attendant reste en place. Parité Android
/// VehicleStage.
final class VehicleStage<Cast: Performer> {
    private let queue = DispatchQueue(label: "vehicule-3d", qos: .userInteractive, autoreleaseFrequency: .workItem)
    private let turn = DispatchSemaphore(value: 1)
    private let layer: CAMetalLayer
    private var onShown: (() -> Void)?
    private var renderer: VehicleRenderer?
    private var vehicle: Cast?

    /// - Parameters:
    ///   - file: le nom de son modèle.
    ///   - layer: la toile où il se peint.
    ///   - prepare: fait le véhicule à partir de son modèle.
    ///   - onShown: appelé une fois, sur l'interface, quand la première image est prête.
    init(file: String, layer: CAMetalLayer, prepare: @escaping (Model3D) -> Cast, onShown: @escaping () -> Void) {
        self.layer = layer
        self.onShown = onShown
        VehicleRenderer.prepare(layer)
        queue.async { [self] in
            do {
                guard let model = Model3D.companion.load(name: file) else { throw VehicleRenderer.Failure.model }
                let vehicle = prepare(model)
                renderer = try VehicleRenderer(model: model, mouthIndices: vehicle.mouthIndices)
                self.vehicle = vehicle
            } catch {
                giveUp(error)
            }
        }
    }

    /// Ce que le doigt ou la carte lui demandent.
    func act(_ action: @escaping (Cast) -> Void) {
        queue.async { [self] in
            if let vehicle { action(vehicle) }
        }
    }

    /// Peint l'image que donne `frame`, s'il y en a une ; la saute si la précédente n'est pas finie.
    func draw(_ frame: @escaping (Cast) -> Frame?) {
        guard turn.wait(timeout: .now()) == .success else { return }
        queue.async { [self] in
            defer { turn.signal() }
            guard let renderer, let vehicle, let frame = frame(vehicle) else { return }
            do {
                if try renderer.draw(frame, on: layer, onShown: onShown) { onShown = nil } else { vehicle.refresh() }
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
