import MapKit
import Shared
import SwiftUI
import UIKit

// MARK: - Annotations (KVO-compliant pour animation fluide des coordinates)

/// Véhicule live (bus, tram, métro, etc.).
/// La coordinate est `dynamic` : MapKit peut ainsi animer son déplacement
/// via son propre système quand on met à jour la valeur.
final class VehicleAnnotation: NSObject, MKAnnotation {
    @objc dynamic var coordinate: CLLocationCoordinate2D
    let id: String
    var vehicle: Vehicle
    /// Son modèle, d'après son numéro : il ne change pas de carrosserie en route.
    private(set) lazy var model = VehicleModel.companion.of(vehicle: vehicle.shared)
    /// Son cap en degrés depuis le nord, 0 si on ne le sait pas.
    var bearing: Double
    /// Cache direct de la vue UIKit associée — élimine le lookup `mapView.view(for:)`
    /// dans la boucle d'animation (10 Hz × N véhicules). `weak` pour ne pas
    /// bloquer le recyclage des vues par MapKit.
    weak var annotationView: VehicleAnnotationView?

    init(vehicle: Vehicle, coordinate: CLLocationCoordinate2D, bearing: Double) {
        self.id = vehicle.id
        self.vehicle = vehicle
        self.coordinate = coordinate
        self.bearing = bearing
        super.init()
    }
}

final class MergedStopAnnotation: NSObject, MKAnnotation {
    @objc dynamic var coordinate: CLLocationCoordinate2D
    let id: String
    var stop: MergedStop

    init(stop: MergedStop) {
        self.id = stop.id
        self.stop = stop
        self.coordinate = stop.coordinate
        super.init()
    }
}

// MARK: - Ordre des marqueurs

/// Ordre des marqueurs de la carte Transport, du dessous vers le dessus : les arrêts (métro, puis tram,
/// au-dessus des bus), les véhicules, et le véhicule suivi tout en haut. Les tracés des lignes, pleins ou
/// en pointillés là où elles sont coupées, restent sous tous les marqueurs. Le même ordre que les couches Android.
enum MapMarkerOrder {
    static func stop(_ tier: StopTier) -> MKAnnotationViewZPriority {
        switch tier {
        case .bus: MKAnnotationViewZPriority(rawValue: 100)
        case .busC: MKAnnotationViewZPriority(rawValue: 110)
        case .tramway: MKAnnotationViewZPriority(rawValue: 120)
        case .metro: MKAnnotationViewZPriority(rawValue: 130)
        }
    }

    static let vehicle = MKAnnotationViewZPriority(rawValue: 600)
    static let focusedVehicle = MKAnnotationViewZPriority(rawValue: 900)
}

// MARK: - Annotation views

/// Ce qu'un véhicule montre : de loin un point, de près son marqueur (`MapStyle`).
enum VehicleLook {
    case dot
    case marker
    /// Celui qu'on suit : au premier plan, cerclé de la couleur de sa ligne ; en 3D dès que sa miniature est peinte. Il garde son
    /// marqueur sans elle, quand on ne sait pas vers où il va.
    case followed(Miniature?)

    struct Miniature {
        /// Là où le moteur 3D la peint (`MiniatureStage`).
        let canvas: CALayer
        let isPainted: Bool
        /// Le côté de son image, la distance de son milieu à ses pieds et la taille du cercle posé sous elle, en points.
        let side: CGFloat
        let foot: CGFloat
        let ground: CGSize
    }
}

/// Vue d'annotation véhicule (`VehicleLook`) :
/// - un disque plat 14 pt portant le sens de marche en blanc (pointe tournée selon le cap, absente si le cap est inconnu) ;
/// - un disque 32 pt portant le pictogramme du type, avec une flèche orbitale 10×7 pt et la capsule du numéro de ligne ;
/// - pour celui qu'on suit, sa miniature en 3D, la capsule à ses pieds.
///
/// Aucune UIHostingView, aucune View SwiftUI.
final class VehicleAnnotationView: MKAnnotationView {
    static let identifier = "vehicle"

