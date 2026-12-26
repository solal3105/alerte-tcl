import UIKit
import SwiftUI
import Shared

// MARK: - Stop Tier

/// Hiérarchie visuelle des arrêts TCL sur la carte.
/// Dérivée des lignes desservies : metro > tramway > busC > bus.
enum StopTier: Int {
    case metro
    case tramway
    case busC
    case bus

    // MARK: Dimensions

    /// Diamètre du dot en mode compact (zoom éloigné)
    var compactSize: CGFloat {
        switch self {
        case .metro:   return 17
        case .tramway: return 15
        case .busC:    return 13
        case .bus:     return 11
        }
    }

    /// Diamètre du dot en mode badges (zoom serré)
    var badgeSize: CGFloat {
        switch self {
        case .metro:   return 20
        case .tramway: return 17
        case .busC:    return 15
        case .bus:     return 13
        }
    }

    /// Épaisseur de l'anneau blanc extérieur
    var strokeWidth: CGFloat {
        switch self {
        case .metro:   return 2.5
        case .tramway: return 2.0
        case .busC:    return 1.8
        case .bus:     return 1.5
        }
    }

    /// Métro et tramway prennent la couleur officielle de leur ligne principale.
    var usesLineColor: Bool { self == .metro || self == .tramway }

    // MARK: Factory

    static func from(lines: [String]) -> StopTier {
        let modes = lines.map { TransportMode.detectFromLine($0) }
        if modes.contains(.metro)   { return .metro }
        if modes.contains(.tramway) { return .tramway }
        if modes.contains(.busC)    { return .busC }
        return .bus
    }

    /// Première ligne de la hiérarchie la plus haute parmi `lines`
    static func primaryLine(from lines: [String]) -> String? {
        lines.min { a, b in
            TransportMode.detectFromLine(a).sortOrder < TransportMode.detectFromLine(b).sortOrder
        }
    }
}

/// Cache d'images pré-rendues pour les marqueurs de carte UIKit.
///
/// **Pourquoi** : `Annotation(coordinate:) { SwiftUIView }` crée un `UIHostingView`
/// + un sous-graphe `AttributeGraph` par marqueur. Avec 300+ marqueurs,
/// `beginTransaction` doit visiter chaque sous-graphe à chaque tick d'animation
/// (≈ 27 % du CPU, O(N) par tick même avec `.equatable()`).
///
/// Une `UIImage` posée sur `MKAnnotationView.image` n'a ni graphe, ni
/// transaction : le seul coût au tick est le repositionnement MapKit
/// (irréductible, ≈ 7 %).
///
/// Les clés sont construites à partir des **données discriminantes du rendu**
/// uniquement (couleur, icône, taille). Un même couple (ligneA, bus) partage
/// une seule image pour tous les véhicules.
enum MarkerImageCache {

    // MARK: - Public API

    /// Corps du marqueur véhicule : disque à la couleur de la ligne portant le pictogramme de son type
    /// (même rendu qu'Android). Taille fixe 32×32 pt ; la flèche de cap et le numéro sont des layers séparés.
    static func vehicleBody(lineName: String, type: VehicleType) -> UIImage {
        let key = "\(type.rawValue)|\(lineName)" as NSString
        if let cached = vehicleBodyCache.object(forKey: key) { return cached }
        let image = renderVehicleBody(lineName: lineName, symbol: type.icon)
        vehicleBodyCache.setObject(image, forKey: key)
        return image
    }

    /// Numéro de ligne dans une capsule à la couleur de la ligne, affiché sous le disque. Hauteur fixe 14 pt.
    static func vehicleLabel(lineName: String) -> UIImage {
        let key = lineName as NSString
        if let cached = vehicleLabelCache.object(forKey: key) { return cached }
        let image = renderVehicleLabel(lineName: lineName)
        vehicleLabelCache.setObject(image, forKey: key)
        return image
    }

    /// Triangle directionnel (pointe en haut, à rotater via `CALayer.transform`).
    /// Colorié à la couleur de la ligne.
    static func vehicleBearingArrow(lineName: String) -> UIImage {
        let key = lineName as NSString
        if let cached = bearingArrowCache.object(forKey: key) { return cached }
        let image = renderBearingArrow(color: uiColor(LineColorHelper.backgroundColor(for: lineName)))
        bearingArrowCache.setObject(image, forKey: key)
        return image
    }

