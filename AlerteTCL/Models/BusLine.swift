import Foundation
import CoreLocation
import SwiftUI
import Shared

// MARK: - Bus Line Model

struct BusLine: Identifiable {
    let id: String
    let name: String
    let coordinates: [CLLocationCoordinate2D]

    /// Épaisseur et couleur officielle du tracé, règles partagées avec Android.
    var lineWidth: CGFloat { CGFloat(MapStyle.shared.routeWidth(line: name)) }

    var lineColor: Color { LineColorHelper.backgroundColor(for: name) }
}

// MARK: - API Response Models

struct BusLineResponse: Decodable {
    let features: [BusLineFeature]
    let numberMatched: Int?
}

struct BusLineFeature: Decodable {
    let id: String
    let geometry: BusLineGeometry
    let properties: BusLineProperties
}

struct BusLineGeometry: Decodable {
    let coordinates: [[GeoJSONPoint]]
}

struct BusLineProperties: Decodable {
    let ligne: String?
}
