import SwiftUI
import MapKit
import Shared

// MARK: - Coupures du réseau sur la carte Transport
//
// Dessine ce que rendent `NetworkCuts.mapCuts` et `NetworkCuts.markers` (module partagé) : un fond qui
// efface la couleur de la ligne, puis des points gris (coupé) ou des tirets à sa couleur (plus tard
// aujourd'hui), et des repères le long des tronçons (badge de la ligne et son signe), regroupés quand
// ils se chevauchent. Les tracés sont posés au-dessus des lignes (`.aboveLabels`), qui sont ajoutées et
// retirées au gré des réglages. Règles dans DESIGN.md (« Coupures du réseau »).

/// Un trait d'une coupure : le fond, les points ou les tirets.
final class CutPolyline: MKPolyline {
    enum Role { case casing, dots, dashes }
    var role: Role = .dots
    var color: UIColor = .gray
}

/// Un repère d'une ou de plusieurs lignes coupées au même endroit.
final class CutMarkerAnnotation: NSObject, MKAnnotation {
    let marker: NetworkCuts.CutMarker
    let coordinate: CLLocationCoordinate2D

    init(marker: NetworkCuts.CutMarker) {
        self.marker = marker
        coordinate = CLLocationCoordinate2D(latitude: marker.position.latitude, longitude: marker.position.longitude)
    }
}

final class CutMarkerAnnotationView: MKAnnotationView {
    static let identifier = "cutMarker"
    /// Images déjà rendues, par apparence, thème et palette des lignes.
    private static let images = NSCache<NSString, UIImage>()

    override init(annotation: MKAnnotation?, reuseIdentifier: String?) {
        super.init(annotation: annotation, reuseIdentifier: reuseIdentifier)
        displayPriority = .required
        zPriority = MapMarkerOrder.cutMarker
        collisionMode = .none
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) not used") }

    /// Appelée par le délégué de la carte, toujours sur le fil principal. L'image est centrée sur le repère.
    func apply(_ marker: NetworkCuts.CutMarker) {
        let dark = traitCollection.userInterfaceStyle == .dark
        let key = "\(marker.imageKey)|\(dark)|\(LinePaletteObserver.shared.version)" as NSString
        if let cached = Self.images.object(forKey: key) {
            image = cached
        } else {
            let view = CutMarkerView(marker: marker).environment(\.colorScheme, dark ? .dark : .light)
            let scale = traitCollection.displayScale
            let rendered = MainActor.assumeIsolated {
                let renderer = ImageRenderer(content: view)
                renderer.scale = scale
                return renderer.uiImage
            }
            if let rendered { Self.images.setObject(rendered, forKey: key) }
            image = rendered
        }
        isAccessibilityElement = true
        accessibilityTraits = .button
        accessibilityLabel = marker.isGroup
            ? NetworkCuts.shared.markerTitle(marker: marker)
            : marker.cuts.first.map { "\(NetworkCuts.shared.subject(cut: $0.cut)), \($0.label)" }
    }
}

final class NetworkCutsMapLayer {
    /// Tracés dessinés, par coupure et apparence : un changement de style les redessine.
    private var traces: [String: [CutPolyline]] = [:]
    /// Repères posés, par identité (`CutMarker.key`).
    private var markers: [String: CutMarkerAnnotation] = [:]

    /// Pose les tracés des coupures [placed] (déjà filtrées pour le zoom), en ne touchant qu'à ce qui change.
    func syncTraces(_ placed: [NetworkCuts.PlacedCut], on mapView: MKMapView) {
        let wanted = Dictionary(placed.map { ("\($0.mapCut.cut.id)|\($0.mapCut.style)", $0) }, uniquingKeysWith: { first, _ in first })
        for key in Set(traces.keys).subtracting(wanted.keys) {
            if let old = traces.removeValue(forKey: key) { mapView.removeOverlays(old) }
        }
        for (key, cut) in wanted where traces[key] == nil {
            let overlays = Self.polylines(for: cut)
            mapView.addOverlays(overlays, level: .aboveLabels)
            traces[key] = overlays
        }
    }

