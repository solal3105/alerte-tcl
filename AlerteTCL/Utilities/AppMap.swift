import MapKit
import Shared
import SwiftUI

// Ce que partagent les cartes UIKit de l'application : la carte Transport (`LiveMapRepresentable`) et celles des lieux (`PlacesMap`).

extension MKMapView {
    /// Une carte avec notre position, sans boussole, ni échelle, ni commerces.
    static func forApp(delegate: MKMapViewDelegate, isSatellite: Bool) -> MKMapView {
        let map = MKMapView(frame: .zero)
        map.delegate = delegate
        map.showsUserLocation = true
        map.showsCompass = false
        map.showsScale = false
        map.showSatellite(isSatellite)
        return map
    }

    func showSatellite(_ isSatellite: Bool) {
        if isSatellite {
            preferredConfiguration = MKImageryMapConfiguration(elevationStyle: .realistic)
        } else {
            let plan = MKStandardMapConfiguration(elevationStyle: .flat, emphasisStyle: .default)
            plan.pointOfInterestFilter = .excludingAll
            preferredConfiguration = plan
        }
    }

    /// Toute la place proposée, comme la `Map` de SwiftUI : la taille que la carte se donne elle-même la réduirait.
    static func size(in proposal: ProposedViewSize) -> CGSize {
        proposal.replacingUnspecifiedDimensions(by: UIScreen.main.bounds.size)
    }

    /// Niveau de zoom (grille partagée `MapStyle`), le même que la carte soit tournée, inclinée ou non.
    var zoomLevel: Double {
        let degrees = 360 * groundWidth(at: bounds.midY) / MKMapSize.world.width
        return MapStyle.shared.zoomLevel(longitudeDelta: degrees, widthPoints: Double(bounds.width))
    }

    /// De combien le sol rapetisse à chaque point d'écran vers le haut, sa taille au milieu valant 1 (`MiniatureCamera`).
    var shrink: Double {
        let step = bounds.height / 4
        return (groundWidth(at: bounds.midY) / groundWidth(at: bounds.midY + step) - 1) / step
    }

    func offsetFromCenter(of coordinate: CLLocationCoordinate2D) -> CGPoint {
        let place = convert(coordinate, toPointTo: self)
        return CGPoint(x: place.x - bounds.midX, y: place.y - bounds.midY)
    }

    /// Ce que l'écran montre d'un bord à l'autre à cette hauteur, en points de carte.
    private func groundWidth(at y: CGFloat) -> Double {
        let left = MKMapPoint(convert(CGPoint(x: bounds.minX, y: y), toCoordinateFrom: self))
        let right = MKMapPoint(convert(CGPoint(x: bounds.maxX, y: y), toCoordinateFrom: self))
        return hypot(right.x - left.x, right.y - left.y)
    }
}
