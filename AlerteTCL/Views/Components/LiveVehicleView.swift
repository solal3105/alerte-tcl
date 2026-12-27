import Shared
import SwiftUI

/// Le véhicule d'une fiche : son dessin d'abord puis, dès qu'il est prêt, le même en 3D exactement à sa place. Il salue,
/// tourne sous le doigt et réagit quand on le touche ; sa girouette porte la ligne et la destination. Décoratif : le texte
/// de la fiche dit la même chose (parité Android LiveVehicleView).
struct LiveVehicleView: View {
    private let model: VehicleModel
    @StateObject private var canvas: VehicleCanvasState

    init(model: VehicleModel, line: String, destination: String?) {
        self.model = model
        let isStill = UIAccessibility.isReduceMotionEnabled
        _canvas = StateObject(wrappedValue: VehicleCanvasState(model: model) {
            LiveVehicle(model: $0, line: line, destination: destination, isStill: isStill)
        })
    }

    var body: some View {
        let place = VehicleDrawing.Place.sheet
        let scale = CGFloat(place.scale(model: model)), height = CGFloat(place.height(model: model))
        let ground = CGFloat(VehicleDrawing.shared.GROUND) * scale
        Color.clear
            .frame(height: height)
            .overlay(alignment: .bottom) {
                VehicleIllustration(model: model, place: place)
                    .opacity(canvas.isShown ? 0 : 1)
            }
            .overlay(alignment: .bottom) {
                // La toile prend toute la largeur et dépasse vers le haut, pour qu'il puisse sauter
                VehicleCanvas(state: canvas, touchableHeight: ground + height)
                    .frame(height: CGFloat(VehicleDrawing.shared.LIVE_HEIGHT) * scale)
                    .offset(y: ground)
                    .accessibilityHidden(true)
            }
    }
}
