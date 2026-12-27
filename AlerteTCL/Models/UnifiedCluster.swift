import CoreLocation
import Shared

// MARK: - Clusterable Protocol

/// Protocol pour tout élément qui peut être clusterisé sur une carte
protocol Clusterable: Identifiable {
    var coordinate: CLLocationCoordinate2D { get }
}

// MARK: - Generic Cluster

/// Cluster générique qui regroupe des éléments Clusterable
struct MapCluster<T: Clusterable>: Identifiable {
    let id: String
    let coordinate: CLLocationCoordinate2D
    let items: [T]

    var count: Int { items.count }

    init(items: [T]) {
        self.items = items

        // ID basé sur hash combiné (évite le tri O(n log n))
        var hasher = Hasher()
        for item in items {
            hasher.combine(item.id)
        }
        self.id = "cluster-\(hasher.finalize())"

        // Centre calculé en une seule passe
        var sumLat = 0.0, sumLon = 0.0
        for item in items {
            sumLat += item.coordinate.latitude
            sumLon += item.coordinate.longitude
        }
        let countD = Double(items.count)
        self.coordinate = CLLocationCoordinate2D(latitude: sumLat / countD, longitude: sumLon / countD)
    }
}

// MARK: - Clustering Engine

/// Moteur de clustering basé sur la distance écran (zoom-aware)
/// Le rayon de clustering s'adapte au niveau de zoom pour éviter que les markers se chevauchent
enum ClusteringEngine {
    
    /// Configuration du clustering
    struct Configuration {
        /// Taille cible du cluster en pixels à l'écran (~60px = taille d'un marker)
        let screenClusterSize: Double
        /// Nombre minimum d'items pour former un cluster
        let minItemsForCluster: Int
        
        static let `default` = Configuration(
            screenClusterSize: 60,
            minItemsForCluster: 2
        )
        
        static let dense = Configuration(
            screenClusterSize: 80,  // Plus gros clusters
            minItemsForCluster: 2
        )
        
    }
    
    /// Seuil de zoom en dessous duquel on désactive le clustering (zoom fort = latitudeDelta petit)
    /// Basé sur 0.03 : niveau de zoom utilisé lors de la localisation utilisateur
    /// Jamais de clusters en dessous de ce niveau quelque soit l'onglet
    static let clusteringZoomThreshold: Double = 0.03
    
    /// Le clustering est désactivé quand on zoome fortement (pour voir les détails)
    static func shouldCluster(zoomLevel: Double, config: Configuration = .default) -> Bool {
        // Pas de clustering si on est à 0.01 ou moins (niveau de localisation utilisateur)
        return zoomLevel > clusteringZoomThreshold + 0.001
    }
    
    /// Convertit une distance écran (pixels) en distance géographique (degrés)
    /// basée sur le niveau de zoom actuel (latitudeDelta)
    private static func screenToGeoDistance(screenPixels: Double, zoomLevel: Double) -> Double {
        // Par demi-niveaux de zoom : les groupes restent les mêmes quand la carte se déplace ou zoome à peine
        let step = exp2((log2(zoomLevel) * 2).rounded() / 2)
        // On estime qu'un écran fait ~400 points de large en moyenne
        // Donc 1 pixel ≈ latitudeDelta / 400 degrés
        return screenPixels * step / 400
    }
    
