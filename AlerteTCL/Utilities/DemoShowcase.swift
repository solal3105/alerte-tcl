import Foundation
import CoreLocation
import Shared

#if DEBUG
/// Mode démo piloté par argument de lancement, pour provoquer à la demande les
/// états particuliers de l'interface (capture d'écran, revue visuelle) sans
/// dépendre de l'état réel du réseau TCL. Inactif en build Release.
///
/// Usage : lancer l'app avec `-demo <cas>` :
///   ages          véhicules aux fraîcheurs variées (vert / orange, le troisième a quitté la carte)
///   fiche         fiche véhicule ouverte, position fraîche
///   fiche-vieille fiche véhicule ouverte, position obsolète (véhicule parti de la carte)
///   fiche-<modèle> la même pour un modèle précis (`VehicleModel.key` : fiche-trambus, fiche-navigone…)
///   bandeau, bandeau-<modèle>  le bandeau d'un véhicule touché, sans sa fiche
///   vide          flux véhicules vide → capsule "TCL ne transmet aucune position"
///   erreur401     la source refuse l'accès → capsule erreur + feuille détaillée
///   fige          1er fetch OK puis pannes → capsule "Dernières données reçues il y a X"
///   arret         fiche arrêt avec passages estimés (pastille verte) et théoriques
///   bus-arret     carte filtrée sur les bus de la première ligne de l'arrêt de démo
///   horaires      feuille « Lignes et horaires »
///   horaires-ligne  page de la ligne C12 (ses deux sens), ou d'une autre avec `-ligne <nom>`
///   horaires-arrets liste des arrêts du premier sens de cette ligne
///   horaires-arret  fiche arrêt puis fiche horaire de sa première ligne
///   horaires-course détail de la prochaine course depuis cette fiche horaire
///   parking       fiche du parc relais St-Genis (pas de disponibilité temps réel)
///   alertes       feuille « Lignes et horaires » avec deux lignes suivies et des perturbations simulées
///   alertes-ligne page d'une ligne suivie (C12)
///   alertes-options feuille « Notifications » de cette ligne
///   filtres       feuille des filtres de la carte (lignes aux couleurs officielles)
///   ville         accueil à tuiles de l'onglet « Autour de moi »
///   info          onglet Info
///   velov         onglet « Autour de moi », carte des stations Vélo'v
///   velov-electriques  les mêmes, en ne comptant que les vélos électriques
///   velov-station fiche d'une station Vélo'v
enum DemoShowcase {
    static let current: String? = {
        let demo = argument("-demo")
        // Le module partagé simule aussi ses données (stations Vélo'v) dans le même cas.
        if let demo { Shared.DemoShowcase.shared.current = demo }
        return demo
    }()

    private static func argument(_ name: String) -> String? {
        let args = ProcessInfo.processInfo.arguments
        guard let i = args.firstIndex(of: name), i + 1 < args.count else { return nil }
        return args[i + 1]
    }

    static var isActive: Bool { current != nil }

    /// `-ouvrir-arret <id>` : ouvre la fiche de cet arrêt avec les vraies données dès que les arrêts sont chargés.
    static let stopToOpen: Int? = argument("-ouvrir-arret").flatMap(Int.init)

    /// Délai avant d'enchaîner un écran sur un autre : la transition précédente doit être terminée.
    static let pushDelayNanoseconds: UInt64 = 900_000_000

    /// La ligne de la scène démo (module partagé), ou celle demandée par `-ligne <nom>`.
    static let line = argument("-ligne") ?? Shared.DemoShowcase.shared.LINE

    /// Place Bellecour — centre de la scène démo.
    static let center = CLLocationCoordinate2D(latitude: 45.7578, longitude: 4.8320)

    /// Compteur de fetchs pour le cas "fige" (1er OK, suivants en panne).
    static var vehicleFetchCount = 0

    /// Cas « alertes », « alertes-ligne », « alertes-options » : alertes simulées et lignes suivies.
    static var isAlertsCase: Bool { current?.hasPrefix("alertes") == true }

    /// Alertes factices, les mêmes que côté Kotlin (`DemoShowcase.alerts`).
    static func alerts() -> [TCLAlert] {
        Shared.DemoShowcase.shared.alerts().map { a in
            TCLAlert(
                id: a.id, type: a.type, cause: a.cause,
                debut: a.debutEpoch.map { Date(timeIntervalSince1970: TimeInterval($0.int64Value)) },
                fin: a.finEpoch.map { Date(timeIntervalSince1970: TimeInterval($0.int64Value)) },
                mode: TransportMode(rawValue: a.mode.displayName) ?? .bus,
                ligneCom: a.ligneCom, ligneCli: a.ligneCli, titre: a.titre, message: a.message
            )
        }
    }

    /// Abonnements factices : C12 (tous les types) et T1 (sans les informations).
    static func subscriptions() -> [String: LineSubscription] {
        Shared.DemoShowcase.shared.subscriptions()
    }

    /// Véhicules factices, les mêmes que côté Kotlin (`DemoShowcase.vehicles`).
    static func vehicles() -> [Vehicle] {
        Shared.DemoShowcase.shared.vehicles().map(vehicle(from:))
    }

    /// Le véhicule touché selon le cas (« fiche », « bandeau-trambus »…).
    static func touchedVehicle() -> Vehicle? {
        Shared.DemoShowcase.shared.touchedVehicle(demoCase: current).map(vehicle(from:))
    }

    private static func vehicle(from v: Shared.Vehicle) -> Vehicle {
        func date(_ epoch: KotlinLong?) -> Date? { epoch.map { Date(timeIntervalSince1970: TimeInterval($0.int64Value)) } }
        return Vehicle(
            id: v.id, latitude: v.latitude, longitude: v.longitude, bearing: v.bearing, lineRef: v.lineRef, lineName: v.lineName,
            vehicleType: VehicleType.allCases.first { $0.shared == v.vehicleType } ?? .bus,
            destination: v.destination, direction: v.direction, delay: Int(v.delay), status: v.status,
            recordedAt: date(v.recordedAtEpoch), validUntil: date(v.validUntilEpoch),
            lastStop: v.lastStop.map { stop in
                StopInfo(id: stop.id, stopRef: stop.stopRef, stopName: stop.stopName,
                         aimedArrivalTime: date(stop.aimedArrivalTimeEpoch), aimedDepartureTime: date(stop.aimedDepartureTimeEpoch),
                         order: stop.order?.intValue)
            }
        )
    }
}
#endif
