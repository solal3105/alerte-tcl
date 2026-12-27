import Shared
import SwiftUI
import UIKit

/// Les images des lieux posés sur les cartes Vélo'v et « Autour de moi » (`PlacesMap`), dessinées une fois par aspect et par thème.
/// Le lieu est au milieu de l'image ; sinon, ses bords d'alignement disent où.
extension MarkerImageCache {
    // MARK: - Vélo'v

    /// Marqueur d'une station : carré arrondi à la couleur de disponibilité, le pictogramme du filtre courant et le texte du marqueur
    /// (un nombre, ou une fourchette « 12–25 » qui l'élargit).
    static func velovMarker(label: String, availability: AvailabilityColor, symbol: String) -> UIImage {
        placeImage("station \(label) \(availability.name) \(symbol)") {
            let label = Piece.text(label, .systemFont(ofSize: 10, weight: .heavy))
            // Carré de 30 pt pour un nombre, élargi pour qu'une fourchette garde 5 pt de marge de chaque côté.
            let size = CGSize(width: max(30, ceil(label.size.width) + 13), height: 30)
            return imageRenderer(size: size).image { ctx in
                let cg = ctx.cgContext
                let path = UIBezierPath(roundedRect: CGRect(origin: .zero, size: size).insetBy(dx: 1.5, dy: 1.5), cornerRadius: 9)
                cg.setShadow(offset: CGSize(width: 0, height: 1), blur: 2, color: UIColor.black.withAlphaComponent(0.25).cgColor)
                uiColor(availability.color).setFill()
                path.fill()
                cg.setShadow(offset: .zero, blur: 0, color: nil)
                UIColor.white.withAlphaComponent(0.9).setStroke()
                path.lineWidth = 1.5
                path.stroke()
                let symbol = Piece.symbol(symbol, size: 9)
                symbol.draw(at: CGPoint(x: size.width / 2, y: 4 + symbol.size.height / 2))
                label.draw(at: CGPoint(x: size.width / 2, y: size.height - 3 - label.size.height / 2))
            }
        }
    }

    /// Point d'une station vue de loin.
    static func velovDot(availability: AvailabilityColor) -> UIImage { placeDot(availability) }

    /// Une station retenue pour un trajet : son marqueur cerclé d'accent et, à côté, « Départ » ou « Arrivée ».
    static func velovTripMarker(label: String, availability: AvailabilityColor, symbol: String, caption: String) -> UIImage {
        placeImage("trajet \(label) \(availability.name) \(symbol) \(caption)") {
            let marker = velovMarker(label: label, availability: availability, symbol: symbol)
            let caption = Piece.text(caption, .systemFont(ofSize: 12, weight: .semibold), .label)
            let (ring, gap, margin): (CGFloat, CGFloat, CGFloat) = (3.5, 6, 6)
            let capsule = CGSize(width: ceil(caption.size.width) + 20, height: 26)
            let whole = CGSize(width: marker.size.width + 2 * ring, height: marker.size.height + 2 * ring)
            let size = CGSize(width: whole.width + gap + capsule.width + 2 * margin, height: whole.height + 2 * margin)
            let image = imageRenderer(size: size).image { ctx in
                marker.draw(at: CGPoint(x: margin + ring, y: margin + ring))
                let edge = CGRect(origin: CGPoint(x: margin, y: margin), size: whole)
                strokePath(UIBezierPath(roundedRect: edge.insetBy(dx: 1.5, dy: 1.5), cornerRadius: 11), .appAccent, width: 3)
                let place = CGRect(x: edge.maxX + gap, y: edge.midY - capsule.height / 2, width: capsule.width, height: capsule.height)
                let path = UIBezierPath(roundedRect: place, cornerRadius: capsule.height / 2)
                ctx.cgContext.setShadow(offset: CGSize(width: 0, height: 1), blur: 5, color: UIColor.black.withAlphaComponent(0.15).cgColor)
                uiColor(.appMapChrome).setFill()
                path.fill()
                ctx.cgContext.setShadow(offset: .zero, blur: 0, color: nil)
                strokePath(UIBezierPath(roundedRect: place.insetBy(dx: 0.5, dy: 0.5), cornerRadius: capsule.height / 2), .appNeutralBorder, width: 1)
                caption.draw(at: CGPoint(x: place.midX, y: place.midY))
            }
            return image.withAlignmentRectInsets(UIEdgeInsets(top: 0, left: 0, bottom: 0, right: gap + capsule.width))
        }
    }

    /// Le lieu d'où part un trajet.
    static var velovTripStart: UIImage {
        placeImage("départ") { disc(14, .appAccent, edge: 2.5) }
    }

