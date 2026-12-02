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
/// au-dessus des bus), les repères des coupures, les véhicules, et le véhicule suivi tout en haut. Les
/// tracés, lignes et coupures, restent sous tous les marqueurs. Le même ordre que les couches Android.
enum MapMarkerOrder {
    static func stop(_ tier: StopTier) -> MKAnnotationViewZPriority {
        switch tier {
        case .bus: MKAnnotationViewZPriority(rawValue: 100)
        case .busC: MKAnnotationViewZPriority(rawValue: 110)
        case .tramway: MKAnnotationViewZPriority(rawValue: 120)
        case .metro: MKAnnotationViewZPriority(rawValue: 130)
        }
    }

    static let cutMarker = MKAnnotationViewZPriority(rawValue: 400)
    static let vehicle = MKAnnotationViewZPriority(rawValue: 600)
    static let focusedVehicle = MKAnnotationViewZPriority(rawValue: 900)
}

// MARK: - Annotation views

/// Vue d'annotation véhicule.
///
/// **Mode simplifié** (sous `MapStyle.ZOOM_VEHICLE_BODY`) : disque plat 14 pt portant le sens
/// de marche en blanc (pointe tournée selon le cap, absente si le cap est inconnu).
///
/// **Mode complet** : disque 32 pt portant le pictogramme du type + flèche orbitale 10×7 pt
/// et capsule du numéro de ligne, dans un frame 76×76 pt.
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
        static let dotSize:  CGFloat = 14   // mode simplifié
        static let dotDirectionSize: CGFloat = 8
        static let labelGap: CGFloat = 7    // sous le disque, au-delà de la course de la flèche
        static let labelHeight: CGFloat = 14
    }

    private let bodyLayer  = CALayer()
    private let arrowLayer = CALayer()
    /// Sens de marche en blanc sur le disque du mode simplifié.
    private let dotDirectionLayer = CALayer()
    /// Numéro de ligne dans une capsule, juste sous le disque.
    private let labelLayer = CALayer()
    /// Halo à la couleur de la ligne autour du véhicule sélectionné sur la carte.
    private let haloLayer  = CAShapeLayer()

    /// Véhicule sélectionné (filtre de ligne actif sur lui) : halo et passage au premier plan.
    var isFocusedVehicle = false {
        didSet { if isFocusedVehicle != oldValue { updateHalo() } }
    }
    private var currentLineName:  String?
    private var currentVehicleType: VehicleType?
    private var currentSimplified: Bool = false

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

        bounds = CGRect(origin: .zero, size: CGSize(width: Layout.side, height: Layout.side))

        haloLayer.isHidden = true
        layer.addSublayer(haloLayer)
        layer.addSublayer(bodyLayer)
        layer.addSublayer(arrowLayer)
        layer.addSublayer(labelLayer)
        layer.addSublayer(dotDirectionLayer)
        labelLayer.contentsGravity = .resizeAspect
        labelLayer.isHidden = true

        bodyLayer.bounds   = CGRect(origin: .zero, size: CGSize(width: Layout.bodySize, height: Layout.bodySize))
        bodyLayer.position = CGPoint(x: Layout.side / 2, y: Layout.side / 2)
        bodyLayer.contentsGravity = .resizeAspect

        arrowLayer.bounds          = CGRect(origin: .zero, size: CGSize(width: Layout.arrowW, height: Layout.arrowH))
        arrowLayer.position        = CGPoint(x: Layout.side / 2, y: Layout.side / 2 - Layout.orbit)
        arrowLayer.contentsGravity = .resizeAspect
        arrowLayer.isHidden        = true

        dotDirectionLayer.bounds   = CGRect(origin: .zero, size: CGSize(width: Layout.dotDirectionSize, height: Layout.dotDirectionSize))
        dotDirectionLayer.position = CGPoint(x: Layout.dotSize / 2, y: Layout.dotSize / 2)
        dotDirectionLayer.contents = MarkerImageCache.vehicleDotDirection.cgImage
        dotDirectionLayer.contentsGravity = .resizeAspect
        dotDirectionLayer.isHidden = true

        centerOffset = .zero
    }

    // MARK: - API

    /// Halo autour du corps : diamètre 46 pt en mode complet, 24 pt autour du point en mode simplifié.
    private func updateHalo() {
        guard isFocusedVehicle, let lineName = currentLineName else {
            haloLayer.isHidden = true
            if zPriority != MapMarkerOrder.vehicle { zPriority = MapMarkerOrder.vehicle }
            return
        }
        let center = currentSimplified ? CGPoint(x: Layout.dotSize / 2, y: Layout.dotSize / 2)
                                       : CGPoint(x: Layout.side / 2, y: Layout.side / 2)
        let diameter: CGFloat = currentSimplified ? 24 : 46
        let rect = CGRect(x: center.x - diameter / 2, y: center.y - diameter / 2, width: diameter, height: diameter)
        let color = UIColor(LineColorHelper.backgroundColor(for: lineName))
        haloLayer.path        = UIBezierPath(ovalIn: rect).cgPath
        haloLayer.fillColor   = color.withAlphaComponent(0.22).cgColor
        haloLayer.strokeColor = color.cgColor
        haloLayer.lineWidth   = 2
        haloLayer.isHidden    = false
        if zPriority != MapMarkerOrder.focusedVehicle { zPriority = MapMarkerOrder.focusedVehicle }
    }

    /// Oublie la ligne rendue : le prochain `apply` régénère le corps (changement de palette de couleurs).
    func invalidateLineColors() {
        currentLineName = nil
    }

    func apply(vehicle: Vehicle, bearing: Double, simplified: Bool) {
        CATransaction.begin()
        CATransaction.setDisableActions(true)

        if simplified {
            // ── Mode dot : frame 14×14, sens de marche en blanc ─────────────
            if !currentSimplified || currentLineName != vehicle.lineName {
                let d = Layout.dotSize
                bounds = CGRect(origin: .zero, size: CGSize(width: d, height: d))
                bodyLayer.bounds   = CGRect(origin: .zero, size: CGSize(width: d, height: d))
                bodyLayer.position = CGPoint(x: d / 2, y: d / 2)
                bodyLayer.contents = MarkerImageCache.vehicleDot(lineName: vehicle.lineName).cgImage
                centerOffset = .zero
                currentLineName = vehicle.lineName
            }
            arrowLayer.isHidden = true
            labelLayer.isHidden = true
            dotDirectionLayer.isHidden = bearing == 0
            dotDirectionLayer.setAffineTransform(CGAffineTransform(rotationAngle: CGFloat(bearing * .pi / 180)))
            currentSimplified = true

        } else {
            // ── Mode complet : frame 56×56, corps + flèche ─────────────────
            if currentSimplified {
                // Restaurer la géométrie pleine taille
                bounds = CGRect(origin: .zero, size: CGSize(width: Layout.side, height: Layout.side))
                bodyLayer.bounds   = CGRect(origin: .zero, size: CGSize(width: Layout.bodySize, height: Layout.bodySize))
                bodyLayer.position = CGPoint(x: Layout.side / 2, y: Layout.side / 2)
                centerOffset = .zero
                currentLineName = nil  // forcer re-rendu du corps
            }
            dotDirectionLayer.isHidden = true

            if currentLineName != vehicle.lineName || currentVehicleType != vehicle.vehicleType {
                bodyLayer.contents = MarkerImageCache.vehicleBody(lineName: vehicle.lineName, type: vehicle.vehicleType).cgImage
                let label = MarkerImageCache.vehicleLabel(lineName: vehicle.lineName)
                labelLayer.contents = label.cgImage
                labelLayer.bounds   = CGRect(origin: .zero, size: label.size)
                labelLayer.position = CGPoint(x: Layout.side / 2,
                                              y: Layout.side / 2 + Layout.bodySize / 2 + Layout.labelGap + Layout.labelHeight / 2)
                currentLineName = vehicle.lineName
                currentVehicleType = vehicle.vehicleType
            }
            labelLayer.isHidden = false

            if bearing != 0 {
                arrowLayer.contents = MarkerImageCache.vehicleBearingArrow(lineName: vehicle.lineName).cgImage
                arrowLayer.isHidden = false
                let θ = CGFloat(bearing * .pi / 180)
                arrowLayer.position = CGPoint(
                    x: Layout.side / 2 + Layout.orbit * sin(θ),
                    y: Layout.side / 2 - Layout.orbit * cos(θ)
                )
                arrowLayer.setAffineTransform(CGAffineTransform(rotationAngle: θ))
            } else {
                arrowLayer.isHidden = true
            }

            currentSimplified = false
        }

        updateHalo()

        CATransaction.commit()
    }

    override func prepareForReuse() {
        super.prepareForReuse()
        currentLineName   = nil
        currentVehicleType = nil
        currentSimplified = false
        arrowLayer.isHidden = true
        labelLayer.isHidden = true
        dotDirectionLayer.isHidden = true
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
