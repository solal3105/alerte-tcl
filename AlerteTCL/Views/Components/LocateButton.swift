import SwiftUI
import CoreLocation
import Shared

/// Le bouton « Ma position » d'une carte : `show` reçoit notre position, demandée au besoin. Quand le téléphone ne la demande plus, ou que
/// sa localisation est coupée, le bouton le dit et mène aux réglages : un bouton qui ne fait rien a l'air cassé.
struct LocateButton: View {
    let show: (CLLocationCoordinate2D) -> Void
    @Environment(\.openURL) private var openURL
    @State private var refusal: LocationRefusal?

    var body: some View {
        MapGlassButton(name: "Ma position", systemImage: "location.fill") {
            guard !LocationService.shared.locate(show) else { return }
            Task { refusal = await LocationService.shared.refusal() }
        }
        .alert(
            LocationRefusal.companion.TITLE,
            isPresented: Binding(get: { refusal != nil }, set: { if !$0 { refusal = nil } }),
            presenting: refusal
        ) { _ in
            Button(LocationRefusal.companion.SETTINGS) {
                if let settings = URL(string: UIApplication.openSettingsURLString) { openURL(settings) }
            }
            Button(LocationRefusal.companion.LATER, role: .cancel) {}
        } message: {
            Text($0.body)
        }
    }
}
