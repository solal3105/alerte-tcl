import SwiftUI
import CoreLocation

/// Cadre une carte sur la première position connue, si elle est autorisée : elle n'est demandée que par l'accueil et le bouton de
/// recentrage. Seul ce modificateur observe la position : marcher ne redessine pas la carte.
private struct InitialLocationModifier: ViewModifier {
    @ObservedObject private var locationService = LocationService.shared
    @Binding var isDone: Bool
    /// Cadre la carte sur ce lieu ; sans glisser si la position était connue dès l'ouverture.
    let show: (_ place: CLLocationCoordinate2D, _ isAnimated: Bool) -> Void

    func body(content: Content) -> some View {
        content
            .onAppear {
                locationService.startUpdatingLocation()
                showFirstLocation(isAnimated: false)
            }
            .onChange(of: locationService.currentLocation) { _, _ in showFirstLocation(isAnimated: true) }
    }

    private func showFirstLocation(isAnimated: Bool) {
        guard !isDone, let location = locationService.currentLocation else { return }
        isDone = true
        show(location.coordinate, isAnimated)
    }
}

extension View {
    /// Cadre une carte sur la première position connue.
    func withInitialLocation(
        hasSetInitialLocation: Binding<Bool>,
        show: @escaping (_ place: CLLocationCoordinate2D, _ isAnimated: Bool) -> Void
    ) -> some View {
        modifier(InitialLocationModifier(isDone: hasSetInitialLocation, show: show))
    }

    /// Cadre une carte de lieux (`PlacesMap`) sur la première position connue.
    func withInitialLocation(move: Binding<MapMove>, hasSetInitialLocation: Binding<Bool>) -> some View {
        withInitialLocation(hasSetInitialLocation: hasSetInitialLocation) { place, isAnimated in
            move.wrappedValue = .to(place, span: 0.01, isAnimated: isAnimated)
        }
    }
}
