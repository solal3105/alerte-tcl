import MapKit
import Shared
import SwiftUI

/// Les arrêts de la carte Transport.
@MainActor
final class TransitStopViewModel: ObservableObject {
    /// Ceux de tout le réseau.
    @Published private(set) var mergedStops: [MergedStop] = []
    /// Ceux que montre la carte, et un peu autour ; aucun de loin.
    @Published private(set) var visibleMergedStops: [MergedStop] = []
    /// Les arrêts prêts pour la recherche de « Lignes et horaires » : un par nom et commune.
    @Published private(set) var searchStops: [LinesHub.SearchStop] = []

    /// Où en est la carte : aucune vue ne les observe.
    private var lastZoom: Double = 0
    private var lastRegion: MKCoordinateRegion?

    /// La carte s'est arrêtée là.
    func updateVisibleStops(zoom: Double, region: MKCoordinateRegion) {
        lastZoom = zoom
        lastRegion = region
        // La carte peut le dire pendant que SwiftUI met l'écran à jour : la suite attend qu'il ait fini
        Task { applyVisibleFilter() }
    }

    private func applyVisibleFilter() {
        let visible = lastZoom < MapStyle.shared.ZOOM_STOPS ? [] : mergedStops.visibleIn(region: lastRegion, buffer: .small) { $0.coordinate }
        if visible != visibleMergedStops { visibleMergedStops = visible }
    }

    func loadTransitStops() async {
        do {
            let stops = try await TransitStopService.companion.shared.fetchStops()
            // Ils sont des milliers : hors du fil de l'interface
            (mergedStops, searchStops) = await Task.detached(priority: .userInitiated) {
                (stops.map(MergedStop.init), LinesHub.shared.searchableStops(stops: stops))
            }.value
            applyVisibleFilter()
        } catch {
            AppLogger.debug("⚠️ Arrêts indisponibles : \(error.localizedDescription)")
        }
    }
}
