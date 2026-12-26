import Shared
import UIKit

/// L'image que montre une miniature, et de quel côté elle montre le véhicule.
typealias Miniature = (image: CGImage, picture: MiniaturePicture)

/// Les miniatures de la carte (`MapMiniature`) : le moteur 3D les peint une par une, quand la carte les demande, sans jamais
/// faire attendre l'interface. Elle les déplace et les redresse ensuite comme n'importe quelle image. Parité Android
/// MiniatureStore.
@MainActor
final class MiniatureStore {
    private let album: Album
    private var orders: MiniatureOrders
    /// Quand la carte montrait les rues pour la dernière fois ; `nil` si les modèles ont rendu leur mémoire.
    private var lastNeeded: CFTimeInterval?
    private let painter = StillPainter(priority: .userInitiated)

    init() {
        let album = Album()
        self.album = album
        orders = MiniatureOrders(turns: true) { KotlinBoolean(bool: album[$0] != nil) }
    }

    /// Un passage de la carte sur ses véhicules : `show` demande leurs images, puis celles qui manquent se peignent.
    func pass(_ show: () -> Void) {
        orders.renew()
        show()
        paint()
    }

    /// Ce que montre un véhicule qui voudrait `picture` et montrait `shown` : l'image la plus proche de `view` en attendant la
    /// bonne ; `nil` s'il n'y en a aucune.
    func miniature(_ picture: MiniaturePicture, for view: MiniatureView, shown: Miniature?) -> Miniature? {
        guard let chosen = orders.choose(view: view, picture: picture, shown: shown?.picture), chosen != shown?.picture,
              let image = album[chosen] else { return shown }
        return (image, chosen)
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
                album[picture] = image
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
        orders = orders.afresh()
        album.forgetRoughOnes()
        painter.rest()
    }
}

/// Les images déjà peintes.
private final class Album {
    /// Jusqu'à une soixantaine de mégaoctets : les dernières chassent les autres.
    private let exact = NSCache<MiniaturePicture, CGImage>()
    /// Les ébauches restent toutes : quand la carte tourne vite, les images qui défilent les chasseraient juste avant qu'elles servent.
    private var rough: [MiniaturePicture: CGImage] = [:]

    init() { exact.totalCostLimit = 60_000_000 }

    subscript(picture: MiniaturePicture) -> CGImage? {
        get { picture.isRough ? rough[picture] : exact.object(forKey: picture) }
        set {
            guard let newValue else { return }
            if picture.isRough { rough[picture] = newValue } else { exact.setObject(newValue, forKey: picture, cost: newValue.bytesPerRow * newValue.height) }
        }
    }

    func forgetRoughOnes() { rough.removeAll() }
}