    /// Crée des clusters basés sur la distance écran (les markers ne se chevauchent pas)
    /// Optimisé avec spatial hashing pour O(n) au lieu de O(n²)
    static func createClusters<T: Clusterable>(
        from items: [T],
        zoomLevel: Double,
        config: Configuration = .default
    ) -> (clusters: [MapCluster<T>], unclustered: [T]) {
        guard !items.isEmpty else { return ([], []) }
        
        // Convertir la taille écran cible en distance géographique
        let clusterRadius = screenToGeoDistance(screenPixels: config.screenClusterSize, zoomLevel: zoomLevel)
        let clusterRadiusSquared = clusterRadius * clusterRadius
        
        // Pour peu d'items, l'algo simple est plus rapide
        if items.count < 50 {
            return createClustersSimple(from: items, clusterRadiusSquared: clusterRadiusSquared, config: config)
        }
        
        // Spatial grid pour O(n) lookup
        let cellSize = clusterRadius * 2 // Cellule = diamètre du cluster
        var grid: [Int: [T]] = [:]
        grid.reserveCapacity(items.count)
        
        @inline(__always)
        func gridKey(for coord: CLLocationCoordinate2D) -> Int {
            let x = Int(coord.latitude / cellSize)
            let y = Int(coord.longitude / cellSize)
            return x &* 73856093 ^ y &* 19349663 // Hash spatial rapide
        }
        
        // Remplir la grille
        for item in items {
            let key = gridKey(for: item.coordinate)
            grid[key, default: []].append(item)
        }
        
        var clusteredIds: Set<AnyHashable> = []
        clusteredIds.reserveCapacity(items.count)
        var clusters: [MapCluster<T>] = []
        var unclustered: [T] = []
        
        for item in items {
            guard !clusteredIds.contains(item.id) else { continue }
            
            var clusterItems = [item]
            clusteredIds.insert(item.id)
            
            let baseX = Int(item.coordinate.latitude / cellSize)
            let baseY = Int(item.coordinate.longitude / cellSize)
            
            // Vérifier les 9 cellules voisines
            for dx in -1...1 {
                for dy in -1...1 {
                    let neighborKey = (baseX + dx) &* 73856093 ^ (baseY + dy) &* 19349663
                    guard let neighbors = grid[neighborKey] else { continue }
                    
                    for other in neighbors {
                        guard !clusteredIds.contains(other.id) else { continue }
                        
                        // Distance au carré (évite sqrt)
                        let dLat = item.coordinate.latitude - other.coordinate.latitude
                        let dLon = item.coordinate.longitude - other.coordinate.longitude
                        let distSq = dLat * dLat + dLon * dLon
                        
                        if distSq < clusterRadiusSquared {
                            clusterItems.append(other)
                            clusteredIds.insert(other.id)
                        }
                    }
                }
            }
            
            if clusterItems.count >= config.minItemsForCluster {
                clusters.append(MapCluster(items: clusterItems))
            } else {
                unclustered.append(contentsOf: clusterItems)
            }
        }
        
        return (clusters, unclustered)
    }
    
    /// Version simple pour peu d'items (overhead de la grille non rentable)
    private static func createClustersSimple<T: Clusterable>(
        from items: [T],
        clusterRadiusSquared: Double,
        config: Configuration
    ) -> (clusters: [MapCluster<T>], unclustered: [T]) {
        var clusteredIds: Set<AnyHashable> = []
        var clusters: [MapCluster<T>] = []
        var unclustered: [T] = []
        
        for item in items {
            guard !clusteredIds.contains(item.id) else { continue }
            
            var clusterItems = [item]
            clusteredIds.insert(item.id)
            
            for other in items {
                guard !clusteredIds.contains(other.id) else { continue }
                
                let dLat = item.coordinate.latitude - other.coordinate.latitude
                let dLon = item.coordinate.longitude - other.coordinate.longitude
                let distSq = dLat * dLat + dLon * dLon
                
                if distSq < clusterRadiusSquared {
                    clusterItems.append(other)
                    clusteredIds.insert(other.id)
                }
            }
            
            if clusterItems.count >= config.minItemsForCluster {
                clusters.append(MapCluster(items: clusterItems))
            } else {
                unclustered.append(contentsOf: clusterItems)
            }
        }
        
        return (clusters, unclustered)
    }
}

// MARK: - Ce que montre un groupe

extension MapCluster<Parking> {
    var placesText: String {
        let free = items.reduce(0) { $0 + $1.placesDisponibles }
        return free >= 1000 ? "\(free / 1000)k places" : "\(free) places"
    }

    /// Les voitures suivent la part des places prises ; les autres ont la couleur de leur type.
    var tint: AvailabilityColor {
        switch items.first?.parkingType {
        case .bike: return .green
        case .motorized2Wheel: return .orange
        case .car, .velov, nil:
            let total = items.reduce(0) { $0 + $1.capaciteTotale }
            let free = items.reduce(0) { $0 + $1.placesDisponibles }
            return .filled(total > 0 ? Double(total - free) / Double(total) : 0)
        }
    }
}

extension MapCluster<Travaux> {
    /// Celle du chantier le plus gênant du groupe.
    var tint: AvailabilityColor {
        let importances = Set(items.map(\.importance))
        return importances.contains(.tresPerturbant) ? .red : importances.contains(.perturbant) ? .orange : .green
    }
}
