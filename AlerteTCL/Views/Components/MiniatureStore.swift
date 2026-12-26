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
    private let painter = StillPainter(priority: .utility)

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
        painter.paint(model) { vehicle, renderer in
            try renderer.picture(vehicle.miniature(direction: direction, light: light, pixels: pixels), width: Int(pixels), height: Int(pixels))
        } onPainted: { [weak self] picture in
            guard let self, let picture else { return }
            pictures.setObject(picture, forKey: key as NSString, cost: picture.bytesPerRow * picture.height)
            expected.remove(key)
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
