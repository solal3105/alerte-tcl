import SwiftUI
import Combine
import Shared

/// Couleurs de ligne de l'application : délègue au module partagé (palette officielle du GTFS,
/// puis charte historique en secours), pour que iOS et Android calculent exactement les mêmes couleurs.
/// L'extension widget, qui ne lie pas le module Kotlin, a sa propre lecture de la palette
/// (`AlerteTCLWidget/WidgetLineColors.swift`).
struct LineColorHelper {
    /// Couleurs déjà lues, par ligne : les grilles de lignes et les arrêts de la carte redessinent leurs
    /// badges souvent, sans relire la palette du module partagé à chaque fois.
    private static let styles = LineStyles()

    /// Couleur de fond du badge de ligne.
    static func backgroundColor(for ligne: String) -> Color {
        styles.style(of: ligne).background
    }

    /// Couleur du texte du badge de ligne.
    static func textColor(for ligne: String) -> Color {
        styles.style(of: ligne).text
    }

    /// Indique si une bordure est nécessaire (fond clair, proche du blanc).
    static func needsBorder(for ligne: String) -> Bool {
        styles.style(of: ligne).border
    }

    /// Couleur du trait d'une ligne, sur une carte ou un schéma.
    static func strokeColor(for ligne: String) -> Color {
        styles.style(of: ligne).stroke
    }

    /// Couleur de la flèche qui dit, au bord d'un véhicule, où il va.
    static func headingColor(for ligne: String) -> Color {
        styles.style(of: ligne).heading
    }

    /// Couleur de la même flèche, posée de loin sur le point du véhicule.
    static func dotHeadingColor(for ligne: String) -> Color {
        styles.style(of: ligne).dotHeading
    }

    /// Nouvelle palette : les couleurs sont relues au prochain dessin.
    static func forgetColors() {
        styles.removeAll()
    }
}

/// Les couleurs d'une ligne, lues une fois dans la palette. Les marqueurs de la carte peuvent être
/// dessinés hors du fil principal : l'accès est protégé par un verrou.
private final class LineStyles: @unchecked Sendable {
    struct Style {
        let background: Color
        let text: Color
        let border: Bool
        let stroke: Color
        let heading: Color
        let dotHeading: Color
    }

    private let lock = NSLock()
    private var styles: [String: Style] = [:]

    func style(of line: String) -> Style {
        lock.withLock {
            if let known = styles[line] { return known }
            let style = Style(
                background: Color(hex: LineColors.shared.backgroundHex(line: line)),
                text: Color(hex: LineColors.shared.textHex(line: line)),
                border: LineColors.shared.needsBorder(line: line),
                stroke: Color(hex: LineColors.shared.routeStrokeHex(line: line)),
                heading: Color(hex: LineColors.shared.headingHex(line: line)),
                dotHeading: Color(hex: LineColors.shared.dotHeadingHex(line: line))
            )
            styles[line] = style
            return style
        }
    }

    func removeAll() {
        lock.withLock { styles.removeAll() }
    }
}

/// Signale aux vues SwiftUI que la palette officielle a changé : un badge rendu avant son
/// chargement (démarrage à froid) se redessine avec les bonnes couleurs.
@MainActor
final class LinePaletteObserver: ObservableObject {
    static let shared = LinePaletteObserver()
    @Published private(set) var version = 0
    private init() {}

    func paletteDidChange() { version += 1 }
}
