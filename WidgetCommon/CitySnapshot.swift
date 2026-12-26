import MapKit
import UIKit

/// Une image de la carte du système, sans commerces : celle des chantiers dans leur widget, et la ville derrière « Autour de moi ».
enum CitySnapshot {
    /// Centre de Lyon (place Bellecour), quand la position n'est pas connue.
    static let lyonCenter = CLLocationCoordinate2D(latitude: 45.7578, longitude: 4.8320)

    static func take(region: MKCoordinateRegion, size: CGSize, scale: CGFloat, dark: Bool, showsBuildings: Bool) async -> MKMapSnapshotter.Snapshot? {
        guard size.width > 0, size.height > 0 else { return nil }
        let options = MKMapSnapshotter.Options()
        options.region = region
        options.size = size
        options.scale = scale
        options.pointOfInterestFilter = .excludingAll
        options.showsBuildings = showsBuildings
        options.traitCollection = UITraitCollection(userInterfaceStyle: dark ? .dark : .light)
        do {
            return try await MKMapSnapshotter(options: options).start()
        } catch {
            AppLogger.debug("Image de la carte impossible (\(error.localizedDescription))", category: .service)
            return nil
        }
    }
}
