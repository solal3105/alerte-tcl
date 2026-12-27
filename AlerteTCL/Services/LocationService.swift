import Foundation
import CoreLocation
import Combine
import Shared

@MainActor
final class LocationService: NSObject, ObservableObject {
    static let shared = LocationService()
    
    private let locationManager = CLLocationManager()
    
    @Published var authorizationStatus: CLAuthorizationStatus = .notDetermined
    /// Là où l'on est ; au début, là où le téléphone nous savait en dernier, parfois il y a longtemps.
    @Published private(set) var currentLocation: CLLocation?
    @Published var isLocationAvailable = false
    /// Le téléphone nous a situés depuis que l'application est à l'écran : `currentLocation` n'est plus un souvenir.
    private var isLocated = false
    /// Ce qu'attend un bouton « Ma position » touché avant.
    private var wanted: ((CLLocationCoordinate2D) -> Void)?
    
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
    
    /// Le bouton « Ma position » d'une carte : `show` reçoit notre position, dès que le téléphone nous a situés ; on la demande au besoin.
    /// - Returns: faux si on l'a refusée à l'application. `show` attend quand même, pour qui l'autorise ensuite dans les réglages.
    func locate(_ show: @escaping (CLLocationCoordinate2D) -> Void) -> Bool {
        if isLocated, let currentLocation {
            show(currentLocation.coordinate)
            return true
        }
        wanted = show
        requestPermission()
        startUpdatingLocation()
        return isLocationAvailable || authorizationStatus == .notDetermined
    }

    /// Pourquoi l'application n'a pas notre position. Le téléphone peut tarder à le dire : on le lui demande hors du fil de l'interface.
    func refusal() async -> LocationRefusal {
        await Task.detached(priority: .userInitiated) { CLLocationManager.locationServicesEnabled() }.value ? .app : .phone
    }

    func startUpdatingLocation() {
        guard authorizationStatus == .authorizedWhenInUse || authorizationStatus == .authorizedAlways else {
            return
        }
        if currentLocation == nil { currentLocation = locationManager.location }
        locationManager.startUpdatingLocation()
    }
    
    func stopUpdatingLocation() {
        locationManager.stopUpdatingLocation()
        isLocated = false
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
        isLocated = true
        currentLocation = location
        wanted?(location.coordinate)
        wanted = nil
    }
    
    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        AppLogger.debug("Location error: \(error.localizedDescription)")
    }
}