    /// Le disque d'un arrêt, au milieu de l'image, sa taille et sa couleur selon sa ligne la plus importante ; gris et barré quand
    /// plus aucune ligne n'y passe. Au-dessus de ses badges, il est plus grand. Son ombre est déjà dans l'image, qu'elle agrandit :
    /// la carte n'a pas à la recalculer chaque fois qu'elle bouge.
    static func stopDisc(tier: StopTier, primaryLine: String?, hasBadges: Bool, isClosed: Bool, traits: UITraitCollection) -> UIImage {
        // La ligne ne compte que pour le métro et le tramway, dont elle donne la couleur
        let line = tier.usesLineColor && !isClosed ? (primaryLine ?? "") : ""
        return stopImage("disque \(tier.rawValue) \(line) \(hasBadges) \(isClosed)", traits: traits) {
            renderStopDisc(tier: tier, primaryLine: primaryLine, hasBadges: hasBadges, isClosed: isClosed)
        }
    }

    /// Un badge sous le disque d'un arrêt, haut de 14 pt : le numéro d'une ligne, ou « +3 » pour celles qui n'y tiennent pas.
    static func stopBadge(_ text: String, isLine: Bool, traits: UITraitCollection) -> UIImage {
        stopImage("badge \(text) \(isLine)", traits: traits) { renderStopBadge(text, isLine: isLine) }
    }

    /// Petit sens interdit rouge, posé sur le disque d'un arrêt où une partie des lignes ne passe plus.
    static func stopCutMark(traits: UITraitCollection) -> UIImage {
        stopImage("coupure", traits: traits, render: renderNoEntry)
    }

    /// L'image d'un arrêt gardée sous cette clé, ou celle que `render` dessine dans le thème de `traits`.
    private static func stopImage(_ key: String, traits: UITraitCollection, render: () -> UIImage) -> UIImage {
        let key = "\(key) \(traits.userInterfaceStyle.rawValue)" as NSString
        if let cached = stopCache.object(forKey: key) { return cached }
        var image = UIImage()
        traits.performAsCurrent { image = render() }
        stopCache.setObject(image, forKey: key)
        return image
    }

    /// Petit disque plat (dezoom) : cercle de couleur sans icône ni flèche.
    /// Taille fixe 14×14 pt. Clé = nom de ligne (la couleur dépend uniquement de la ligne).
    static func vehicleDot(lineName: String) -> UIImage {
        let key = lineName as NSString
        if let cached = vehicleDotCache.object(forKey: key) { return cached }
        let image = renderVehicleDot(lineName: lineName)
        vehicleDotCache.setObject(image, forKey: key)
        return image
    }

    /// Pointe de flèche blanche 8 pt (pointe vers le haut = nord), posée au centre du disque dezoom
    /// et tournée selon le cap. Même image pour toutes les lignes.
    static let vehicleDotDirection: UIImage = {
        let s: CGFloat = 8
        return imageRenderer(size: CGSize(width: s, height: s)).image { ctx in
            let cg = ctx.cgContext
            cg.move(to: CGPoint(x: s / 2, y: 0))
            cg.addLine(to: CGPoint(x: s, y: s))
            cg.addLine(to: CGPoint(x: s / 2, y: s * 0.7))
            cg.addLine(to: CGPoint(x: 0, y: s))
            cg.closePath()
            UIColor.white.setFill()
            cg.fillPath()
        }
    }()

    /// Marqueur d'une station Vélo'v : carré arrondi à la couleur de disponibilité, le pictogramme du
    /// filtre courant et le texte du marqueur (un nombre, ou une fourchette « 12–25 » qui l'élargit).
    static func velovMarker(label: String, availability: AvailabilityColor, symbol: String) -> UIImage {
        let key = "velov-\(label)-\(availability.name)-\(symbol)" as NSString
        if let cached = velovCache.object(forKey: key) { return cached }
        let image = renderVelovMarker(label: label, color: velovColor(availability), symbol: symbol)
        velovCache.setObject(image, forKey: key)
        return image
    }

    /// Point d'une station Vélo'v vue de loin : disque à la couleur de disponibilité cerclé de blanc.
    static func velovDot(availability: AvailabilityColor) -> UIImage {
        let key = "velov-dot-\(availability.name)" as NSString
        if let cached = velovCache.object(forKey: key) { return cached }
        let image = renderVelovDot(color: velovColor(availability))
        velovCache.setObject(image, forKey: key)
        return image
    }

    /// Vide toutes les images : à appeler quand la palette des couleurs de lignes change.
    static func clearAll() {
        vehicleBodyCache.removeAllObjects()
        vehicleLabelCache.removeAllObjects()
        bearingArrowCache.removeAllObjects()
        vehicleDotCache.removeAllObjects()
        stopCache.removeAllObjects()
    }

    // MARK: - Types


