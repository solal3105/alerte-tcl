import MapKit
import Shared
import SwiftUI
import UIKit

// MARK: - Ce qu'on pose sur la carte

/// Un repère d'une carte (`PlacesMap`).
struct MapPlace: Identifiable {
    let id: String
    let coordinate: CLLocationCoordinate2D
    /// Ce qu'en dit VoiceOver.
    var name = ""
    /// Ceux d'un ordre plus grand passent devant.
    var order: Float = 500
    /// Son image, selon ce que la carte montre ; le lieu est au milieu de son rectangle d'alignement. La carte la redemande souvent :
    /// elle doit venir de `MarkerImageCache`, la même tant que rien n'y change.
    let image: (MapDetail) -> UIImage
    /// Ce que fait le toucher ; sans rien, il passe à travers.
    var onTap: (() -> Void)?
}

/// Ce que la carte montre, sur la grille de zoom partagée (`MapStyle`) : la ville, un quartier où les arrêts se voient, ses rues.
enum MapDetail {
    case city, district, streets

    fileprivate init(zoom: Double) {
        self = zoom < MapStyle.shared.ZOOM_STOPS ? .city : zoom < MapStyle.shared.ZOOM_STREETS ? .district : .streets
    }
}

/// Un trait ou une zone, sous les repères. Le même identifiant garde le même dessin, à son opacité près : il doit donc changer avec la
/// couleur ou le tracé.
struct MapShape: Identifiable {
    let id: String
    /// Ses morceaux, dessinés ensemble, sans s'assombrir là où ils se croisent ; demandés une seule fois, quand la carte le dessine.
    let paths: () -> [[CLLocationCoordinate2D]]
    let color: Color
    let width: CGFloat
    var opacity: CGFloat = 1
    /// Longueurs des traits et des blancs ; plein sans elles.
    var dash: [CGFloat] = []
    /// L'opacité de l'intérieur ; un simple trait sans elle.
    var fill: CGFloat?
}

/// Le lieu où l'on va : l'épingle de Plans, son nom dessous.
struct MapPin {
    let name: String
    let coordinate: CLLocationCoordinate2D
}

/// Un endroit où amener la carte : elle y va une fois, puis on la déplace comme on veut.
struct MapMove: Equatable {
    private enum Goal {
        case region(MKCoordinateRegion)
        case places([CLLocationCoordinate2D], padding: UIEdgeInsets)
    }

    private let id = UUID()
    private let goal: Goal
    private let isAnimated: Bool

    /// - Parameter span: ce que la carte montre autour, en degrés.
    static func to(_ center: CLLocationCoordinate2D, span: Double, isAnimated: Bool = true) -> MapMove {
        let span = MKCoordinateSpan(latitudeDelta: span, longitudeDelta: span)
        return MapMove(goal: .region(MKCoordinateRegion(center: center, span: span)), isAnimated: isAnimated)
    }

    /// Tous ces lieux, dans ce que laissent libre les bords de la carte puis `padding`.
    static func fitting(_ places: [CLLocationCoordinate2D], padding: UIEdgeInsets) -> MapMove {
        MapMove(goal: .places(places, padding: padding), isAnimated: true)
    }

    static func == (one: MapMove, other: MapMove) -> Bool { one.id == other.id }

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

// MARK: - La carte

/// La carte des onglets Vélo'v et « Autour de moi ». Ses repères sont des images toutes faites et ses tracés des objets de MapKit, posés
/// une fois : quand la carte bouge, le système les déplace sans que l'application ait rien à calculer ; quand leur contenu change, seuls
/// ceux qui changent sont touchés. (Une `Map` de SwiftUI monte une vue entière par repère : avec les stations Vélo'v, l'ouverture de
/// l'onglet figeait l'écran.)
struct PlacesMap: UIViewRepresentable {
    let move: MapMove
    let places: [MapPlace]
    var shapes: [MapShape] = []
    var pin: MapPin?
    var isSatellite = false
    /// Place gardée en bas de la carte, sous ses mentions.
    var bottomMargin: CGFloat = 0
    /// La carte s'est arrêtée là.
    var onMove: (MKCoordinateRegion) -> Void = { _ in }

    func makeUIView(context: Context) -> MKMapView {
        let map = MKMapView.forApp(delegate: context.coordinator, isSatellite: isSatellite)
        map.register(PlaceView.self, forAnnotationViewWithReuseIdentifier: PlaceView.identifier)
        return map
    }

    func updateUIView(_ map: MKMapView, context: Context) {
        context.coordinator.show(self, on: map)
    }

    func sizeThatFits(_ proposal: ProposedViewSize, uiView: MKMapView, context: Context) -> CGSize? { MKMapView.size(in: proposal) }

