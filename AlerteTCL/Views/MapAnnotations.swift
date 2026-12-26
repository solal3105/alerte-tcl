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
    /// La miniature qu'il montre dans les rues, et de quel côté elle le montre.
    var miniature: (image: CGImage, picture: MiniaturePicture)?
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

/// Ce qu'un véhicule montre selon le zoom (`MapStyle`) : de loin un point, puis son marqueur, et sa miniature dans les rues.
enum VehicleLook {
    case dot
    case marker
    /// - Parameters:
    ///   - picture: ce que montre l'image, que la vue redresse.
    ///   - side: le côté de l'image au milieu de l'écran (`MapMiniature`).
    ///   - view: comment on voit le véhicule là où il est.
    case miniature(CGImage, picture: MiniaturePicture, side: CGFloat, view: MiniatureView)

    fileprivate enum Kind { case dot, marker, miniature }

    fileprivate var kind: Kind {
        switch self {
        case .dot: .dot
        case .marker: .marker
        case .miniature: .miniature
        }
    }
}

/// Vue d'annotation véhicule (`VehicleLook`) :
/// - un disque plat 14 pt portant le sens de marche en blanc (pointe tournée selon le cap, absente si le cap est inconnu) ;
/// - un disque 32 pt portant le pictogramme du type, avec une flèche orbitale 10×7 pt et la capsule du numéro de ligne ;
/// - la miniature du véhicule, la capsule à ses pieds.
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
        static let dotSize:  CGFloat = 14
        static let dotDirectionSize: CGFloat = 8
        static let labelGap: CGFloat = 7    // sous le disque, au-delà de la course de la flèche
        static let labelHeight: CGFloat = 14
        static let labelRing: CGFloat = 1.5 // autour du numéro d'une miniature, pour le détacher de la carte
    }

    /// Le disque, ou la miniature.
    private let bodyLayer  = CALayer()
    private let arrowLayer = CALayer()
    /// Sens de marche en blanc sur le point.
    private let dotDirectionLayer = CALayer()
    /// Numéro de ligne dans une capsule, juste sous le véhicule.
    private let labelLayer = CALayer()
    /// Halo à la couleur de la ligne autour du véhicule sélectionné sur la carte.
    private let haloLayer  = CAShapeLayer()

    /// Véhicule sélectionné (filtre de ligne actif sur lui) : halo et passage au premier plan.
    var isFocusedVehicle = false {
        didSet { if isFocusedVehicle != oldValue { updateHalo() } }
    }
    private var shownKind: VehicleLook.Kind?
    private var shownLine: String?
    private var shownType: VehicleType?
    private var shownStyle: UIUserInterfaceStyle?
    private var shownView: MiniatureView?
    private var haloSize = CGSize.zero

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
        zPriority = MapMarkerOrder.vehicle

        haloLayer.isHidden = true
        for sublayer in [haloLayer, bodyLayer, arrowLayer, labelLayer, dotDirectionLayer] { layer.addSublayer(sublayer) }
        for imageLayer in [bodyLayer, arrowLayer, dotDirectionLayer] { imageLayer.contentsGravity = .resizeAspect }
        labelLayer.contentsGravity = .center

        arrowLayer.bounds = CGRect(x: 0, y: 0, width: Layout.arrowW, height: Layout.arrowH)
        dotDirectionLayer.bounds = CGRect(x: 0, y: 0, width: Layout.dotDirectionSize, height: Layout.dotDirectionSize)
        dotDirectionLayer.contents = MarkerImageCache.vehicleDotDirection.cgImage
        centerOffset = .zero
    }

    // MARK: - API

    /// Oublie la ligne rendue : le prochain `apply` régénère le corps (changement de palette de couleurs).
    func invalidateLineColors() {
        shownLine = nil
    }

    /// - Parameters:
    ///   - heading: vers où il va sur l'écran, en degrés depuis le haut ; `nil` si on ne le sait pas.
    ///   - glides: vrai si sa miniature a jusqu'au prochain top de l'horloge pour y venir ; faux quand la carte bouge, elle la suit
    ///     alors sur-le-champ.
    func apply(vehicle: Vehicle, heading: Double?, look: VehicleLook, glides: Bool = false) {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        if look.kind != shownKind || vehicle.lineName != shownLine || vehicle.vehicleType != shownType
            || traitCollection.userInterfaceStyle != shownStyle {
            if shownKind == .marker && look.kind == .miniature || shownKind == .miniature && look.kind == .marker { fade() }
            draw(vehicle, as: look.kind)
        }
        let center = CGPoint(x: bounds.midX, y: bounds.midY)
        let angle = CGFloat((heading ?? 0) * .pi / 180)
        switch look {
        case .dot:
            dotDirectionLayer.isHidden = heading == nil
            dotDirectionLayer.setAffineTransform(CGAffineTransform(rotationAngle: angle))
        case .marker:
            arrowLayer.isHidden = heading == nil
            arrowLayer.position = CGPoint(x: center.x + Layout.orbit * sin(angle), y: center.y - Layout.orbit * cos(angle))
            arrowLayer.setAffineTransform(CGAffineTransform(rotationAngle: angle))
        case .miniature(let image, let picture, let side, let view):
            let before = glides ? shownView : nil
            bodyLayer.contents = image
            bodyLayer.bounds = CGRect(x: 0, y: 0, width: side, height: side)
            place(bodyLayer, "transform", at: view.transform(of: picture), from: before?.transform(of: picture))
            let label = CGPoint(x: center.x, y: center.y + view.foot * side + MapMiniature.shared.LABEL_GAP + Layout.labelHeight / 2)
            place(labelLayer, "position", at: NSValue(cgPoint: label), from: before == nil ? nil : NSValue(cgPoint: labelLayer.position))
            shownView = view
            // Un cercle posé sur la chaussée
            let width = MapMiniature.shared.HALO * view.size * side
            haloSize = CGSize(width: width, height: width * view.flatness)
        }
        updateHalo()
        CATransaction.commit()
    }

    /// Pose un morceau de la miniature ; s'il vient de quelque part, il y glisse au rythme où elle avance, sans à-coups.
    private func place(_ layer: CALayer, _ key: String, at end: NSValue, from start: NSValue?) {
        layer.setValue(end, forKey: key)
        guard let start, start != end else {
            layer.removeAnimation(forKey: key)
            return
        }
        let glide = CABasicAnimation(keyPath: key)
        glide.fromValue = start
        glide.duration = AnimationClock.interval
        layer.add(glide, forKey: key)
    }

    /// Ce qui ne change qu'avec la ligne, le zoom et le thème : la taille du marqueur, son disque et son numéro.
    private func draw(_ vehicle: Vehicle, as kind: VehicleLook.Kind) {
        let isDot = kind == .dot
        let side = isDot ? Layout.dotSize : Layout.side
        bounds = CGRect(x: 0, y: 0, width: side, height: side)
        let center = CGPoint(x: side / 2, y: side / 2)
        arrowLayer.isHidden = true
        dotDirectionLayer.isHidden = true
        dotDirectionLayer.position = center
        labelLayer.isHidden = isDot
        // Une miniature se redresse autour du point de la chaussée où se tient le véhicule
        bodyLayer.anchorPoint = CGPoint(x: 0.5, y: kind == .miniature ? MapMiniature.shared.GROUND : 0.5)
        bodyLayer.position = center
        for layer in [bodyLayer, labelLayer] { layer.removeAllAnimations() }
        bodyLayer.setAffineTransform(.identity)
        shownView = nil
        if kind != .miniature {
            let body = isDot ? MarkerImageCache.vehicleDot(lineName: vehicle.lineName)
                             : MarkerImageCache.vehicleBody(lineName: vehicle.lineName, type: vehicle.vehicleType)
            let bodySide = isDot ? Layout.dotSize : Layout.bodySize
            bodyLayer.contents = body.cgImage
            bodyLayer.bounds = CGRect(x: 0, y: 0, width: bodySide, height: bodySide)
            haloSize = isDot ? CGSize(width: 24, height: 24) : CGSize(width: 46, height: 46)
        }
        if !isDot {
            arrowLayer.contents = MarkerImageCache.vehicleBearingArrow(lineName: vehicle.lineName).cgImage
            let label = MarkerImageCache.vehicleLabel(lineName: vehicle.lineName)
            let ring = kind == .miniature ? Layout.labelRing : 0
            labelLayer.contents = label.cgImage
            labelLayer.contentsScale = label.scale
            labelLayer.bounds = CGRect(origin: .zero, size: label.size).insetBy(dx: -ring, dy: -ring)
            labelLayer.cornerRadius = labelLayer.bounds.height / 2
            labelLayer.backgroundColor = kind == .miniature ? UIColor(Color.appMapChrome).resolvedColor(with: traitCollection).cgColor : nil
            labelLayer.position = CGPoint(x: center.x, y: center.y + Layout.bodySize / 2 + Layout.labelGap + Layout.labelHeight / 2)
        }
        shownKind = kind
        shownLine = vehicle.lineName
        shownType = vehicle.vehicleType
        shownStyle = traitCollection.userInterfaceStyle
    }

    /// Du marqueur à la miniature, un fondu.
    private func fade() {
        let fade = CATransition()
        fade.duration = 0.25
        layer.add(fade, forKey: "fondu")
    }

    /// Halo autour du corps du véhicule sélectionné.
    private func updateHalo() {
        guard isFocusedVehicle, let shownLine else {
            haloLayer.isHidden = true
            if zPriority != MapMarkerOrder.vehicle { zPriority = MapMarkerOrder.vehicle }
            return
        }
        let color = UIColor(LineColorHelper.backgroundColor(for: shownLine))
        haloLayer.path = UIBezierPath(ovalIn: CGRect(
            x: bounds.midX - haloSize.width / 2, y: bounds.midY - haloSize.height / 2, width: haloSize.width, height: haloSize.height
        )).cgPath
        haloLayer.fillColor   = color.withAlphaComponent(0.22).cgColor
        haloLayer.strokeColor = color.cgColor
        haloLayer.lineWidth   = 2
        haloLayer.isHidden    = false
        if zPriority != MapMarkerOrder.focusedVehicle { zPriority = MapMarkerOrder.focusedVehicle }
    }

    override func prepareForReuse() {
        super.prepareForReuse()
        shownKind = nil
        layer.removeAnimation(forKey: "fondu")
    }
}

