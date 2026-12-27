import SwiftUI
import CoreLocation
import Shared

/// Ouvre une carte sur notre position, si elle est autorisée : elle n'est demandée que par l'accueil et le bouton de recentrage. La
/// carte y est d'un coup, là où le téléphone nous savait en dernier, puis glisse jusqu'à nous si nous sommes ailleurs (`MapOpening`),
/// tant qu'on ne l'a pas emmenée autre part. Seul ce modificateur observe la position : marcher ne redessine pas la carte.
private struct OpeningOnUser: ViewModifier {
    @ObservedObject private var locationService = LocationService.shared
    @Binding var move: MapMove
    let glides: Bool
    @State private var opening: MapOpening?

    func body(content: Content) -> some View {
        content
            .onAppear {
                if opening == nil { opening = MapOpening() }
                locationService.startUpdatingLocation()
                open(isAnimated: false)
            }
            .onChange(of: locationService.currentLocation) { _, _ in open(isAnimated: glides) }
    }

    private func open(isAnimated: Bool) {
        guard move.isOpening, let location = locationService.currentLocation, let opening,
              opening.goesTo(place: location.coordinate.latLng, ageSeconds: -location.timestamp.timeIntervalSinceNow) else { return }
        move = .opening(on: location.coordinate, isAnimated: isAnimated)
    }
}

extension View {
    /// Ouvre la carte que déplace `move` sur notre position.
    /// - Parameter glides: faux tant que la carte est cachée ; elle y va alors toujours d'un coup.
    func opensOnUser(move: Binding<MapMove>, glides: Bool = true) -> some View {
        modifier(OpeningOnUser(move: move, glides: glides))
    }
}
