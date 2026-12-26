import Foundation
import Shared

/// Peint des véhicules immobiles (`StillVehicle`) sur une file à lui, sans rien montrer ni faire attendre l'interface ; chaque
/// modèle n'y est chargé qu'une fois. Parité Android StillPainter.
final class StillPainter {
    private let queue: DispatchQueue
    private var easels: [VehicleModel: (vehicle: StillVehicle, renderer: VehicleRenderer)] = [:]

    init(priority: DispatchQoS) {
        queue = DispatchQueue(label: "peintre", qos: priority, autoreleaseFrequency: .workItem)
    }

    /// - Parameter onPainted: reçoit, sur l'interface, ce que `work` a peint ; rien si le téléphone n'y arrive pas.
    func paint<Picture>(_ model: VehicleModel, work: @escaping (StillVehicle, VehicleRenderer) throws -> Picture, onPainted: @escaping (Picture?) -> Void) {
        queue.async { [self] in
            var picture: Picture?
            do {
                let easel = try easel(for: model)
                picture = try work(easel.vehicle, easel.renderer)
            } catch {
                AppLogger.error("Le véhicule \(model.key) ne se peint pas : \(error)")
            }
            DispatchQueue.main.async { [picture] in onPainted(picture) }
        }
    }

    /// Les modèles rendent leur mémoire.
    func rest() {
        queue.async { [self] in easels.removeAll() }
    }

    private func easel(for model: VehicleModel) throws -> (vehicle: StillVehicle, renderer: VehicleRenderer) {
        if let easel = easels[model] { return easel }
        guard let file = Model3D.companion.load(name: model.key) else { throw VehicleRenderer.Failure.model }
        let vehicle = StillVehicle(model: file)
        let easel = (vehicle: vehicle, renderer: try VehicleRenderer(model: file, mouthIndices: vehicle.mouthIndices))
        easels[model] = easel
        return easel
    }
}
