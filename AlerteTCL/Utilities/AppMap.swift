import MapKit
import Shared
import SwiftUI

// Ce que partagent les cartes UIKit de l'application : la carte Transport (`LiveMapRepresentable`) et celles des lieux (`PlacesMap`).

// MARK: - Amener la carte quelque part

/// Un endroit où amener la carte : elle y va une fois, puis on la déplace comme on veut.
struct MapMove: Equatable {
    private enum Goal {
        case region(MKCoordinateRegion)
        case places([CLLocationCoordinate2D], padding: UIEdgeInsets)
    }

    private let id = UUID()
    private let goal: Goal
    private let isAnimated: Bool
    /// Personne n'a encore demandé d'endroit : la ville, puis notre position (`opensOnUser`).
    let isOpening: Bool

    private init(_ goal: Goal, isAnimated: Bool, isOpening: Bool = false) {
        self.goal = goal
        self.isAnimated = isAnimated
        self.isOpening = isOpening
    }

    /// La ville entière, en attendant de savoir où l'on est.
    /// - Parameter span: ce que la carte montre autour, en degrés.
    static func city(span: Double) -> MapMove {
        MapMove(.region(.around(MapOpening.companion.CITY.clCoordinate, span: span)), isAnimated: false, isOpening: true)
    }

    /// Une carte qui s'ouvre sur notre position.
    static func opening(on place: CLLocationCoordinate2D, isAnimated: Bool) -> MapMove {
        MapMove(.region(.around(place, span: streets)), isAnimated: isAnimated, isOpening: true)
    }

    /// Un lieu et les rues autour.
    /// - Parameter span: ce que la carte montre autour, en degrés.
    static func to(_ center: CLLocationCoordinate2D, span: Double = MapMove.streets, isAnimated: Bool = true) -> MapMove {
        MapMove(.region(.around(center, span: span)), isAnimated: isAnimated)
    }

    /// Tous ces lieux et un peu de place autour, sans s'approcher à moins de `least` degrés.
    static func enclosing(_ places: [CLLocationCoordinate2D], least: Double) -> MapMove? {
        let (latitudes, longitudes) = (places.map(\.latitude), places.map(\.longitude))
        guard let south = latitudes.min(), let north = latitudes.max(), let west = longitudes.min(), let east = longitudes.max() else { return nil }
        let center = CLLocationCoordinate2D(latitude: (south + north) / 2, longitude: (west + east) / 2)
        let span = MKCoordinateSpan(latitudeDelta: max((north - south) * 1.5, least), longitudeDelta: max((east - west) * 1.5, least))
        return MapMove(.region(MKCoordinateRegion(center: center, span: span)), isAnimated: true)
    }

    /// Tous ces lieux, dans ce que laissent libre les bords de la carte puis `padding`.
    static func fitting(_ places: [CLLocationCoordinate2D], padding: UIEdgeInsets) -> MapMove {
        MapMove(.places(places, padding: padding), isAnimated: true)
    }

    static func == (one: MapMove, other: MapMove) -> Bool { one.id == other.id }

    /// Un quartier : ses rues et leurs arrêts.
    private static let streets = 0.01

    /// La largeur de terrain en dessous de laquelle on ne s'approche pas, en mètres.
    private static let least = 320.0

    fileprivate func apply(to map: MKMapView) {
        switch goal {
        case .region(let region):
            map.setRegion(region, animated: isAnimated)
        case .places(let places, let padding):
            guard let first = places.first else { return }
            let points = places.map(MKMapPoint.init)
            let (x, y) = (points.map(\.x), points.map(\.y))
            let (minX, maxX, minY, maxY) = (x.min() ?? 0, x.max() ?? 0, y.min() ?? 0, y.max() ?? 0)
            let least = Self.least * MKMapPointsPerMeterAtLatitude(first.latitude)
            // Un peu de place autour, pour les repères
            let (width, height) = (max(maxX - minX, least) * 1.3, max(maxY - minY, least) * 1.3)
            let rect = MKMapRect(x: (minX + maxX - width) / 2, y: (minY + maxY - height) / 2, width: width, height: height)
            map.setVisibleMapRect(rect, edgePadding: padding, animated: isAnimated)
        }
    }
}

/// Amène une carte là où l'écran le demande, chaque fois une seule : ensuite, la redessiner ne la déplace pas.
@MainActor
final class MapMover {
    private var last: MapMove?
    /// On a pris la carte en main : elle ne part plus d'elle-même vers notre position.
    private var isInHand = false

    func follow(_ move: MapMove, on map: MKMapView) {
        guard move != last else { return }
        last = move
        if !(move.isOpening && isInHand) { move.apply(to: map) }
    }

    func mapWillMove(_ map: MKMapView) {
        if map.isHeld { isInHand = true }
    }
}

private extension MKCoordinateRegion {
    static func around(_ center: CLLocationCoordinate2D, span: Double) -> MKCoordinateRegion {
        MKCoordinateRegion(center: center, span: MKCoordinateSpan(latitudeDelta: span, longitudeDelta: span))
    }
}

// MARK: - La vue de MapKit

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

    /// Un doigt la déplace : MapKit ne le dit pas, mais les gestes qu'il pose sur elle et sur ses vues le savent.
    fileprivate var isHeld: Bool {
        ([self] + subviews).flatMap { $0.gestureRecognizers ?? [] }.contains { [.began, .changed, .ended].contains($0.state) }
    }

    /// Ce que l'écran montre d'un bord à l'autre à cette hauteur, en points de carte.
    private func groundWidth(at y: CGFloat) -> Double {
        let left = MKMapPoint(convert(CGPoint(x: bounds.minX, y: y), toCoordinateFrom: self))
        let right = MKMapPoint(convert(CGPoint(x: bounds.maxX, y: y), toCoordinateFrom: self))
        return hypot(right.x - left.x, right.y - left.y)
    }
}
