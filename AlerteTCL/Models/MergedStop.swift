import CoreLocation
import Shared

/// Un arrêt de la carte : les quais voisins que desservent les mêmes lignes n'en font qu'un (`StopMergingEngine`, module partagé).
struct MergedStop: Identifiable, Hashable {
    let id: String
    let nom: String
    let coordinate: CLLocationCoordinate2D
    let allLines: [String]
    private let shared: Shared.MergedStop

    /// Ce que la carte relit sans cesse est copié ; le reste ne sert qu'à l'ouverture de sa fiche.
    init(_ stop: Shared.MergedStop) {
        id = stop.id
        nom = stop.nom
        coordinate = CLLocationCoordinate2D(latitude: stop.latitude, longitude: stop.longitude)
        allLines = stop.allLines
        shared = stop
    }

    /// Ses quais.
    var stops: [TransitStop] { shared.stops }
    /// Vrai si le quai de ce numéro est l'un des siens.
    func hasQuay(_ id: Int) -> Bool { stops.contains { Int($0.id) == id } }
    var commune: String { shared.commune }
    var pmr: Bool { shared.pmr }
    /// Ses ascenseurs et ses escaliers mécaniques hors service.
    func equipment(in news: StationNews, nowEpoch: Int64) -> StopEquipment { news.atStop(stop: shared, nowEpoch: nowEpoch) }

    static func == (one: MergedStop, other: MergedStop) -> Bool { one.id == other.id }

    func hash(into hasher: inout Hasher) { hasher.combine(id) }
}
