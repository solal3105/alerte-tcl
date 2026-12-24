import Shared
import UIKit

/// Les miniatures de la carte (`MapMiniature`) : le moteur 3D les peint une par une, quand la carte les demande, sans jamais
/// faire attendre l'interface. Elle les déplace ensuite comme n'importe quel repère. Parité Android MiniatureStore.
@MainActor
final class MiniatureStore {
    /// Les images déjà peintes, jusqu'à une quarantaine de mégaoctets.
    private let pictures: NSCache<NSString, CGImage>
    private var expected: Set<String> = []
    /// Quand la carte montrait les rues pour la dernière fois ; `nil` si les modèles ont rendu leur mémoire.
    private var lastNeeded: CFTimeInterval?
    private let painter = MiniaturePainter()

    init() {
        pictures = NSCache()
        pictures.totalCostLimit = 40_000_000
    }

    /// Ce véhicule tourné vers `direction`, dans une image de `pixels` points de côté ; `nil` tant qu'elle n'est pas peinte.
    func picture(of model: VehicleModel, direction: Int32, light: StageLight, pixels: Int32) -> CGImage? {
        let key = "\(model.key) \(direction) \(light.ordinal) \(pixels)"
        if let picture = pictures.object(forKey: key as NSString) { return picture }
        // En arrière-plan, le téléphone interdit la carte graphique
        guard UIApplication.shared.applicationState != .background, expected.insert(key).inserted else { return nil }
        painter.paint(model, direction: direction, light: light, pixels: pixels) { [weak self] picture in
            self?.pictures.setObject(picture, forKey: key as NSString, cost: picture.bytesPerRow * picture.height)
            self?.expected.remove(key)
        }
        return nil
    }

    /// À chaque top de l'horloge : un moment après que la carte a quitté les rues (`MapMiniature.KEPT_FOR`), les modèles
    /// rendent leur mémoire.
    func tick(at time: CFTimeInterval, showsStreets: Bool) {
        if showsStreets {
            lastNeeded = time
        } else if let lastNeeded, time - lastNeeded > MapMiniature.shared.KEPT_FOR {
            rest()
        }
    }

    /// La carte n'est plus à l'écran : les modèles rendent leur mémoire.
    func rest() {
        lastNeeded = nil
        expected.removeAll()
        painter.rest()
    }
}

/// Peint sur une file à lui ; chaque modèle n'y est chargé qu'une fois.
private final class MiniaturePainter {
    private let queue = DispatchQueue(label: "miniatures", qos: .utility, autoreleaseFrequency: .workItem)
    private var easels: [VehicleModel: (miniature: Miniature, renderer: VehicleRenderer)] = [:]

    /// - Parameter onPainted: appelé sur l'interface ; jamais, si le téléphone n'y arrive pas.
    func paint(_ model: VehicleModel, direction: Int32, light: StageLight, pixels: Int32, onPainted: @escaping (CGImage) -> Void) {
        queue.async { [self] in
            do {
                let (miniature, renderer) = try easel(for: model)
                let picture = try renderer.picture(miniature.frame(direction: direction, light: light, pixels: pixels), side: Int(pixels))
                DispatchQueue.main.async { onPainted(picture) }
            } catch {
                AppLogger.error("La miniature \(model.key) ne se peint pas : \(error)")
            }
        }
    }

    func rest() {
        queue.async { [self] in easels.removeAll() }
    }

    private func easel(for model: VehicleModel) throws -> (Miniature, VehicleRenderer) {
        if let easel = easels[model] { return easel }
        guard let file = Model3D.companion.load(name: model.key) else { throw VehicleRenderer.Failure.model }
        let miniature = Miniature(model: file)
        let easel = (miniature, try VehicleRenderer(model: file, mouthIndices: miniature.mouthIndices))
        easels[model] = easel
        return easel
    }
}