    func makeCoordinator() -> Coordinator { Coordinator() }

    final class Coordinator: NSObject, MKMapViewDelegate {
        private var shown: PlacesMap?
        private var places: [String: PlaceAnnotation] = [:]
        private var overlays: [String: MKShape & MKOverlay] = [:]
        private var shapes: [String: MapShape] = [:]
        private var pin: MKPointAnnotation?
        private var detail = MapDetail.district

        func show(_ content: PlacesMap, on map: MKMapView) {
            let before = shown
            shown = content
            if let before, before.isSatellite != content.isSatellite { map.showSatellite(content.isSatellite) }
            if before?.bottomMargin != content.bottomMargin {
                map.layoutMargins = UIEdgeInsets(top: 8, left: 8, bottom: 8 + content.bottomMargin, right: 8)
            }
            if before?.move != content.move { content.move.apply(to: map) }
            show(content.shapes, on: map)
            show(content.places, on: map)
            show(content.pin, on: map)
        }

        // MARK: Repères

        private func show(_ new: [MapPlace], on map: MKMapView) {
            var gone = places
            var added: [PlaceAnnotation] = []
            for place in new {
                if let annotation = gone.removeValue(forKey: place.id) {
                    annotation.place = place
                    showPlace(of: annotation, on: map)
                } else {
                    let annotation = PlaceAnnotation(place)
                    places[place.id] = annotation
                    added.append(annotation)
                }
            }
            if !gone.isEmpty {
                for id in gone.keys { places[id] = nil }
                map.removeAnnotations(Array(gone.values))
            }
            if !added.isEmpty { map.addAnnotations(added) }
        }

        /// Met sa vue à jour, s'il en a une : la carte n'en donne qu'aux repères proches de l'écran, et les réemploie de l'un à l'autre.
        private func showPlace(of annotation: PlaceAnnotation, on map: MKMapView) {
            (map.view(for: annotation) as? PlaceView)?.show(annotation.place, detail: detail)
        }

        private func show(_ new: MapPin?, on map: MKMapView) {
            guard pin?.title != new?.name || pin?.coordinate.latitude != new?.coordinate.latitude || pin?.coordinate.longitude != new?.coordinate.longitude
            else { return }
            if let pin { map.removeAnnotation(pin) }
            pin = new.map { place in
                let annotation = MKPointAnnotation()
                annotation.coordinate = place.coordinate
                annotation.title = place.name
                return annotation
            }
            if let pin { map.addAnnotation(pin) }
        }

        func mapView(_ map: MKMapView, viewFor annotation: MKAnnotation) -> MKAnnotationView? {
            if annotation === pin {
                let view = MKMarkerAnnotationView(annotation: annotation, reuseIdentifier: nil)
                view.markerTintColor = UIColor(Color.appError)
                view.glyphImage = UIImage(systemName: "mappin")
                view.displayPriority = .required
                view.titleVisibility = .visible
                view.isEnabled = false
                return view
            }
            guard let annotation = annotation as? PlaceAnnotation else { return nil }
            let view = map.dequeueReusableAnnotationView(withIdentifier: PlaceView.identifier, for: annotation)
            (view as? PlaceView)?.show(annotation.place, detail: detail)
            return view
        }

        func mapView(_ map: MKMapView, didAdd views: [MKAnnotationView]) {
            for case let view as PlaceView in views { view.arrive() }
        }

        func mapView(_ map: MKMapView, didSelect annotation: MKAnnotation) {
            map.deselectAnnotation(annotation, animated: false)
            (annotation as? PlaceAnnotation)?.place.onTap?()
        }

        // MARK: Tracés

        private func show(_ new: [MapShape], on map: MKMapView) {
            var gone = overlays
            var added: [MKOverlay] = []
            for shape in new {
                if let overlay = gone.removeValue(forKey: shape.id) {
                    if shapes[shape.id]?.opacity != shape.opacity { map.renderer(for: overlay)?.alpha = shape.opacity }
                } else {
                    let paths = shape.paths()
                    let overlay: MKShape & MKOverlay = shape.fill == nil
                        ? MKMultiPolyline(paths.map { MKPolyline(coordinates: $0, count: $0.count) })
                        : MKMultiPolygon(paths.map { MKPolygon(coordinates: $0, count: $0.count) })
                    (overlay as MKShape).title = shape.id
                    overlays[shape.id] = overlay
                    added.append(overlay)
                }
                shapes[shape.id] = shape
            }
            if !gone.isEmpty {
                for id in gone.keys { (overlays[id], shapes[id]) = (nil, nil) }
                map.removeOverlays(Array(gone.values))
            }
            if !added.isEmpty { map.addOverlays(added, level: .aboveRoads) }
        }

