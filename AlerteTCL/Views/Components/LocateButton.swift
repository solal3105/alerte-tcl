import SwiftUI
import CoreLocation
import Shared

/// Le bouton « Ma position » d'une carte : `show` reçoit notre position, demandée au besoin. Si on l'a refusée à l'application, iOS ne la
/// demande plus : le bouton le dit et mène au réglage, un bouton qui ne fait rien a l'air cassé.
struct LocateButton: View {
    let show: (CLLocationCoordinate2D) -> Void
    @Environment(\.openURL) private var openURL
    @State private var isRefused = false

    var body: some View {
        MapGlassButton(name: "Ma position", systemImage: "location.fill") {
            isRefused = !LocationService.shared.locate(show)
        }
        .alert(LocationRefusal.companion.TITLE, isPresented: $isRefused) {
            Button(LocationRefusal.companion.SETTINGS) {
                if let settings = URL(string: UIApplication.openSettingsURLString) { openURL(settings) }
            }
            Button(LocationRefusal.companion.LATER, role: .cancel) {}
        } message: {
            Text(LocationRefusal.app.body)
        }
    }
}
