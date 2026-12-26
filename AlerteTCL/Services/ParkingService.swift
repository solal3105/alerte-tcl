import Foundation
import MapKit
import Shared

actor ParkingService {
    static let shared = ParkingService()

    private let baseURL = "https://data.grandlyon.com/geoserver/ogc/features/v1/collections"

    /// Les parkings voiture et leurs places, gardés trente secondes.
    private var cars: (parkings: [Parking], date: Date)?

    /// Un carré de la carte (`MapTiles`, module partagé) tel que Grand Lyon l'a donné, gardé une heure.
    private struct Tile {
        let parkings: [Parking]
        let date = Date()
        var isFresh: Bool { Date().timeIntervalSince(date) < 3600 }
    }
    private var tiles: [ParkingType: [MapTile: Tile]] = [:]

    /// GeoServer n'en donne pas plus à la fois.
    private let pageLimit = 1000

    private init() {}

    /// Les parkings voiture, tous d'un coup.
    func fetchParkings() async throws -> [Parking] {
        if let cars, Date().timeIntervalSince(cars.date) < 30 { return cars.parkings }
        let parkings = try await fetchPage(type: .car).parkings
        cars = (parkings, Date())
        return parkings
    }

    /// Les arceaux ou les places de deux-roues que montre la carte, et un peu autour : seuls les carrés qui manquent sont demandés.
    func fetchParkings(type: ParkingType, in region: MKCoordinateRegion) async throws -> [Parking] {
        let shown = MapTiles.shared.covering(region: GeoRegion(
            center: region.center.latLng,
            latitudeDelta: region.span.latitudeDelta * 0.75,
            longitudeDelta: region.span.longitudeDelta * 0.75
        ))
        let missing = shown.filter { tiles[type]?[$0]?.isFresh != true }
        if !missing.isEmpty {
            let box = MapTiles.shared.boundingBox(tiles: missing)
            var received: [Parking] = []
            var startIndex = 0
            var count = 0
            repeat {
                let page = try await fetchPage(type: type, box: box, startIndex: startIndex)
                received += page.parkings
                count = page.count
                startIndex += count
            } while count == pageLimit
            let byTile = Dictionary(grouping: received) { MapTiles.shared.at(latitude: $0.coordinate.latitude, longitude: $0.coordinate.longitude) }
            for tile in missing { tiles[type, default: [:]][tile] = Tile(parkings: byTile[tile] ?? []) }
        }
        return shown.flatMap { tiles[type]?[$0]?.parkings ?? [] }
    }

    // MARK: - Lecture

    /// Une page du GeoServer, avec ce que compte la page elle-même : c'est ce nombre qui dit s'il en reste une autre, même si une entrée
    /// illisible a été laissée de côté.
    private func fetchPage(type: ParkingType, box: String? = nil, startIndex: Int = 0) async throws -> (parkings: [Parking], count: Int) {
        guard let collectionName = collectionName(for: type) else { return ([], 0) }

        var address = "\(baseURL)/\(collectionName)/items?f=application/json&sortby=gid"
        if let box { address += "&bbox=\(box)&limit=\(pageLimit)" }
        if startIndex > 0 { address += "&startIndex=\(startIndex)" }
        guard let url = URL(string: address) else { throw ServiceError.invalidURL }

        var request = NetworkConfiguration.request(url: url, timeout: NetworkConfiguration.sharedTimeout)
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("AlerteTCL/1.0", forHTTPHeaderField: "User-Agent")
        request.setValue("gzip, deflate", forHTTPHeaderField: "Accept-Encoding")
        request.cachePolicy = .reloadIgnoringLocalCacheData

        let (data, response) = try await NetworkConfiguration.session.data(for: request)
        guard let response = response as? HTTPURLResponse else { throw ServiceError.invalidResponse }
        guard response.statusCode == 200 else { throw ServiceError.httpError(response.statusCode) }
        do {
            let features = try JSONDecoder().decode(ParkingResponse.self, from: data).features
            return (features.compactMap { Parking(from: $0, type: type) }, features.count)
        } catch let error as DecodingError {
            throw ServiceError.decodingError(error)
        }
    }

    private func collectionName(for type: ParkingType) -> String? {
        switch type {
        case .car:
            return "metropole-de-lyon:parkings-de-la-metropole-de-lyon-disponibilites-temps-reel-v2"
        case .bike:
            return "metropole-de-lyon:pvo_patrimoine_voirie.pvostationnementvelo"
        case .motorized2Wheel:
            return "ville-de-lyon:vdl_deplacements.emplacement_moto"
        case .velov:
            // Les stations Vélo'v viennent du module partagé (`VelovService`), pas du GeoServer.
            return nil
        }
    }
}
