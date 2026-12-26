import SwiftUI
import CoreLocation

/// Le positionnement initial d'une carte de lieux (`PlacesMap`) sur la localisation de l'utilisateur.
struct InitialLocationModifier: ViewModifier {
    @ObservedObject private var locationService = LocationService.shared
    @Binding var move: MapMove
    @Binding var hasSetInitialLocation: Bool
    
    func body(content: Content) -> some View {
        content
            .onAppear {
                locationService.requestPermission()
                locationService.startUpdatingLocation()
                
                if !hasSetInitialLocation, let userLocation = locationService.currentLocation {
                    move = .to(userLocation.coordinate, span: 0.01, isAnimated: false)
                    hasSetInitialLocation = true
                }
            }
            .onChange(of: locationService.currentLocation) { oldValue, newValue in
                if !hasSetInitialLocation, let newLocation = newValue {
                    move = .to(newLocation.coordinate, span: 0.01)
                    hasSetInitialLocation = true
                }
            }
    }
}

extension View {
    /// Gère automatiquement le positionnement initial de la carte sur la localisation de l'utilisateur
    func withInitialLocation(
        move: Binding<MapMove>,
        hasSetInitialLocation: Binding<Bool>
    ) -> some View {
        modifier(InitialLocationModifier(move: move, hasSetInitialLocation: hasSetInitialLocation))
    }
}
