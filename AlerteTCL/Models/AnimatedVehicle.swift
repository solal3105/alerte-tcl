import Foundation
import CoreLocation
import Shared
import UIKit

/// Données d'interpolation pour un véhicule sur la carte.
/// Aucune ressource lourde (pas de CADisplayLink, pas de Timer).
/// L'interpolation est calculée à la demande via `place(at:)`, appelée par la carte à chaque top de l'horloge
/// d'animation partagée (~10 par seconde).
@MainActor
final class AnimatedVehicle: Identifiable {
    let id: String

    private var sourceCoordinate: CLLocationCoordinate2D
    private var targetCoordinate: CLLocationCoordinate2D
    private var sourceBearing: Double
    private var targetBearing: Double
    private var startTime: CFTimeInterval = 0
    private var duration: TimeInterval = 5.0
    /// Son trajet par les rues, quand la carte les montre ; sinon il glisse tout droit.
    private var ride: StreetRide?

    /// Dernier objet Vehicle reçu de l'API (permet de réinjecter les véhicules en période de grâce).
    private(set) var lastVehicle: Vehicle

    var lastSeenAt: Date = Date()
    var isActive: Bool = true

    /// Suppression après ~2 cycles sans données (API publie toutes les ~15 s, on poll toutes les 15 s).
    /// 25 s = 1 cycle manqué sans qu'un fantôme reste trop longtemps à l'écran.
    static let gracePeriod: TimeInterval = 25.0

    var shouldBeRemoved: Bool {
        !isActive && Date().timeIntervalSince(lastSeenAt) > Self.gracePeriod
    }

    // MARK: - Init

    init(vehicle: Vehicle) {
        self.id = vehicle.id
        self.lastVehicle = vehicle
        self.sourceCoordinate = vehicle.coordinate
        self.targetCoordinate = vehicle.coordinate
        self.sourceBearing = vehicle.bearing
        self.targetBearing = vehicle.bearing
    }

    // MARK: - Update

    /// Enregistre une nouvelle position cible avec handoff fluide depuis la position interpolée actuelle.
    /// `reduceMotion` doit être lu UNE fois par cycle de fetch par l'appelant (évite N lookups cross-process).
    /// Avec `streets`, le véhicule suit les rues de sa ligne au lieu de glisser tout droit.
    func updateTarget(vehicle: Vehicle, streets: StreetRoutes?, duration: TimeInterval, currentTime: CFTimeInterval, reduceMotion: Bool) {
        guard vehicle.coordinate.latitude != 0,
              vehicle.coordinate.longitude != 0,
              vehicle.coordinate.latitude.isFinite,
              vehicle.coordinate.longitude.isFinite else { return }

        let dist = fastDistance(from: targetCoordinate, to: vehicle.coordinate)

        lastVehicle = vehicle

        // Sous un mètre, c'est le bruit du GPS : il garde sa place, et le cap qu'on lui connaît
        if dist < 1, targetBearing != 0 || vehicle.bearing == 0 { return }

        // Handoff fluide : partir de la position interpolée actuelle. Un saut de plus de 500 m est une téléportation
        // (erreur GPS probable) : le véhicule y est tout de suite, comme avec « Réduire les animations ».
        let isJump = dist > 500 || reduceMotion
        let start = isJump ? (coordinate: vehicle.coordinate, bearing: vehicle.bearing) : place(at: currentTime)
        sourceCoordinate = start.coordinate
        sourceBearing = start.bearing
        targetCoordinate = vehicle.coordinate
        targetBearing = vehicle.bearing
        startTime = currentTime
        self.duration = duration
        ride = isJump ? nil : streets?.ride(from: start.coordinate.latLng, to: vehicle.coordinate.latLng, heading: vehicle.bearing)
    }

    // MARK: - Interpolation (pure computation, aucun side-effect)

    /// Faux s'il était déjà arrivé à l'instant `time` : la carte n'a pas à le déplacer. Vrai sans instant.
    func hasMoved(since time: CFTimeInterval?) -> Bool {
        guard let time else { return true }
        return startTime + max(ride?.duration ?? duration, StreetRide.companion.TURN) > time
    }

    /// Où il est à cet instant, et vers où il va.
    func place(at time: CFTimeInterval) -> (coordinate: CLLocationCoordinate2D, bearing: Double) {
        let elapsed = time - startTime
        var place = ride.map { ride in
            let place = ride.at(elapsed: elapsed)
            return (coordinate: place.position.clCoordinate, bearing: place.bearing)
        } ?? slidingPlace(at: time)
        if elapsed < StreetRide.companion.TURN {
            place.bearing = StreetRide.companion.bearing(from: sourceBearing, to: place.bearing, elapsed: elapsed)
        }
        return place
    }

    // MARK: - Private

    private func slidingPlace(at time: CFTimeInterval) -> (coordinate: CLLocationCoordinate2D, bearing: Double) {
        let t = easedProgress(at: time)
        let coordinate = CLLocationCoordinate2D(
            latitude:  sourceCoordinate.latitude  + (targetCoordinate.latitude  - sourceCoordinate.latitude)  * t,
            longitude: sourceCoordinate.longitude + (targetCoordinate.longitude - sourceCoordinate.longitude) * t
        )
        return (coordinate, targetBearing)
    }

    private func easedProgress(at time: CFTimeInterval) -> Double {
        guard duration > 0, startTime > 0 else { return 1.0 }
        let raw = min(max((time - startTime) / duration, 0), 1)
        // easeOutQuad : décélération douce, parfait pour un handoff continu
        return 1 - (1 - raw) * (1 - raw)
    }

    /// Distance approximative en mètres (Haversine simplifié, précis < 1 km).
    @inline(__always)
    private func fastDistance(from a: CLLocationCoordinate2D, to b: CLLocationCoordinate2D) -> Double {
        let dlat = (b.latitude  - a.latitude)  * 111_320
        let dlon = (b.longitude - a.longitude) * 111_320 * cos(a.latitude * .pi / 180)
        return (dlat * dlat + dlon * dlon).squareRoot()
    }
}

