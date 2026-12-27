import Shared
import SwiftUI

// Une ligne et ses arrêts, dessinés partout de la même façon : sous le véhicule d'une fiche, devant celui qui vient à un arrêt, dans les
// listes d'arrêts. Mesures : module partagé (VehicleTracks.kt). Parité Android : LineTrack.kt.

extension GraphicsContext {
    /// Un arrêt : un anneau de `size` points, son trait de `border`. La ligne s'arrête à son bord : on voit le fond au milieu.
    func drawTrackStop(at center: CGPoint, size: CGFloat, border: CGFloat, color: Color, opacity: Double = 1) {
        let disc = CGRect(x: center.x - size / 2, y: center.y - size / 2, width: size, height: size)
        var eraser = self
        eraser.blendMode = .destinationOut
        eraser.fill(Path(ellipseIn: disc), with: .color(.black))
        stroke(Path(ellipseIn: disc.insetBy(dx: border / 2, dy: border / 2)), with: .color(color.opacity(opacity)), lineWidth: border)
    }
}

extension Path {
    /// Un bout de ligne, tout droit.
    static func rail(from start: CGPoint, to end: CGPoint) -> Path {
        Path { path in
            path.move(to: start)
            path.addLine(to: end)
        }
    }
}

/// La ligne dans une rangée d'une liste d'arrêts : elle vient de la rangée d'avant (`comesFrom`) et va vers la suivante (`goesOn`). Sans
/// `stop`, elle est en pointillés : des arrêts y sont repliés.
struct ListedStop: View {
    let stop: TrackStop?
    let color: Color
    let comesFrom: Bool
    let goesOn: Bool

    var body: some View {
        Canvas { context, size in
            let center = CGPoint(x: size.width / 2, y: size.height / 2)
            let rail = Path.rail(
                from: CGPoint(x: center.x, y: comesFrom ? 0 : center.y),
                to: CGPoint(x: center.x, y: goesOn ? size.height : center.y)
            )
            let thickness = CGFloat(TrackStop.companion.LIST_RAIL)
            context.stroke(rail, with: .color(color), style: StrokeStyle(lineWidth: thickness, dash: stop == nil ? [thickness] : []))
            if let stop { context.drawTrackStop(at: center, size: stop.size, border: stop.border, color: color) }
        }
        .frame(width: TrackStop.companion.LIST_WIDTH)
        .frame(minHeight: TrackStop.companion.LIST_ROW)
        .accessibilityHidden(true)
    }
}

extension View {
    /// Une rangée d'une liste d'arrêts : la ligne (`ListedStop`) y prend toute la hauteur, celle du texte s'il est très grand.
    func listedStop() -> some View {
        fixedSize(horizontal: false, vertical: true)
            .contentShape(Rectangle())
    }
}