    /// Autour de la station dont la fiche est ouverte.
    static var velovSelection: UIImage {
        placeImage("choix") { disc(68, .appAccent.opacity(0.22)) }
    }

    // MARK: - Stationnement

    /// Un parking à vélos ou à deux-roues ; dans les rues, ses places au-dessus.
    static func parkingDot(_ availability: AvailabilityColor, capacity: Int?) -> UIImage {
        guard let capacity else { return placeDot(availability) }
        return placeImage("places \(capacity) \(availability.name)") {
            let dot = placeDot(availability)
            let label = Piece.text("\(capacity) places", .rounded(10, .bold))
            let capsule = CGSize(width: ceil(label.size.width) + 12, height: ceil(label.size.height) + 6)
            let size = CGSize(width: max(capsule.width, dot.size.width) + 8, height: dot.size.height + 2 * capsule.height)
            return imageRenderer(size: size).image { ctx in
                dot.draw(at: CGPoint(x: (size.width - dot.size.width) / 2, y: (size.height - dot.size.height) / 2))
                let place = CGRect(x: (size.width - capsule.width) / 2, y: size.height / 2 - 20 - capsule.height / 2, width: capsule.width, height: capsule.height)
                ctx.cgContext.setShadow(offset: CGSize(width: 0, height: 1), blur: 4, color: UIColor.black.withAlphaComponent(0.2).cgColor)
                uiColor(availability.color).setFill()
                UIBezierPath(roundedRect: place, cornerRadius: capsule.height / 2).fill()
                ctx.cgContext.setShadow(offset: .zero, blur: 0, color: nil)
                label.draw(at: CGPoint(x: place.midX, y: place.midY))
            }
        }
    }

    /// Un parking de voitures ou un parc relais : ses places libres et, pour un parking, s'il est ouvert.
    static func parkingDisc(_ parking: Parking) -> UIImage {
        let state = parking.isParcRelais ? "P+R \(parking.hasRealtimeData)" : "\(parking.etat == .ouvert)"
        return placeImage("parking \(parking.availability.name) \(parking.placesDisponibles) \(state)") {
            disc(44, parking.availability.color, glow: 6, drop: 3) { center in
                let count = Piece.text("\(parking.placesDisponibles)", .rounded(10, .bold))
                guard parking.isParcRelais else {
                    draw([.symbol(parking.parkingType.icon, size: 14), count], around: center)
                    let badge = CGPoint(x: center.x + 16, y: center.y - 16)
                    drawDisc(12, parking.etat == .ouvert ? .appSuccess : .appError, edge: 2, at: badge)
                    return
                }
                let title = Piece.text("P+R", .systemFont(ofSize: 9, weight: .black), .white.withAlphaComponent(0.9))
                draw([title, parking.hasRealtimeData ? count : .symbol("car.fill", size: 10, opacity: 0.75)], around: center)
            }
        }
    }

    // MARK: - Chantiers

    /// Un chantier, posé au-dessus de l'endroit : ce qu'on y fait, à la couleur de son avancement, et s'il gêne beaucoup.
    static func worksDisc(_ works: Travaux) -> UIImage {
        placeImage("chantier \(works.type.icon) \(works.progressToken) \(works.importance.rawValue)") {
            let image = disc(32, works.progressColor, glow: 4, drop: 2) { center in
                Piece.symbol(works.type.icon, size: 14).draw(at: center)
                let badge = CGPoint(x: center.x + 12, y: center.y - 12)
                switch works.importance {
                case .tresPerturbant:
                    drawDisc(14, .appError, edge: 2, at: badge)
                    Piece.text("!", .systemFont(ofSize: 10, weight: .black)).draw(at: badge)
                case .perturbant:
                    drawDisc(12, .appWarning, edge: 2, at: badge)
                case .peuPerturbant, .inconnu:
                    break
                }
            }
            let margin = (image.size.height - 32) / 2
            return image.withAlignmentRectInsets(UIEdgeInsets(top: margin + 32, left: 0, bottom: margin, right: 0))
        }
    }

    // MARK: - Regroupements