private extension MiniatureView {
    /// Ce qui redresse l'image de `picture` pour qu'elle montre exactement cette vue.
    func transform(of picture: MiniaturePicture) -> NSValue {
        let stretch = stretch(picture: picture)
        return NSValue(caTransform3D: CATransform3DMakeAffineTransform(CGAffineTransform(a: stretch.a, b: stretch.b, c: stretch.c, d: stretch.d, tx: 0, ty: 0)))
    }
}

/// Vue d'annotation arrêt fusionné.
///
/// Mode compact (zoom éloigné) : simple disque dont la taille et la couleur
///   reflètent la hiérarchie de la ligne la plus importante (metro > tram > busC > bus).
/// Mode badges  (zoom serré)   : disque + capsules de ligne colorées en dessous.
///
///    ●          ← dot (coordonnée map = centre du dot)
///  C26 T1 …    ← badges (visibles en dessous à partir du seuil de zoom)
final class MergedStopAnnotationView: MKAnnotationView {
    static let identifier = "stop"

    private enum L {
        // Badges
        static let badgeH:   CGFloat = 14
        static let gap:      CGFloat = 3
        static let hPad:     CGFloat = 4
        static let spacing:  CGFloat = 2
        static let font = UIFont.systemFont(ofSize: 9.5, weight: .bold)
        static let maxBadges = 4
    }

