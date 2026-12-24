import Shared
import SwiftUI

/// Le véhicule d'une fiche : son dessin d'abord puis, dès qu'il est prêt, le même en 3D exactement à sa place. Il salue,
/// tourne sous le doigt et réagit quand on le touche ; sa girouette porte la ligne et la destination. La vue prend toute
/// la largeur et dépasse vers le haut, pour qu'il puisse sauter. Décoratif : le texte de la fiche dit la même chose
/// (parité Android LiveVehicleView).
struct LiveVehicleView: View {
    private let model: VehicleModel
    @StateObject private var canvas: VehicleCanvasState<SheetVehicle>

    init(model: VehicleModel, line: String, destination: String?) {
        self.model = model
        let isStill = UIAccessibility.isReduceMotionEnabled
        _canvas = StateObject(wrappedValue: VehicleCanvasState(model: model) {
            SheetVehicle(model: $0, line: line, destination: destination, isStill: isStill)
        })
    }

    var body: some View {
        let place = VehicleDrawing.Place.sheet
        let scale = CGFloat(place.scale)
        let ground = CGFloat(VehicleDrawing.shared.GROUND) * scale
        VehicleIllustration(model: model, place: place)
            .opacity(canvas.isShown ? 0 : 1)
            .frame(maxWidth: .infinity)
            .overlay(alignment: .bottom) {
                VehicleCanvas(state: canvas, touchableHeight: ground + CGFloat(place.height)) { step, speed in
                    canvas.act { vehicle in
                        vehicle.drag(share: step)
                        if let speed { vehicle.letGo(speed: speed) }
                    }
                }
                .frame(height: VehicleDrawing.shared.LIVE_HEIGHT * scale)
                .offset(y: ground)
                .accessibilityHidden(true)
            }
    }
}