    /// Pose les repères des coupures [placed] pour la partie de la carte affichée, regroupés à son échelle
    /// (carte déjà mise en page : largeur non nulle).
    func syncMarkers(_ placed: [NetworkCuts.PlacedCut], on mapView: MKMapView) {
        let region = mapView.region
        let width = Double(mapView.bounds.width)
        let metersPerPoint = region.span.longitudeDelta * 111_320 * cos(region.center.latitude * .pi / 180) / width
        // Une région deux fois plus grande que l'écran dans chaque sens : un petit déplacement ne montre pas de bord vide.
        let visible = GeoRegion(
            center: LatLng(latitude: region.center.latitude, longitude: region.center.longitude),
            latitudeDelta: region.span.latitudeDelta, longitudeDelta: region.span.longitudeDelta
        )
        let wanted = Dictionary(
            NetworkCuts.shared.markers(placed: placed, metersPerPoint: metersPerPoint, visible: visible).map { ($0.key, $0) },
            uniquingKeysWith: { first, _ in first }
        )
        let gone = Set(markers.keys).subtracting(wanted.keys).compactMap { markers.removeValue(forKey: $0) }
        if !gone.isEmpty { mapView.removeAnnotations(gone) }
        var added: [CutMarkerAnnotation] = []
        for (key, marker) in wanted where markers[key] == nil {
            let annotation = CutMarkerAnnotation(marker: marker)
            markers[key] = annotation
            added.append(annotation)
        }
        if !added.isEmpty { mapView.addAnnotations(added) }
    }

    /// Nouvelle palette des lignes : les repères posés reprennent leurs couleurs.
    func refreshMarkerColors(on mapView: MKMapView) {
        for annotation in markers.values {
            (mapView.view(for: annotation) as? CutMarkerAnnotationView)?.apply(annotation.marker)
        }
    }

    func renderer(for line: CutPolyline) -> MKOverlayRenderer {
        let renderer = MKPolylineRenderer(polyline: line)
        renderer.strokeColor = line.color
        renderer.lineJoin = .round
        switch line.role {
        case .casing:
            renderer.lineWidth = MapStyle.shared.CUT_CASING_WIDTH
            renderer.lineCap = .round
        case .dots:
            renderer.lineWidth = MapStyle.shared.CUT_DOT_WIDTH
            renderer.lineCap = .round
            renderer.lineDashPattern = MapStyle.shared.CUT_DOT_PATTERN.map { NSNumber(value: $0.doubleValue) }
        case .dashes:
            renderer.lineWidth = MapStyle.shared.SOON_DASH_WIDTH
            renderer.lineCap = .butt
            renderer.lineDashPattern = MapStyle.shared.SOON_DASH_PATTERN.map { NSNumber(value: $0.doubleValue) }
        }
        return renderer
    }

    private static func polylines(for placed: NetworkCuts.PlacedCut) -> [CutPolyline] {
        let mapCut = placed.mapCut
        let cut = mapCut.style == .cut
        return placed.drawnTraces.flatMap { points -> [CutPolyline] in
            let coords = points.map { CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude) }
            return [
                polyline(coords, role: .casing, color: UIColor(Color.appCutCasing)),
                polyline(coords, role: cut ? .dots : .dashes, color: cut ? UIColor(Color.appCutTrace) : UIColor(LineColorHelper.backgroundColor(for: mapCut.line)))
            ]
        }
    }

    private static func polyline(_ coords: [CLLocationCoordinate2D], role: CutPolyline.Role, color: UIColor) -> CutPolyline {
        var coords = coords
        let line = CutPolyline(coordinates: &coords, count: coords.count)
        line.role = role
        line.color = color
        return line
    }
}