    private let dotLayer: CALayer = {
        let l = CALayer()
        l.contentsGravity = .resizeAspect
        l.shadowColor  = UIColor.black.cgColor
        l.shadowOpacity = 0
        l.shadowRadius  = 2
        l.shadowOffset  = CGSize(width: 0, height: 1)
        return l
    }()
    private var badgeLayers: [CALayer] = []
    /// Ligne coupée à cet arrêt : petit sens interdit rouge sur le disque, ou disque gris barré si plus rien ne passe.
    private let markLayer: CALayer = {
        let l = CALayer()
        l.contentsGravity = .resizeAspect
        l.isHidden = true
        return l
    }()
    private var currentTier: StopTier = .bus
    private var currentPrimaryLine: String? = nil

    override init(annotation: MKAnnotation?, reuseIdentifier: String?) {
        super.init(annotation: annotation, reuseIdentifier: reuseIdentifier)
        backgroundColor = .clear
        displayPriority = .defaultLow
        zPriority = MapMarkerOrder.stop(.bus)
        layer.addSublayer(dotLayer)
        layer.addSublayer(markLayer)
        setCompact(tier: .bus, primaryLine: nil)
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) not used") }

    // MARK: - API

    func apply(stop: MergedStop, showBadges: Bool, mark: NetworkCuts.StopMark) {
        let visibleLines = stop.allLines.filter { !$0.hasPrefix("JD") }
        let tier        = StopTier.from(lines: visibleLines)
        let primaryLine = StopTier.primaryLine(from: visibleLines)

        // Priorité d'affichage et ordre selon la hiérarchie
        switch tier {
        case .metro:   displayPriority = .required
        case .tramway: displayPriority = .defaultHigh
        case .busC:    displayPriority = .defaultLow
        case .bus:     displayPriority = .defaultLow
        }
        zPriority = MapMarkerOrder.stop(tier)

        if showBadges && !visibleLines.isEmpty {
            let capped   = Array(visibleLines.prefix(L.maxBadges))
            let overflow = visibleLines.count - capped.count
            setBadges(lines: capped, overflow: overflow, tier: tier, primaryLine: primaryLine)
        } else {
            setCompact(tier: tier, primaryLine: primaryLine)
        }
        applyMark(mark)
    }