    private enum Layout {
        static let bodySize: CGFloat = 32
        static let arrowW:   CGFloat = 10
        static let arrowH:   CGFloat = 7
        static let orbit:    CGFloat = 19
        static let side:     CGFloat = 76
        static let halo:     CGFloat = 46
        static let dotSize:  CGFloat = 14
        static let dotDirectionSize: CGFloat = 8
        static let labelGap: CGFloat = 7    // sous le disque, au-delà de la course de la flèche
        static let labelHeight: CGFloat = 14
        static let labelRing: CGFloat = 1.5 // autour du numéro d'une miniature, pour le détacher de la carte
    }

    /// Ce qui est dessiné : tant que rien n'y change, un marqueur ne fait que tourner.
    private struct Drawing: Equatable {
        enum Kind { case dot, marker, followed, miniature }

        let kind: Kind
        let line: String
        let type: VehicleType
        let style: UIUserInterfaceStyle
    }

    private let bodyLayer  = CALayer()
    private let arrowLayer = CALayer()
    /// Sens de marche en blanc sur le point.
    private let dotDirectionLayer = CALayer()
    /// Numéro de ligne dans une capsule, juste sous le véhicule.
    private let labelLayer = CALayer()
    /// Autour du véhicule suivi, un cercle de la couleur de sa ligne ; sous sa miniature, il est posé sur la chaussée.
    private let haloLayer  = CAShapeLayer()
    private var haloSize = CGSize.zero

    private var drawing: Drawing?
    private var heading: Double?

    override init(annotation: MKAnnotation?, reuseIdentifier: String?) {
        super.init(annotation: annotation, reuseIdentifier: reuseIdentifier)
        setUp()
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) not used") }

    private func setUp() {
        backgroundColor = .clear
        // Toujours affichés, au-dessus des arrêts et des repères ; ils ne masquent pas les arrêts qu'ils
        // croisent (sans quoi les arrêts clignoteraient au passage de chaque bus).
        displayPriority = .required
        collisionMode = .none

        for sublayer in [haloLayer, bodyLayer, arrowLayer, labelLayer, dotDirectionLayer] { layer.addSublayer(sublayer) }
        for imageLayer in [bodyLayer, arrowLayer, dotDirectionLayer] { imageLayer.contentsGravity = .resizeAspect }
        labelLayer.contentsGravity = .center
        haloLayer.lineWidth = 2

        arrowLayer.bounds = CGRect(x: 0, y: 0, width: Layout.arrowW, height: Layout.arrowH)
        dotDirectionLayer.bounds = CGRect(x: 0, y: 0, width: Layout.dotDirectionSize, height: Layout.dotDirectionSize)
        dotDirectionLayer.contents = MarkerImageCache.vehicleDotDirection.cgImage
        centerOffset = .zero
    }

    // MARK: - API

    /// Oublie ce qui est dessiné : le prochain `apply` reprend les images (changement de palette de couleurs).
    func invalidateLineColors() {
        drawing = nil
    }

    /// - Parameters:
    ///   - heading: vers où il va sur l'écran, en degrés depuis le haut ; `nil` si on ne le sait pas.
    ///   - glide: le temps qu'a le numéro d'une miniature pour venir à ses pieds ; 0 quand la carte bouge, il la suit alors
    ///     sur-le-champ.
    func apply(vehicle: Vehicle, heading: Double?, look: VehicleLook, glide: TimeInterval) {
        var miniature: VehicleLook.Miniature?
        let kind: Drawing.Kind
        switch look {
        case .dot: kind = .dot
        case .marker: kind = .marker
        case .followed(let followed):
            miniature = followed
            kind = followed?.isPainted == true ? .miniature : .followed
        }
        let new = Drawing(kind: kind, line: vehicle.lineName, type: vehicle.vehicleType, style: traitCollection.userInterfaceStyle)
        let before = drawing
        guard new != before || heading != self.heading || miniature != nil else { return }
        self.heading = heading

        CATransaction.begin()
        CATransaction.setDisableActions(true)
        if new != before {
            if let before, (before.kind == .miniature) != (kind == .miniature) { fade() }
            draw(new)
        }
        turn()
        if let miniature { place(miniature, glide: new == before ? glide : 0) }
        if kind == .miniature, before?.kind == .followed { miniature?.canvas.add(Self.arrival, forKey: "arrivée") }
        CATransaction.commit()
    }

