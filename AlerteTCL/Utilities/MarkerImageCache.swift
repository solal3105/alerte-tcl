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
        cachedImage("\(type.rawValue)|\(lineName)", in: vehicleBodyCache) { renderVehicleBody(lineName: lineName, symbol: type.icon) }
    }

    /// Numéro de ligne dans une capsule à la couleur de la ligne, affiché sous le disque. Hauteur fixe 14 pt.
    static func vehicleLabel(lineName: String) -> UIImage {
        cachedImage(lineName, in: vehicleLabelCache) { renderVehicleLabel(lineName: lineName) }
    }

    /// Triangle directionnel (pointe en haut, à rotater via `CALayer.transform`).
    static func vehicleBearingArrow(lineName: String) -> UIImage {
        cachedImage(lineName, in: bearingArrowCache) { renderBearingArrow(color: uiColor(LineColorHelper.headingColor(for: lineName))) }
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

    private static func stopImage(_ key: String, traits: UITraitCollection, render: () -> UIImage) -> UIImage {
        themedImage(key, in: stopCache, traits: traits, render: render)
    }

    /// L'image d'un lieu (`PlaceImages.swift`) dans le thème courant.
    static func placeImage(_ key: String, render: () -> UIImage) -> UIImage {
        themedImage(key, in: placeCache, traits: .current, render: render)
    }

    /// L'image gardée sous cette clé, ou celle que `render` dessine dans le thème de `traits`.
    private static func themedImage(_ key: String, in cache: NSCache<NSString, UIImage>, traits: UITraitCollection, render: () -> UIImage) -> UIImage {
        cachedImage("\(key) \(traits.userInterfaceStyle.rawValue)", in: cache) {
            var image = UIImage()
            traits.performAsCurrent { image = render() }
            return image
        }
    }

    /// L'image gardée sous cette clé, ou celle que `render` dessine.
    private static func cachedImage(_ key: String, in cache: NSCache<NSString, UIImage>, render: () -> UIImage) -> UIImage {
        let key = key as NSString
        if let cached = cache.object(forKey: key) { return cached }
        let image = render()
        cache.setObject(image, forKey: key)
        return image
    }

    /// Petit disque plat (dezoom) : cercle de couleur sans icône ni flèche.
    /// Taille fixe 14×14 pt. Clé = nom de ligne (la couleur dépend uniquement de la ligne).
    static func vehicleDot(lineName: String) -> UIImage {
        cachedImage(lineName, in: vehicleDotCache) { renderVehicleDot(lineName: lineName) }
    }

    /// Pointe de flèche 8 pt (pointe vers le haut = nord), posée au centre du disque dezoom et tournée selon le cap.
    /// Une image par couleur : la même pour presque toutes les lignes.
    static func vehicleDotHeading(lineName: String) -> UIImage {
        let color = LineColorHelper.dotHeadingColor(for: lineName)
        return cachedImage("\(color)", in: vehicleDotHeadingCache) { renderVehicleDotHeading(color: uiColor(color)) }
    }

    /// Vide toutes les images : à appeler quand la palette des couleurs de lignes change.
    static func clearAll() {
        vehicleBodyCache.removeAllObjects()
        vehicleLabelCache.removeAllObjects()
        bearingArrowCache.removeAllObjects()
        vehicleDotCache.removeAllObjects()
        stopCache.removeAllObjects()
    }

    // MARK: - Caches (type-safe, purgés automatiquement en cas de pression mémoire)

    /// Une image par ligne, et le réseau en compte près de 700 avec les scolaires : une réserve plus petite les redessinerait sans cesse.
    private static let lines = 1024
    private static let vehicleBodyCache: NSCache<NSString, UIImage>     = makeCache(name: "marker.vehicleBody", limit: lines)
    private static let vehicleLabelCache: NSCache<NSString, UIImage>    = makeCache(name: "marker.vehicleLabel", limit: lines)
    private static let bearingArrowCache: NSCache<NSString, UIImage>     = makeCache(name: "marker.arrow",       limit: lines)
    private static let vehicleDotCache:   NSCache<NSString, UIImage>      = makeCache(name: "marker.dot",         limit: lines)
    private static let vehicleDotHeadingCache: NSCache<NSString, UIImage> = makeCache(name: "marker.dotHeading",  limit: 16)
    private static let stopCache: NSCache<NSString, UIImage>             = makeCache(name: "marker.stop",        limit: 512)
    // Les fourchettes prévues multiplient les textes : de quoi garder toutes celles d'un glissement du curseur.
    private static let placeCache: NSCache<NSString, UIImage>            = makeCache(name: "marker.place",       limit: 1024)

    private static func makeCache<K, V>(name: String, limit: Int) -> NSCache<K, V> {
        let cache = NSCache<K, V>()
        cache.name = name
        cache.countLimit = limit
        return cache
    }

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

    private static func renderVehicleDotHeading(color: UIColor) -> UIImage {
        let s: CGFloat = 8
        return imageRenderer(size: CGSize(width: s, height: s)).image { ctx in
            let cg = ctx.cgContext
            cg.move(to: CGPoint(x: s / 2, y: 0))
            cg.addLine(to: CGPoint(x: s, y: s))
            cg.addLine(to: CGPoint(x: s / 2, y: s * 0.7))
            cg.addLine(to: CGPoint(x: 0, y: s))
            cg.closePath()
            color.setFill()
            cg.fillPath()
        }
    }

    // MARK: - Helpers

    static func imageRenderer(size: CGSize) -> UIGraphicsImageRenderer {
        let fmt = UIGraphicsImageRendererFormat.preferred()
        fmt.opaque = false
        fmt.scale = UIScreen.main.scale
        return UIGraphicsImageRenderer(size: size, format: fmt)
    }

    static func uiColor(_ color: Color) -> UIColor {
        UIColor(color)
    }
}
