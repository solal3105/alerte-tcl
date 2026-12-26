import Shared
import UIKit

/// Les miniatures de la carte (`MapMiniature`) : le moteur 3D les peint une par une, quand la carte les demande, sans jamais
/// faire attendre l'interface. Elle les déplace et les redresse ensuite comme n'importe quelle image. Parité Android
/// MiniatureStore.
@MainActor
final class MiniatureStore {
    /// Les images déjà peintes, jusqu'à une soixantaine de mégaoctets.
    private let images: NSCache<MiniaturePicture, CGImage>
    private var orders = MiniatureOrders()
    /// Quand la carte montrait les rues pour la dernière fois ; `nil` si les modèles ont rendu leur mémoire.
    private var lastNeeded: CFTimeInterval?
    private let painter = StillPainter(priority: .userInitiated)

    init() {
        images = NSCache()
        images.totalCostLimit = 60_000_000
    }

    /// Un passage de la carte sur ses véhicules : `show` demande leurs images, puis celles qui manquent se peignent.
    func pass(_ show: () -> Void) {
        orders.renew()
        show()
        paint()
    }

    /// Cette image ; `nil` tant qu'elle n'est pas peinte.
    /// - Parameter gap: de combien se trompe celle qu'on montre en attendant ; `nil` si on n'en montre aucune.
    func image(of picture: MiniaturePicture, gap: Double?) -> CGImage? {
        if let image = images.object(forKey: picture) { return image }
        orders.ask(picture: picture, gap: gap.map { KotlinDouble(double: $0) })
        return nil
    }

    private func paint() {
        // En arrière-plan, le téléphone interdit la carte graphique
        guard UIApplication.shared.applicationState != .background else { return }
        let orders = orders
        while let picture = orders.next() {
            let side = Int(picture.pixels)
            painter.paint(picture.model) { vehicle, renderer in
                try renderer.picture(vehicle.miniature(picture: picture), width: side, height: side)
            } onPainted: { [weak self] image in
                guard let self else { return }
                if let image { images.setObject(image, forKey: picture, cost: image.bytesPerRow * image.height) }
                orders.finish(picture: picture, isPainted: image != nil)
                paint()
            }
        }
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
        orders = MiniatureOrders()
        painter.rest()
    }
}
