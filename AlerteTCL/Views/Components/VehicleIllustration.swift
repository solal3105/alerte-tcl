import SwiftUI
import Shared

/// Le dessin d'un véhicule, de trois quarts : celui qui roule vraiment à Lyon (`VehicleModel`), fenêtres
/// allumées dans le thème sombre. Décoratif : le texte à côté dit la même chose (parité Android
/// VehicleIllustration). L'ombre et les perches débordent de la place réservée : la carte qui l'accueille
/// ne doit pas les rogner.
struct VehicleIllustration: View {
    let model: VehicleModel
    let place: VehicleDrawing.Place
    /// Sa ligne est perturbée et il en a l'air embêté. Dessiné pour la page d'une ligne seulement.
    var isWorried = false

    var body: some View {
        let scale = CGFloat(place.scale(model: model))
        let version = isWorried ? "-embete" : place.isLarge ? "-grand" : ""
        Color.clear
            .frame(width: CGFloat(place.width), height: CGFloat(place.height(model: model)))
            .overlay(alignment: .bottom) {
                Image("Vehicules/\(model.key)\(version)")
                    .resizable()
                    .interpolation(.high)
                    .frame(width: VehicleDrawing.shared.WIDTH * scale, height: VehicleDrawing.shared.HEIGHT * scale)
                    .offset(y: VehicleDrawing.shared.GROUND * scale)
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
    }
}

/// Le même véhicule de profil, sans ombre : il vient à un arrêt (`ApproachTrack`), l'avant et les roues dans le coin en bas à droite.
struct VehicleProfile: View {
    let model: VehicleModel

    var body: some View {
        Image("Vehicules/\(model.key)-profil")
            .resizable()
            .interpolation(.high)
            .scaledToFit()
            .frame(width: ApproachTrack.companion.VEHICLE_WIDTH, height: ApproachTrack.companion.VEHICLE_HEIGHT, alignment: .bottomTrailing)
            .accessibilityHidden(true)
    }
}
