import Foundation
import CoreLocation
import Combine

@MainActor
final class LocationService: NSObject, ObservableObject {
    static let shared = LocationService()
    
    private let locationManager = CLLocationManager()
    
    @Published var authorizationStatus: CLAuthorizationStatus = .notDetermined
    @Published var currentLocation: CLLocation?
    @Published var isLocationAvailable = false
    
    private override init() {
        super.init()
        locationManager.delegate = self
        // Une position tous les cinquante mètres : viser plus fin que dix userait la batterie pour rien
        locationManager.desiredAccuracy = kCLLocationAccuracyNearestTenMeters
        locationManager.distanceFilter = 50
        
        authorizationStatus = locationManager.authorizationStatus
        checkLocationAvailability()
    }
    
    func requestPermission() {
        locationManager.requestWhenInUseAuthorization()
    }
    
    /// Le bouton « Ma position » d'une carte : `show` reçoit notre position si on la connaît ; sinon on la demande.
    func locate(_ show: (CLLocationCoordinate2D) -> Void) {
        if let currentLocation { return show(currentLocation.coordinate) }
        requestPermission()
        startUpdatingLocation()
    }

    func startUpdatingLocation() {
        guard authorizationStatus == .authorizedWhenInUse || authorizationStatus == .authorizedAlways else {
            return
        }
        locationManager.startUpdatingLocation()
    }
    
    func stopUpdatingLocation() {
        locationManager.stopUpdatingLocation()
    }
    
    private func checkLocationAvailability() {
        isLocationAvailable = authorizationStatus == .authorizedWhenInUse || authorizationStatus == .authorizedAlways
    }
}

extension LocationService: @preconcurrency CLLocationManagerDelegate {
    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        authorizationStatus = manager.authorizationStatus
        checkLocationAvailability()
        
        if isLocationAvailable {
            startUpdatingLocation()
        }
    }
    
    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let location = locations.last else { return }
        currentLocation = location
    }
    
    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        AppLogger.debug("Location error: \(error.localizedDescription)")
    }
}
