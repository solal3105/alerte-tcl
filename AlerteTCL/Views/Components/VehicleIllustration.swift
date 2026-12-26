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
        let scale = CGFloat(place.scale)
        let version = isWorried ? "-embete" : place.isLarge ? "-grand" : ""
        Color.clear
            .frame(width: CGFloat(place.width), height: CGFloat(place.height))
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

/// Le même véhicule de profil, sans ombre, sur la mini-ligne des prochains passages.
struct VehicleProfile: View {
    let model: VehicleModel
    let width: CGFloat
    let height: CGFloat

    var body: some View {
        Image("Vehicules/\(model.key)-profil")
            .resizable()
            .interpolation(.high)
            .scaledToFit()
            .frame(width: width, height: height)
            .accessibilityHidden(true)
    }
}
