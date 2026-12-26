import Foundation
import CoreLocation
import SwiftUI
import Shared

// MARK: - Transit Line Model (Metro, Funiculaire, Tramway)

struct TransitLine: Identifiable {
    let id: String
    let name: String
    let coordinates: [CLLocationCoordinate2D]
    let familyTransport: String

    /// Épaisseur et couleur officielle du tracé, règles partagées avec Android.
    var lineWidth: CGFloat { CGFloat(MapStyle.shared.routeWidth(line: name)) }

    var lineColor: Color { LineColorHelper.backgroundColor(for: name) }
}

/// Le fichier de l'application, quand le réseau manque.
extension TransitLine: Decodable {
    private enum CodingKeys: String, CodingKey {
        case id, name, coordinates, familyTransport
    }

    init(from decoder: Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        self.init(
            id: try values.decode(String.self, forKey: .id),
            name: try values.decode(String.self, forKey: .name),
            coordinates: try values.decode([GeoJSONPoint].self, forKey: .coordinates).compactMap(\.coordinate),
            familyTransport: try values.decode(String.self, forKey: .familyTransport)
        )
    }
}

// MARK: - API Response Models

struct TransitLineResponse: Decodable {
    let features: [TransitLineFeature]
}

struct TransitLineFeature: Decodable {
    let id: String
    let geometry: TransitLineGeometry
    let properties: TransitLineProperties
}

struct TransitLineGeometry: Decodable {
    let coordinates: [[GeoJSONPoint]]
}

struct TransitLineProperties: Decodable {
    let ligne: String?
    let famille_transport: String?
}

// L'extension Color(hex:) vit dans Utilities/ColorHex.swift (partagée avec le widget).