    /// Plusieurs lieux trop proches pour se montrer un par un : leur nombre et, dessous, ce qu'on y trouve en tout.
    static func cluster(count: Int, tint: AvailabilityColor, total: String? = nil) -> UIImage {
        placeImage("groupe \(count) \(tint.name) \(total ?? "")") {
            let side = 44 + min(CGFloat(count) * 2, 16)
            return disc(side, tint.color, glow: 4, drop: 2, margin: 24) { center in
                drawDisc(side - 8, .white.opacity(0.15), at: center)
                Piece.text("\(count)", .rounded(side * 0.4, .black)).draw(at: center)
                guard let total else { return }
                let label = Piece.text(total, .rounded(10, .bold))
                let place = CGPoint(x: center.x, y: center.y + side / 2 + 4)
                let size = CGSize(width: ceil(label.size.width) + 10, height: ceil(label.size.height) + 4)
                let capsule = UIBezierPath(
                    roundedRect: CGRect(x: place.x - size.width / 2, y: place.y - size.height / 2, width: size.width, height: size.height), cornerRadius: size.height / 2
                )
                uiColor(tint.color.opacity(0.9)).setFill()
                capsule.fill()
                strokePath(capsule, .white, width: 1.5)
                label.draw(at: place)
            }
        }
    }

    // MARK: - Dessin

    /// Un lieu vu de loin, à la couleur de ce qui y est libre.
    private static func placeDot(_ availability: AvailabilityColor) -> UIImage {
        placeImage("point \(availability.name)") { disc(16, availability.color, edge: 2, glow: 1.5, drop: 1) }
    }

    /// Un disque de `side` points au milieu de l'image, son ombre de sa couleur, et ce que `details` ajoute autour de son centre.
    private static func disc(
        _ side: CGFloat, _ color: Color, edge: CGFloat = 0, glow: CGFloat = 0, drop: CGFloat = 0, margin: CGFloat = 8, details: (CGPoint) -> Void = { _ in }
    ) -> UIImage {
        let margin = max(margin, 2 * glow + drop)
        let whole = side + 2 * margin
        return imageRenderer(size: CGSize(width: whole, height: whole)).image { ctx in
            let center = CGPoint(x: whole / 2, y: whole / 2)
            if glow > 0 {
                ctx.cgContext.setShadow(offset: CGSize(width: 0, height: drop), blur: 2 * glow, color: uiColor(color).withAlphaComponent(0.45).cgColor)
            }
            drawDisc(side, color, at: center)
            ctx.cgContext.setShadow(offset: .zero, blur: 0, color: nil)
            if edge > 0 { drawDisc(side, .clear, edge: edge, at: center) }
            details(center)
        }
    }

    private static func drawDisc(_ side: CGFloat, _ color: Color, edge: CGFloat = 0, at center: CGPoint) {
        let path = UIBezierPath(ovalIn: CGRect(x: center.x - side / 2, y: center.y - side / 2, width: side, height: side))
        uiColor(color).setFill()
        path.fill()
        if edge > 0 { strokePath(path, .white, width: edge) }
    }

    private static func strokePath(_ path: UIBezierPath, _ color: Color, width: CGFloat) {
        uiColor(color).setStroke()
        path.lineWidth = width
        path.stroke()
    }

    /// Ces éléments l'un sous l'autre, centrés sur `center`.
    private static func draw(_ pieces: [Piece], around center: CGPoint) {
        var top = center.y - pieces.reduce(0) { $0 + $1.size.height } / 2
        for piece in pieces {
            piece.draw(at: CGPoint(x: center.x, y: top + piece.size.height / 2))
            top += piece.size.height
        }
    }

    /// Un texte ou un pictogramme.
    private struct Piece {
        let size: CGSize
        private let paint: (CGRect) -> Void

        static func text(_ string: String, _ font: UIFont, _ color: UIColor = .white) -> Piece {
            let text = NSAttributedString(string: string, attributes: [.font: font, .foregroundColor: color])
            return Piece(size: text.size()) { text.draw(at: $0.origin) }
        }

        static func symbol(_ name: String, size: CGFloat, opacity: CGFloat = 1) -> Piece {
            let configuration = UIImage.SymbolConfiguration(pointSize: size, weight: .bold)
            let image = UIImage(systemName: name, withConfiguration: configuration)?
                .withTintColor(.white.withAlphaComponent(opacity), renderingMode: .alwaysOriginal)
            return Piece(size: image?.size ?? .zero) { image?.draw(in: $0) }
        }

        func draw(at center: CGPoint) {
            paint(CGRect(x: center.x - size.width / 2, y: center.y - size.height / 2, width: size.width, height: size.height))
        }
    }
}

private extension UIFont {
    static func rounded(_ size: CGFloat, _ weight: Weight) -> UIFont {
        let font = systemFont(ofSize: size, weight: weight)
        return font.fontDescriptor.withDesign(.rounded).map { UIFont(descriptor: $0, size: size) } ?? font
    }
}