    // MARK: - Caches (type-safe, purgés automatiquement en cas de pression mémoire)

    private static let vehicleBodyCache: NSCache<NSString, UIImage>     = makeCache(name: "marker.vehicleBody", limit: 256)
    private static let vehicleLabelCache: NSCache<NSString, UIImage>    = makeCache(name: "marker.vehicleLabel", limit: 256)
    private static let bearingArrowCache: NSCache<NSString, UIImage>     = makeCache(name: "marker.arrow",       limit: 128)
    private static let vehicleDotCache:   NSCache<NSString, UIImage>      = makeCache(name: "marker.dot",         limit: 128)
    private static let stopCache: NSCache<NSString, UIImage>             = makeCache(name: "marker.stop",        limit: 512)
    // Les fourchettes prévues multiplient les textes : de quoi garder toutes celles d'un glissement du curseur.
    private static let velovCache: NSCache<NSString, UIImage>            = makeCache(name: "marker.velov",       limit: 1024)

    private static func makeCache<K, V>(name: String, limit: Int) -> NSCache<K, V> {
        let cache = NSCache<K, V>()
        cache.name = name
        cache.countLimit = limit
        return cache
    }

    // MARK: - Cache keys



    // MARK: - Renderers

    /// Dimensions communes (en points, scale = écran).
    private enum Dim {
        static let vehicleDiameter: CGFloat = 32
        static let vehicleLabelHeight: CGFloat = 14
        static let stopBadgeHeight: CGFloat = 14
        static let arrowWidth:      CGFloat = 10
        static let arrowHeight:     CGFloat = 7
    }

    private static func renderVehicleBody(lineName: String, symbol: String) -> UIImage {
        let size = CGSize(width: Dim.vehicleDiameter, height: Dim.vehicleDiameter)
        let bg = uiColor(LineColorHelper.backgroundColor(for: lineName))
        let fg = uiColor(LineColorHelper.textColor(for: lineName))
        let configuration = UIImage.SymbolConfiguration(pointSize: 14, weight: .bold)
        let glyph = UIImage(systemName: symbol, withConfiguration: configuration)?.withTintColor(fg, renderingMode: .alwaysOriginal)

        return imageRenderer(size: size).image { ctx in
            let cg = ctx.cgContext
            let rect = CGRect(origin: .zero, size: size)

            // Disque
            bg.setFill()
            cg.fillEllipse(in: rect)

            // Bordure fine
            cg.setStrokeColor(UIColor.black.withAlphaComponent(0.15).cgColor)
            cg.setLineWidth(0.5)
            cg.strokeEllipse(in: rect.insetBy(dx: 0.25, dy: 0.25))

            // Pictogramme du type de véhicule, centré
            if let glyph {
                let glyphSize = glyph.size
                glyph.draw(in: CGRect(x: (size.width - glyphSize.width) / 2, y: (size.height - glyphSize.height) / 2,
                                      width: glyphSize.width, height: glyphSize.height))
            }
        }
    }

