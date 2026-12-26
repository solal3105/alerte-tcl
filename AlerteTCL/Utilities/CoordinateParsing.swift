//
//  CoordinateParsing.swift
//  AlerteTCL
//
//  Single source of truth for parsing GeoJSON [lon, lat] coordinate pairs.
//  Validates bounds to prevent MapKit crashes on NaN / out-of-range values.
//  Also converts between MapKit and shared module coordinates.
//

import CoreLocation
import Shared

extension CLLocationCoordinate2D {
    /// Builds a coordinate from a GeoJSON pair `[longitude, latitude]`.
    /// Returns nil if the array is too short, contains non-finite values,
    /// or is outside valid ranges.
    static func fromGeoJSON(_ pair: [Double]) -> CLLocationCoordinate2D? {
        pair.count >= 2 ? fromGeoJSON(longitude: pair[0], latitude: pair[1]) : nil
    }

    static func fromGeoJSON(longitude: Double, latitude: Double) -> CLLocationCoordinate2D? {
        guard longitude.isFinite, latitude.isFinite else { return nil }
        let coordinate = CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
        return CLLocationCoordinate2DIsValid(coordinate) ? coordinate : nil
    }

    /// Le même endroit, pour le module partagé.
    var latLng: LatLng { LatLng(latitude: latitude, longitude: longitude) }
}

/// Un point d'un tracé GeoJSON, `[longitude, latitude]`, lu sans en faire un tableau : ceux du réseau se comptent par centaines de
/// milliers, et un tableau pour chacun pèse trois fois plus que le point lui-même.
struct GeoJSONPoint: Decodable {
    /// Nul hors du globe.
    let coordinate: CLLocationCoordinate2D?

    init(from decoder: Decoder) throws {
        var pair = try decoder.unkeyedContainer()
        let longitude = try pair.decode(Double.self)
        coordinate = .fromGeoJSON(longitude: longitude, latitude: try pair.decode(Double.self))
    }
}

extension LatLng {
    var clCoordinate: CLLocationCoordinate2D { CLLocationCoordinate2D(latitude: latitude, longitude: longitude) }
}