    // MARK: - Dessin

    /// Ce qui ne change qu'avec la ligne, le zoom et le thème.
    private func draw(_ new: Drawing) {
        drawing = new
        let (isDot, isMiniature) = (new.kind == .dot, new.kind == .miniature)
        let isFollowed = isMiniature || new.kind == .followed
        let side = isDot ? Layout.dotSize : Layout.side
        bounds = CGRect(x: 0, y: 0, width: side, height: side)
        let center = CGPoint(x: side / 2, y: side / 2)

        let body = isDot ? MarkerImageCache.vehicleDot(lineName: new.line) : MarkerImageCache.vehicleBody(lineName: new.line, type: new.type)
        let bodySide = isDot ? Layout.dotSize : Layout.bodySize
        bodyLayer.contents = body.cgImage
        bodyLayer.bounds = CGRect(x: 0, y: 0, width: bodySide, height: bodySide)
        bodyLayer.position = center
        bodyLayer.isHidden = isMiniature
        dotDirectionLayer.position = center

        labelLayer.isHidden = isDot
        if !isDot {
            arrowLayer.contents = MarkerImageCache.vehicleBearingArrow(lineName: new.line).cgImage
            let label = MarkerImageCache.vehicleLabel(lineName: new.line)
            let ring = isMiniature ? Layout.labelRing : 0
            labelLayer.contents = label.cgImage
            labelLayer.contentsScale = label.scale
            labelLayer.bounds = CGRect(origin: .zero, size: label.size).insetBy(dx: -ring, dy: -ring)
            labelLayer.cornerRadius = labelLayer.bounds.height / 2
            labelLayer.backgroundColor = isMiniature ? UIColor(Color.appMapChrome).resolvedColor(with: traitCollection).cgColor : nil
            labelLayer.position = CGPoint(x: center.x, y: center.y + Layout.bodySize / 2 + Layout.labelGap + Layout.labelHeight / 2)
        }

        let order = isFollowed ? MapMarkerOrder.focusedVehicle : MapMarkerOrder.vehicle
        if zPriority != order { zPriority = order }
        haloLayer.isHidden = !isFollowed
        if isFollowed {
            let color = UIColor(LineColorHelper.backgroundColor(for: new.line))
            haloLayer.fillColor = color.withAlphaComponent(0.22).cgColor
            haloLayer.strokeColor = color.cgColor
            drawHalo(CGSize(width: Layout.halo, height: Layout.halo))
        } else {
            removeCanvas()
        }
    }

    private func turn() {
        dotDirectionLayer.isHidden = drawing?.kind != .dot || heading == nil
        arrowLayer.isHidden = drawing?.kind == .dot || drawing?.kind == .miniature || heading == nil
        guard let heading else { return }
        let angle = CGFloat(heading * .pi / 180)
        let rotation = CGAffineTransform(rotationAngle: angle)
        if !dotDirectionLayer.isHidden { dotDirectionLayer.setAffineTransform(rotation) }
        if !arrowLayer.isHidden {
            arrowLayer.position = CGPoint(x: bounds.midX + Layout.orbit * sin(angle), y: bounds.midY - Layout.orbit * cos(angle))
            arrowLayer.setAffineTransform(rotation)
        }
    }

    private func drawHalo(_ size: CGSize) {
        guard abs(size.width - haloSize.width) > 0.5 || abs(size.height - haloSize.height) > 0.5 else { return }
        haloSize = size
        haloLayer.path = CGPath(ellipseIn: CGRect(x: -size.width / 2, y: -size.height / 2, width: size.width, height: size.height), transform: nil)
        haloLayer.position = CGPoint(x: bounds.midX, y: bounds.midY)
    }

    // MARK: - Miniature

    /// Sa toile, là dès qu'on suit le véhicule : elle reste invisible jusqu'à sa première image.
    private weak var canvas: CALayer?