    private static func renderVehicleLabel(lineName: String) -> UIImage {
        let bg = uiColor(LineColorHelper.backgroundColor(for: lineName))
        let fg = uiColor(LineColorHelper.textColor(for: lineName))
        let attributes: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: 10, weight: .heavy),
            .foregroundColor: fg,
        ]
        let text = lineName as NSString
        let textSize = text.size(withAttributes: attributes)
        let size = CGSize(width: ceil(textSize.width) + 10, height: Dim.vehicleLabelHeight)

        return imageRenderer(size: size).image { ctx in
            let cg = ctx.cgContext
            let rect = CGRect(origin: .zero, size: size)
            let capsule = UIBezierPath(roundedRect: rect.insetBy(dx: 0.25, dy: 0.25), cornerRadius: size.height / 2)
            bg.setFill()
            capsule.fill()
            cg.setStrokeColor(UIColor.black.withAlphaComponent(0.15).cgColor)
            cg.setLineWidth(0.5)
            capsule.stroke()
            text.draw(at: CGPoint(x: (size.width - textSize.width) / 2, y: (size.height - textSize.height) / 2), withAttributes: attributes)
        }
    }

    private static func velovColor(_ availability: AvailabilityColor) -> UIColor {
        uiColor(Color(token: AppColors.shared.parkingAvailability(color: availability)))
    }

    private static func renderVelovMarker(label: String, color: UIColor, symbol: String) -> UIImage {
        let text = label as NSString
        let attributes: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: 10, weight: .heavy),
            .foregroundColor: UIColor.white,
        ]
        let textSize = text.size(withAttributes: attributes)
        // Carré de 30 pt pour un nombre, élargi pour qu'une fourchette garde 5 pt de marge de chaque côté.
        let size = CGSize(width: max(30, ceil(textSize.width) + 13), height: 30)
        return imageRenderer(size: size).image { ctx in
            let cg = ctx.cgContext
            let rect = CGRect(origin: .zero, size: size).insetBy(dx: 1.5, dy: 1.5)
            let path = UIBezierPath(roundedRect: rect, cornerRadius: 9)
            cg.setShadow(offset: CGSize(width: 0, height: 1), blur: 2, color: UIColor.black.withAlphaComponent(0.25).cgColor)
            color.setFill()
            path.fill()
            cg.setShadow(offset: .zero, blur: 0, color: nil)
            UIColor.white.withAlphaComponent(0.9).setStroke()
            path.lineWidth = 1.5
            path.stroke()

            let iconConfig = UIImage.SymbolConfiguration(pointSize: 9, weight: .bold)
            if let icon = UIImage(systemName: symbol, withConfiguration: iconConfig)?.withTintColor(.white, renderingMode: .alwaysOriginal) {
                let s = icon.size
                icon.draw(in: CGRect(x: (size.width - s.width) / 2, y: 4, width: s.width, height: s.height))
            }
            text.draw(at: CGPoint(x: (size.width - textSize.width) / 2, y: size.height - textSize.height - 3), withAttributes: attributes)
        }
    }

    private static func renderVelovDot(color: UIColor) -> UIImage {
        // Disque de 16 pt, liseré blanc de 2 pt à cheval sur son bord, et la place de son ombre autour.
        let diameter: CGFloat = 16
        let margin: CGFloat = 5
        let side = diameter + 2 * margin
        return imageRenderer(size: CGSize(width: side, height: side)).image { ctx in
            let cg = ctx.cgContext
            let disc = CGRect(x: margin, y: margin, width: diameter, height: diameter)
            cg.setShadow(offset: CGSize(width: 0, height: 1), blur: 3, color: color.withAlphaComponent(0.5).cgColor)
            color.setFill()
            cg.fillEllipse(in: disc)
            cg.setShadow(offset: .zero, blur: 0, color: nil)
            cg.setStrokeColor(UIColor.white.cgColor)
            cg.setLineWidth(2)
            cg.strokeEllipse(in: disc)
        }
    }

    private static func renderStopDisc(tier: StopTier, primaryLine: String?, hasBadges: Bool, isClosed: Bool) -> UIImage {
        let side = hasBadges ? tier.badgeSize : tier.compactSize
        // Sans badges, seuls le métro et le tramway se détachent de la carte par une ombre
        let hasShadow = hasBadges || tier.usesLineColor
        let margin: CGFloat = hasShadow ? 6 : 0
        let disc = CGRect(x: margin, y: margin, width: side, height: side)
        return imageRenderer(size: CGSize(width: side + 2 * margin, height: side + 2 * margin)).image { ctx in
            let cg = ctx.cgContext
            if hasShadow {
                let opacity = hasBadges && tier != .metro ? 0.22 : 0.30
                cg.setShadow(offset: CGSize(width: 0, height: 1), blur: hasBadges ? 4 : 2.5, color: UIColor.black.withAlphaComponent(opacity).cgColor)
                cg.beginTransparencyLayer(auxiliaryInfo: nil)
            }
            if isClosed { drawCrossedStop(in: disc, on: cg) } else { drawStopDot(tier: tier, primaryLine: primaryLine, in: disc, on: cg) }
            if hasShadow { cg.endTransparencyLayer() }
        }
    }

    private static func renderStopBadge(_ text: String, isLine: Bool) -> UIImage {
        let attributes: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: 9.5, weight: .bold),
            .foregroundColor: isLine ? uiColor(LineColorHelper.textColor(for: text)) : UIColor.secondaryLabel,
        ]
        let text = text as NSString
        let textSize = text.size(withAttributes: attributes)
        let size = CGSize(width: ceil(textSize.width) + 8, height: Dim.stopBadgeHeight)
        return imageRenderer(size: size).image { _ in
            let rect = CGRect(origin: .zero, size: size)
            (isLine ? uiColor(LineColorHelper.backgroundColor(for: text as String)) : uiColor(.appNeutralFill)).setFill()
            UIBezierPath(roundedRect: rect, cornerRadius: size.height / 2).fill()
            if isLine && LineColorHelper.needsBorder(for: text as String) {
                let border = UIBezierPath(roundedRect: rect.insetBy(dx: 0.25, dy: 0.25), cornerRadius: size.height / 2)
                border.lineWidth = 0.5
                uiColor(.appNeutralBorder).setStroke()
                border.stroke()
            }
            text.draw(at: CGPoint(x: (size.width - textSize.width) / 2, y: (size.height - textSize.height) / 2), withAttributes: attributes)
        }
    }

    private static func drawCrossedStop(in disc: CGRect, on cg: CGContext) {
        let unit = disc.width / 16
        let ring = disc.insetBy(dx: unit, dy: unit)
        UIColor.white.setFill()
        cg.fillEllipse(in: ring)
        cg.setStrokeColor(uiColor(.appCutTrace).cgColor)
        cg.setLineWidth(1.6 * unit)
        cg.strokeEllipse(in: ring)
        cg.setLineCap(.round)
        let cross = disc.insetBy(dx: 5 * unit, dy: 5 * unit)
        cg.move(to: CGPoint(x: cross.minX, y: cross.minY)); cg.addLine(to: CGPoint(x: cross.maxX, y: cross.maxY))
        cg.move(to: CGPoint(x: cross.maxX, y: cross.minY)); cg.addLine(to: CGPoint(x: cross.minX, y: cross.maxY))
        cg.strokePath()
    }

    private static func renderNoEntry() -> UIImage {
        let side: CGFloat = 12
        return imageRenderer(size: CGSize(width: side, height: side)).image { ctx in
            let cg = ctx.cgContext
            let disc = CGRect(x: 0.5, y: 0.5, width: side - 1, height: side - 1)
            uiColor(.appError).setFill()
            cg.fillEllipse(in: disc)
            cg.setStrokeColor(UIColor.white.cgColor)
            cg.setLineWidth(1)
            cg.strokeEllipse(in: disc)
            UIColor.white.setFill()
            cg.fill(CGRect(x: 3, y: side / 2 - 1, width: side - 6, height: 2))
        }
    }

    private static func renderBearingArrow(color: UIColor) -> UIImage {
        let size = CGSize(width: Dim.arrowWidth, height: Dim.arrowHeight)
        return imageRenderer(size: size).image { ctx in
            let cg = ctx.cgContext
            cg.move(to: CGPoint(x: size.width / 2, y: 0))
            cg.addLine(to: CGPoint(x: size.width, y: size.height))
            cg.addLine(to: CGPoint(x: 0, y: size.height))
            cg.closePath()
            color.setFill()
            cg.fillPath()
        }
    }

    private static func drawStopDot(tier: StopTier, primaryLine: String?, in disc: CGRect, on cg: CGContext) {
        // Couleur du noyau : celle de la ligne principale pour le métro et le tramway, sinon celle du tier
        let color: UIColor = switch tier {
        case .metro, .tramway: uiColor(LineColorHelper.backgroundColor(for: primaryLine ?? ""))
        case .busC: UIColor(Color(hex: AppColors.shared.stopMarkerBusC))
        case .bus: UIColor(Color(hex: AppColors.shared.stopMarkerBus))
        }
        UIColor.white.setFill()
        cg.fillEllipse(in: disc)
        color.setFill()
        let core = disc.insetBy(dx: tier.strokeWidth, dy: tier.strokeWidth)
        cg.fillEllipse(in: core)
        // Un point plus clair au centre du métro
        if tier == .metro {
            UIColor.white.withAlphaComponent(0.35).setFill()
            cg.fillEllipse(in: core.insetBy(dx: core.width * 0.35, dy: core.height * 0.35))
        }
    }

    private static func renderVehicleDot(lineName: String) -> UIImage {
        let s: CGFloat = 14
        let size = CGSize(width: s, height: s)
        let color = uiColor(LineColorHelper.backgroundColor(for: lineName))
        return imageRenderer(size: size).image { ctx in
            let cg = ctx.cgContext
            color.setFill()
            cg.fillEllipse(in: CGRect(origin: .zero, size: size))
            // Bordure fine pour visibilité sur fond clair
            cg.setStrokeColor(UIColor.black.withAlphaComponent(0.18).cgColor)
            cg.setLineWidth(0.5)
            cg.strokeEllipse(in: CGRect(origin: .zero, size: size).insetBy(dx: 0.25, dy: 0.25))
        }
    }


    // MARK: - Helpers

    private static func imageRenderer(size: CGSize) -> UIGraphicsImageRenderer {
        let fmt = UIGraphicsImageRendererFormat.preferred()
        fmt.opaque = false
        fmt.scale = UIScreen.main.scale
        return UIGraphicsImageRenderer(size: size, format: fmt)
    }

    private static func uiColor(_ color: Color) -> UIColor {
        UIColor(color)
    }

}
