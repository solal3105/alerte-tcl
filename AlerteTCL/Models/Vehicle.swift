import Foundation
import CoreLocation
import SwiftUI
import Shared

struct Vehicle: Identifiable, Hashable {
    let id: String
    let latitude: Double
    let longitude: Double
    /// Vers où il va, en degrés depuis le nord ; 0 si on ne le sait pas.
    let bearing: Double
    let lineRef: String
    let lineName: String
    let vehicleType: VehicleType
    /// Le terminus de sa course ; nul tant qu'il est inconnu (`StopFinder`).
    let destination: String?
    /// Sens SIRI normalisé : "A" aller, "R" retour, "" inconnu (cf. DirectionMatching).
    let direction: String
    let delay: Int
    let recordedAt: Date?
    let knownStop: StopInfo?
    
    var coordinate: CLLocationCoordinate2D {
        CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
    }
    
    /// Numéro de parc extrait du VehicleRef SIRI (ex. "ActIV:Vehicle:Bus:1512:LOC" → "1512").
    var fleetNumber: String? {
        let parts = id.split(separator: ":")
        guard parts.count > 3 else { return nil }
        return String(parts[3])
    }

    /// Délai (module partagé) sans nouvelle position au-delà duquel un véhicule disparaît de la carte.
    private static let hideAfterSeconds = TimeInterval(Shared.Vehicle.companion.HIDE_AFTER_SECONDS)

    /// Faux quand TCL n'a rien envoyé depuis trop longtemps : il quitte la carte, et sa fiche, si elle est ouverte, le dit.
    var isShownOnMap: Bool { recordedAt.map { Date().timeIntervalSince($0) < Self.hideAfterSeconds } ?? true }

    /// Version Kotlin du véhicule, pour les règles partagées (« où est mon bus », filtre au clic).
    var shared: Shared.Vehicle {
        Shared.Vehicle(
            id: id, latitude: latitude, longitude: longitude, bearing: bearing, lineRef: lineRef, lineName: lineName,
            vehicleType: vehicleType.shared, destination: destination, direction: direction, delay: Int32(delay),
            recordedAtEpoch: recordedAt.map { KotlinLong(value: Int64($0.timeIntervalSince1970)) },
            knownStop: knownStop
        )
    }
}

enum VehicleType: String, CaseIterable {
    case tram = "Tramway"
    case bus = "Bus"
    case trolley = "Trolleybus"
    case funicular = "Funiculaire"
    case metro = "Métro"
    case navigone = "Navigone"
    
    var icon: String {
        switch self {
        case .tram: return "tram"
        case .bus: return "bus.fill"
        case .trolley: return "bus.doubledecker.fill"
        case .funicular: return "cablecar.fill"
        case .metro: return "tram.fill"
        case .navigone: return "ferry.fill"
        }
    }
    
    var sortOrder: Int {
        switch self {
        case .metro: return 0
        case .funicular: return 1
        case .tram: return 2
        case .trolley: return 3
        case .bus: return 4
        case .navigone: return 5
        }
    }
}

struct SIRIResponse: Codable {
    let Siri: SIRIRoot
}

struct SIRIRoot: Codable {
    let ServiceDelivery: ServiceDelivery
}

struct ServiceDelivery: Codable {
    let ResponseTimestamp: String?
    let VehicleMonitoringDelivery: [VehicleMonitoringDelivery]?
    /// `true` = réponse tronquée, d'autres véhicules sont disponibles.
    /// Ne devrait pas arriver avec MaximumVehicles=2000 dans le worker.
    let MoreData: Bool?
}

struct VehicleMonitoringDelivery: Codable {
    let ResponseTimestamp: String?
    let VehicleActivity: [VehicleActivity]?
}

struct VehicleActivity: Codable {
    let RecordedAtTime: String?
    let VehicleMonitoringRef: RefValue?
    let MonitoredVehicleJourney: MonitoredVehicleJourney?
}

struct RefValue: Codable {
    let value: String?
}

struct MonitoredVehicleJourney: Codable {
    let LineRef: RefValue?
    let DirectionRef: RefValue?
    let DestinationRef: RefValue?
    let VehicleRef: RefValue?
    let VehicleLocation: VehicleLocation?
    let Bearing: Double?
    let Delay: String?
    let MonitoredCall: MonitoredCall?
}

struct MonitoredCall: Codable {
    let AimedArrivalTime: String?
    let AimedDepartureTime: String?
    let Order: Int?
    let StopPointRef: RefValue?
}

struct VehicleLocation: Codable {
    let Longitude: Double?
    let Latitude: Double?
}