    override func prepareForReuse() {
        super.prepareForReuse()
        setCompact(tier: .bus, primaryLine: nil)
        markLayer.isHidden = true
    }

    /// Plus aucune ligne : le disque devient un cercle gris barré. Une partie des lignes : sens interdit en haut à droite.
    private func applyMark(_ mark: NetworkCuts.StopMark) {
        let dot = dotLayer.frame
        switch mark {
        case .allLines:
            dotLayer.contents = MarkerImageCache.stopCutMark(allLines: true).cgImage
            markLayer.isHidden = true
        case .someLines:
            let side = max(9, dot.width * 0.6)
            markLayer.contents = MarkerImageCache.stopCutMark(allLines: false).cgImage
            markLayer.frame = CGRect(x: dot.maxX - side * 0.6, y: dot.minY - side * 0.4, width: side, height: side)
            markLayer.isHidden = false
        default:
            markLayer.isHidden = true
        }
    }

    // MARK: - Layouts

    private func setCompact(tier: StopTier, primaryLine: String?) {
        badgeLayers.forEach { $0.removeFromSuperlayer() }
        badgeLayers = []
        dotLayer.shadowOpacity = 0
        let s = tier.compactSize
        dotLayer.contents = MarkerImageCache.mergedStopDot(tier: tier, primaryLine: primaryLine, forBadge: false).cgImage
        bounds         = CGRect(origin: .zero, size: CGSize(width: s, height: s))
        dotLayer.frame = CGRect(origin: .zero, size: CGSize(width: s, height: s))
        centerOffset   = .zero
    }

