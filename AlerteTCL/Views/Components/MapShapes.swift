import MapKit
import Shared
import SwiftUI

/// Un trait ou une zone d'une carte, sous les repères. Le même identifiant garde le même dessin, à son opacité près : il doit donc changer
/// avec la couleur ou le tracé.
struct MapShape: Identifiable {
    let id: String
    /// Ses morceaux, dessinés ensemble, sans s'assombrir là où ils se croisent ; demandés une seule fois, hors du fil de l'interface.
    let paths: () -> [[CLLocationCoordinate2D]]
    let color: Color
    let width: CGFloat
    var opacity: CGFloat = 1
    /// Longueurs des traits et des blancs ; plein sans elles.
    var dash: [CGFloat] = []
    /// L'opacité de l'intérieur ; un simple trait sans elle.
    var fill: CGFloat?
    /// Ce que fait le toucher ; sans rien, il passe à travers.
    var onTap: (() -> Void)?

    fileprivate func overlay() -> MKShape & MKOverlay {
        let paths = self.paths()
        let overlay: MKShape & MKOverlay = fill == nil
            ? MKMultiPolyline(paths.map { MKPolyline(coordinates: $0, count: $0.count) })
            : MKMultiPolygon(paths.map { MKPolygon(coordinates: $0, count: $0.count) })
        (overlay as MKShape).title = id
        return overlay
    }

    fileprivate func renderer(for overlay: MKOverlay) -> MKOverlayRenderer {
        let renderer: MKOverlayPathRenderer = fill == nil ? MKMultiPolylineRenderer(overlay: overlay) : MKMultiPolygonRenderer(overlay: overlay)
        let color = UIColor(self.color)
        renderer.strokeColor = color
        renderer.fillColor = fill.map { color.withAlphaComponent($0) }
        renderer.lineWidth = width
        renderer.lineDashPattern = dash.isEmpty ? nil : dash.map { NSNumber(value: Double($0)) }
        renderer.lineCap = .round
        renderer.lineJoin = .round
        renderer.alpha = opacity
        return renderer
    }
}

/// Les traits et les zones d'une carte, du dessous vers le dessus. Seuls ceux qui changent sont touchés ; les nouveaux se préparent hors du
/// fil de l'interface, puis la carte les échange tous d'un coup contre ceux qui partent.
final class MapShapeLayer {
    private var shapes: [MapShape] = []
    /// Ceux qui sont sur la carte.
    private var shown: [String: MKShape & MKOverlay] = [:]
    /// Les nouveaux, prêts à y entrer.
    private var ready: [String: MKShape & MKOverlay] = [:]
    private var inProgress: Set<String> = []

    /// L'ordre de ceux qui restent ne doit pas changer.
    func show(_ new: [MapShape], on map: MKMapView) {
        shapes = new
        let missing = new.filter { shown[$0.id] == nil && ready[$0.id] == nil && !inProgress.contains($0.id) }
        guard !missing.isEmpty else { return refresh(map) }
        inProgress.formUnion(missing.map(\.id))
        Task { @MainActor [weak self, weak map] in
            let drawn = await Task.detached(priority: .userInitiated) { missing.map { ($0.id, $0.overlay()) } }.value
            guard let self, let map else { return }
            for (id, overlay) in drawn {
                inProgress.remove(id)
                ready[id] = overlay
            }
            refresh(map)
        }
    }

    private func refresh(_ map: MKMapView) {
        guard shapes.allSatisfy({ shown[$0.id] != nil || ready[$0.id] != nil }) else { return }
        let gone = Set(shown.keys).subtracting(shapes.map(\.id)).compactMap { shown.removeValue(forKey: $0) }
        if !gone.isEmpty { map.removeOverlays(gone) }
        for (rank, shape) in shapes.enumerated() {
            if let overlay = shown[shape.id] {
                if let renderer = map.renderer(for: overlay), renderer.alpha != shape.opacity { renderer.alpha = shape.opacity }
            } else if let overlay = ready[shape.id] {
                shown[shape.id] = overlay
                map.insertOverlay(overlay, at: rank, level: .aboveRoads)
            }
        }
        ready.removeAll()
    }

    func renderer(for overlay: MKOverlay) -> MKOverlayRenderer {
        let id = (overlay as? MKShape)?.title
        return shapes.first { $0.id == id }?.renderer(for: overlay) ?? MKOverlayRenderer(overlay: overlay)
    }

    // MARK: Toucher

    /// À cette distance du doigt, en points, un trait est touché.
    private static let reach: CGFloat = 22

    /// Touche le trait le plus proche de `point`, parmi ceux qui se touchent.
    func tap(at point: CGPoint, on map: MKMapView) {
        let near = shapes.compactMap { shape -> (shape: MapShape, distance: CGFloat)? in
            guard shape.onTap != nil, let lines = (shown[shape.id] as? MKMultiPolyline)?.polylines else { return nil }
            return (shape, lines.map { Self.distance(from: point, to: $0, on: map) }.min() ?? .infinity)
        }.min { $0.distance < $1.distance }
        if let near, near.distance <= Self.reach { near.shape.onTap?() }
    }

    /// Distance, en points de l'écran, entre `point` et `line`.
    private static func distance(from point: CGPoint, to line: MKPolyline, on map: MKMapView) -> CGFloat {
        let places = UnsafeBufferPointer(start: line.points(), count: line.pointCount).map { map.convert($0.coordinate, toPointTo: map) }
        return zip(places, places.dropFirst()).map { a, b in
            let (dx, dy) = (b.x - a.x, b.y - a.y)
            let lengthSquared = dx * dx + dy * dy
            let t = lengthSquared == 0 ? 0 : max(0, min(1, ((point.x - a.x) * dx + (point.y - a.y) * dy) / lengthSquared))
            return hypot(a.x + t * dx - point.x, a.y + t * dy - point.y)
        }.min() ?? .infinity
    }
}

// MARK: - Lignes du réseau

extension NetworkLine {
    /// Tous ses tracés, à sa couleur et à son épaisseur officielles.
    func shape(opacity: CGFloat) -> MapShape {
        shape(opacity: opacity) { self.paths }
    }

    /// Le dessin d'une ligne coupée en ce moment : ses pointillés là où elle ne roule pas, qu'on touche pour savoir pourquoi, et le reste.
    func shapes(cuts: [NetworkCuts.MapCut], opacity: CGFloat, onTap: @escaping () -> Void) -> (dotted: MapShape, solid: MapShape) {
        lazy var drawn = NetworkCuts.shared.drawnLine(line: self, cuts: cuts)
        let key = " " + cuts.map(\.cut.id).joined(separator: ",")
        var dotted = shape(key: key + " pointillés", opacity: opacity) { drawn.dotted }
        dotted.dash = MapStyle.shared.CUT_DOT_PATTERN.map { CGFloat($0.doubleValue) * dotted.width }
        dotted.onTap = onTap
        return (dotted, shape(key: key, opacity: opacity) { drawn.solid })
    }

    private func shape(key: String = "", opacity: CGFloat, paths: @escaping () -> [LinePath]) -> MapShape {
        let color = LineColorHelper.backgroundColor(for: name)
        return MapShape(
            id: "\(name) \(color)\(key)", paths: { paths().map(\.coordinates) },
            color: color, width: MapStyle.shared.routeWidth(line: name), opacity: opacity
        )
    }
}