    private func place(_ miniature: VehicleLook.Miniature, glide: TimeInterval) {
        let canvas = miniature.canvas
        if canvas.superlayer !== layer {
            removeCanvas()
            layer.insertSublayer(canvas, above: haloLayer)
            canvas.anchorPoint = CGPoint(x: 0.5, y: MapMiniature.shared.GROUND)
            self.canvas = canvas
        }
        canvas.opacity = miniature.isPainted ? 1 : 0
        canvas.bounds = CGRect(x: 0, y: 0, width: miniature.side, height: miniature.side)
        canvas.position = CGPoint(x: bounds.midX, y: bounds.midY)
        guard miniature.isPainted else { return }
        drawHalo(miniature.ground)
        slideLabel(to: CGPoint(x: bounds.midX, y: bounds.midY + miniature.foot + MapMiniature.shared.LABEL_GAP + Layout.labelHeight / 2), for: glide)
    }

    private func slideLabel(to place: CGPoint, for duration: TimeInterval) {
        let start = labelLayer.position
        labelLayer.position = place
        guard duration > 0, start != place else {
            labelLayer.removeAnimation(forKey: "place")
            return
        }
        let slide = CABasicAnimation(keyPath: "position")
        slide.fromValue = NSValue(cgPoint: start)
        slide.duration = duration
        labelLayer.add(slide, forKey: "place")
    }

    private func removeCanvas() {
        if let canvas, canvas.superlayer === layer { canvas.removeFromSuperlayer() }
        canvas = nil
    }

    /// Du marqueur à la miniature, et retour : un fondu.
    private func fade() {
        let fade = CATransition()
        fade.duration = 0.25
        layer.add(fade, forKey: "fondu")
    }

    /// La miniature arrive en grandissant, avec un léger rebond.
    private static var arrival: CAAnimation {
        let growth = CASpringAnimation(keyPath: "transform.scale")
        growth.fromValue = 0.6
        growth.damping = 14
        growth.stiffness = 260
        growth.duration = growth.settlingDuration
        return growth
    }

    override func prepareForReuse() {
        super.prepareForReuse()
        drawing = nil
        removeCanvas()
        layer.removeAnimation(forKey: "fondu")
    }
}

/// Vue d'annotation arrêt fusionné : un disque dont la taille et la couleur disent sa ligne la plus importante (métro, tram, bus C,
/// bus), posé sur l'endroit de l'arrêt ; de près, les badges de ses lignes dessous.
///
/// Que des images toutes faites (`MarkerImageCache`), une par badge et par sorte de disque : quand la carte bouge, le téléphone les
/// déplace sans rien redessiner.
final class MergedStopAnnotationView: MKAnnotationView {
    static let identifier = "stop"

    private enum Layout {
        /// Entre le disque et les badges, puis entre deux badges.
        static let gap: CGFloat = 3
        static let spacing: CGFloat = 2
        static let maxBadges = 4
        /// Le temps que mettent les badges à apparaître et le disque à changer de taille.
        static let change: CFTimeInterval = 0.2
    }

    /// Ce que montre la vue.
    private struct Look: Equatable {
        let lines: [String]
        let hasBadges: Bool
        let mark: NetworkCuts.StopMark
        let style: UIUserInterfaceStyle

        /// Le côté du disque.
        var side: CGFloat {
            let tier = StopTier.from(lines: lines)
            return hasBadges ? tier.badgeSize : tier.compactSize
        }
    }

    private let discLayer = CALayer()
    private var badgeLayers: [CALayer] = []
    /// Petit sens interdit rouge sur le disque : une partie des lignes ne passe plus.
    private let markLayer = CALayer()
    private var shown: Look?

    override init(annotation: MKAnnotation?, reuseIdentifier: String?) {
        super.init(annotation: annotation, reuseIdentifier: reuseIdentifier)
        backgroundColor = .clear
        layer.addSublayer(discLayer)
        markLayer.zPosition = 1
        layer.addSublayer(markLayer)
        registerForTraitChanges([UITraitUserInterfaceStyle.self]) { (view: Self, _: UITraitCollection) in
            guard let shown = view.shown else { return }
            view.show(shown.lines, hasBadges: shown.hasBadges, mark: shown.mark)
        }
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) not used") }

    // MARK: - API

    /// - Parameter animated: vrai quand la carte vient de s'approcher ou de s'éloigner sous les yeux de l'utilisateur : les badges
    ///   apparaissent en douceur.
    func apply(stop: MergedStop, showBadges: Bool, mark: NetworkCuts.StopMark, animated: Bool = false) {
        let before = shown
        show(stop.allLines.filter { !$0.hasPrefix("JD") }, hasBadges: showBadges, mark: mark)
        if animated, let before, let shown, before.hasBadges != shown.hasBadges { change(from: before.side / shown.side) }
    }