        func mapView(_ map: MKMapView, rendererFor overlay: MKOverlay) -> MKOverlayRenderer {
            guard let id = (overlay as? MKShape)?.title, let shape = shapes[id] else { return MKOverlayRenderer(overlay: overlay) }
            let renderer: MKOverlayPathRenderer = shape.fill == nil ? MKMultiPolylineRenderer(overlay: overlay) : MKMultiPolygonRenderer(overlay: overlay)
            let color = UIColor(shape.color)
            renderer.strokeColor = color
            renderer.fillColor = shape.fill.map { color.withAlphaComponent($0) }
            renderer.lineWidth = shape.width
            renderer.lineDashPattern = shape.dash.isEmpty ? nil : shape.dash.map { NSNumber(value: Double($0)) }
            renderer.lineCap = .round
            renderer.lineJoin = .round
            renderer.alpha = shape.opacity
            return renderer
        }

        // MARK: Mouvement

        func mapViewDidChangeVisibleRegion(_ map: MKMapView) {
            guard map.bounds.width > 0 else { return }
            let detail = MapDetail(zoom: map.zoomLevel)
            guard detail != self.detail else { return }
            self.detail = detail
            for annotation in places.values { showPlace(of: annotation, on: map) }
        }

        func mapView(_ map: MKMapView, regionDidChangeAnimated animated: Bool) {
            guard map.bounds.width > 0 else { return }
            // La carte peut le dire pendant que SwiftUI met l'écran à jour : la suite attend qu'il ait fini
            Task { @MainActor [weak self, region = map.region] in self?.shown?.onMove(region) }
        }
    }
}

extension [TransitLine] {
    /// Le réseau en fond, sous les lieux : un seul tracé par ligne, là où il y en a des centaines de morceaux.
    func shapes(opacity: CGFloat) -> [MapShape] {
        let pieces = Dictionary(grouping: self, by: \.name)
        var seen = Set<String>()
        return filter { seen.insert($0.name).inserted }.map { line in
            MapShape(
                id: "\(line.name) \(line.lineColor)", paths: { (pieces[line.name] ?? []).map(\.coordinates) },
                color: line.lineColor, width: line.lineWidth, opacity: opacity
            )
        }
    }
}

// MARK: - Repères

private final class PlaceAnnotation: NSObject, MKAnnotation {
    @objc dynamic private(set) var coordinate: CLLocationCoordinate2D
    var place: MapPlace {
        didSet {
            if place.coordinate.latitude != coordinate.latitude || place.coordinate.longitude != coordinate.longitude { coordinate = place.coordinate }
        }
    }

    init(_ place: MapPlace) {
        self.place = place
        coordinate = place.coordinate
    }
}

private final class PlaceView: MKAnnotationView {
    static let identifier = "lieu"

    private var shown: (place: MapPlace, detail: MapDetail)?

    override init(annotation: MKAnnotation?, reuseIdentifier: String?) {
        super.init(annotation: annotation, reuseIdentifier: reuseIdentifier)
        displayPriority = .required
        collisionMode = .none
        registerForTraitChanges([UITraitUserInterfaceStyle.self]) { (view: Self, _: UITraitCollection) in
            if let shown = view.shown { view.show(shown.place, detail: shown.detail) }
        }
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) not used") }

    func show(_ place: MapPlace, detail: MapDetail) {
        shown = (place, detail)
        isEnabled = place.onTap != nil
        isAccessibilityElement = !place.name.isEmpty
        accessibilityLabel = place.name
        accessibilityTraits = isEnabled ? .button : .image
        if zPriority.rawValue != place.order { zPriority = MKAnnotationViewZPriority(rawValue: place.order) }
        var picture = UIImage()
        traitCollection.performAsCurrent { picture = place.image(detail) }
        guard picture !== image else { return }
        image = picture
        let edges = picture.alignmentRectInsets
        centerOffset = CGPoint(x: (edges.right - edges.left) / 2, y: (edges.bottom - edges.top) / 2)
    }

    /// Il apparaît en douceur, en grandissant un peu.
    func arrive() {
        let fade = CABasicAnimation(keyPath: "opacity")
        fade.fromValue = 0
        fade.duration = 0.2
        layer.add(fade, forKey: "arrivée")
        guard !UIAccessibility.isReduceMotionEnabled else { return }
        let growth = CASpringAnimation(keyPath: "transform.scale")
        growth.fromValue = 0.7
        growth.damping = 16
        growth.stiffness = 300
        growth.duration = growth.settlingDuration
        layer.add(growth, forKey: "taille")
    }
}