    private func setBadges(lines: [String], overflow: Int, tier: StopTier, primaryLine: String?) {
        badgeLayers.forEach { $0.removeFromSuperlayer() }
        badgeLayers = []

        dotLayer.shadowOpacity = tier == .metro ? 0.30 : 0.22
        dotLayer.contents = MarkerImageCache.mergedStopDot(tier: tier, primaryLine: primaryLine, forBadge: true).cgImage

        let d = tier.badgeSize

        // Construction de la liste d'items avec éventuel overflow
        var allItems: [(text: String, isOverflow: Bool)] = lines.map { ($0, false) }
        if overflow > 0 { allItems.append(("+\(overflow)", true)) }

        // Pré-calculer les largeurs des badges
        var badgeWidths: [CGFloat] = []
        var totalBadgeW: CGFloat = 0
        for item in allItems {
            let tw = ceil((item.text as NSString).size(withAttributes: [.font: L.font]).width)
            let bw = tw + 2 * L.hPad
            badgeWidths.append(bw)
            totalBadgeW += bw
        }
        totalBadgeW += L.spacing * CGFloat(max(allItems.count - 1, 0))

        let totalW = max(d, totalBadgeW)
        let totalH = d + L.gap + L.badgeH

        bounds = CGRect(origin: .zero, size: CGSize(width: totalW, height: totalH))

        // Dot centré horizontalement en haut
        let dotX = (totalW - d) / 2
        dotLayer.frame = CGRect(x: dotX, y: 0, width: d, height: d)

        // Rangée de badges centrée sous le dot
        var x = (totalW - totalBadgeW) / 2
        let y = d + L.gap

        for (item, bw) in zip(allItems, badgeWidths) {
            let bgColor: UIColor
            let txtColor: UIColor
            let needsBorder: Bool

            if item.isOverflow {
                bgColor     = UIColor(Color.appNeutralFill)
                txtColor    = UIColor.secondaryLabel
                needsBorder = false
            } else {
                bgColor     = UIColor(LineColorHelper.backgroundColor(for: item.text))
                txtColor    = UIColor(LineColorHelper.textColor(for: item.text))
                needsBorder = LineColorHelper.needsBorder(for: item.text)
            }

            // Capsule de fond
            let bg = CALayer()
            bg.frame           = CGRect(x: x, y: y, width: bw, height: L.badgeH)
            bg.backgroundColor = bgColor.cgColor
            bg.cornerRadius    = L.badgeH / 2
            bg.masksToBounds   = false  // false pour permettre contour + ombre éventuelle

            // Bordure fine sur les badges à fond clair (bus blanc)
            if needsBorder {
                bg.borderWidth = 0.5
                bg.borderColor = UIColor(Color.appNeutralBorder).cgColor
            }
            // Clip après borderColor pour que le texte reste dans la capsule
            bg.masksToBounds   = true

            // Texte
            let txt = CATextLayer()
            txt.string         = item.text
            txt.font           = L.font
            txt.fontSize       = 9.5
            txt.foregroundColor = txtColor.cgColor
            txt.alignmentMode  = .center
            txt.contentsScale  = UIScreen.main.scale
            // Centrer verticalement le texte dans le badge
            let textH: CGFloat = 12
            txt.frame          = CGRect(x: L.hPad,
                                        y: (L.badgeH - textH) / 2,
                                        width: bw - 2 * L.hPad,
                                        height: textH)

            bg.addSublayer(txt)
            layer.addSublayer(bg)
            badgeLayers.append(bg)
            x += bw + L.spacing
        }

        // La coordonnée map pointe sur le centre du dot
        centerOffset = CGPoint(x: 0, y: totalH / 2 - d / 2)
    }
}