    /// Oublie ce qui est dessiné : le prochain `apply` reprend les images (changement de palette de couleurs).
    func invalidateLineColors() {
        shown = nil
    }

    // MARK: - Dessin

    private func show(_ lines: [String], hasBadges: Bool, mark: NetworkCuts.StopMark) {
        let look = Look(lines: lines, hasBadges: hasBadges && !lines.isEmpty, mark: mark, style: traitCollection.userInterfaceStyle)
        guard look != shown else { return }
        shown = look
        let tier = StopTier.from(lines: lines)
        displayPriority = tier == .metro ? .required : tier == .tramway ? .defaultHigh : .defaultLow
        zPriority = MapMarkerOrder.stop(tier)

        CATransaction.begin()
        CATransaction.setDisableActions(true)
        let badges = look.hasBadges ? badgeImages(for: lines) : []
        let width = badges.reduce(0) { $0 + $1.size.width } + Layout.spacing * CGFloat(max(badges.count - 1, 0))
        let side = look.side
        let height = side + (badges.first.map { Layout.gap + $0.size.height } ?? 0)
        bounds = CGRect(x: 0, y: 0, width: max(side, width), height: height)
        // L'endroit de l'arrêt est au milieu du disque
        centerOffset = CGPoint(x: 0, y: (height - side) / 2)

        let disc = CGRect(x: (bounds.width - side) / 2, y: 0, width: side, height: side)
        place(MarkerImageCache.stopDisc(
            tier: tier, primaryLine: StopTier.primaryLine(from: lines), hasBadges: look.hasBadges, isClosed: mark == .allLines, traits: traitCollection
        ), on: discLayer, at: CGPoint(x: disc.midX, y: disc.midY))
        placeBadges(badges, from: CGPoint(x: (bounds.width - width) / 2, y: side + Layout.gap))

        markLayer.isHidden = mark != .someLines
        if mark == .someLines {
            let sign = max(9, side * 0.6)
            markLayer.contents = MarkerImageCache.stopCutMark(traits: traitCollection).cgImage
            markLayer.frame = CGRect(x: disc.maxX - sign * 0.6, y: disc.minY - sign * 0.4, width: sign, height: sign)
        }
        CATransaction.commit()
    }

    private func badgeImages(for lines: [String]) -> [UIImage] {
        let badges = lines.prefix(Layout.maxBadges).map { MarkerImageCache.stopBadge($0, isLine: true, traits: traitCollection) }
        guard lines.count > Layout.maxBadges else { return badges }
        return badges + [MarkerImageCache.stopBadge("+\(lines.count - Layout.maxBadges)", isLine: false, traits: traitCollection)]
    }

    private func placeBadges(_ badges: [UIImage], from start: CGPoint) {
        while badgeLayers.count < badges.count {
            let badge = CALayer()
            layer.addSublayer(badge)
            badgeLayers.append(badge)
        }
        var x = start.x
        for (index, badge) in badgeLayers.enumerated() {
            badge.isHidden = index >= badges.count
            guard index < badges.count else { continue }
            let size = badges[index].size
            place(badges[index], on: badge, at: CGPoint(x: x + size.width / 2, y: start.y + size.height / 2))
            x += size.width + Layout.spacing
        }
    }

    private func place(_ image: UIImage, on layer: CALayer, at center: CGPoint) {
        layer.contents = image.cgImage
        layer.bounds = CGRect(origin: .zero, size: image.size)
        layer.position = center
    }

    /// Le disque grandit ou rapetisse sur place, et les badges apparaissent.
    private func change(from scale: CGFloat) {
        let growth = CABasicAnimation(keyPath: "transform.scale")
        growth.fromValue = scale
        growth.duration = Layout.change
        discLayer.add(growth, forKey: "taille")
        let arrival = CABasicAnimation(keyPath: "opacity")
        arrival.fromValue = 0
        arrival.duration = Layout.change
        for badge in badgeLayers { badge.add(arrival, forKey: "arrivée") }
    }
}
