import Foundation
import Shared

struct TCLAlert: Codable, Identifiable, Hashable {
    let id: String
    let type: String
    let cause: String
    let debut: Date?
    let fin: Date?
    let mode: TransportMode
    let ligneCom: String
    let ligneCli: String
    let titre: String
    let message: String
    let niveauSeverite: Int?
    
    enum CodingKeys: String, CodingKey {
        case type, cause, debut, fin, mode, titre, message
        case ligneCom = "ligne_com"
        case ligneCli = "ligne_cli"
        case niveauSeverite = "niveauseverite"
    }
    
    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        
        self.type = try container.decodeIfPresent(String.self, forKey: .type) ?? "Information"
        self.cause = try container.decodeIfPresent(String.self, forKey: .cause) ?? ""
        self.ligneCom = try container.decodeIfPresent(String.self, forKey: .ligneCom) ?? ""
        self.ligneCli = try container.decodeIfPresent(String.self, forKey: .ligneCli) ?? ""
        self.titre = try container.decodeIfPresent(String.self, forKey: .titre) ?? ""
        self.message = try container.decodeIfPresent(String.self, forKey: .message) ?? ""
        self.niveauSeverite = try container.decodeIfPresent(Int.self, forKey: .niveauSeverite)
        
        let modeString = try container.decodeIfPresent(String.self, forKey: .mode) ?? "Bus"
        let ligneCom = try container.decodeIfPresent(String.self, forKey: .ligneCom) ?? ""
        
        // Déterminer si c'est un Bus C
        if modeString == "Bus" && ligneCom.hasPrefix("C") && ligneCom.count >= 2 {
            let secondChar = ligneCom[ligneCom.index(ligneCom.startIndex, offsetBy: 1)]
            if secondChar.isNumber {
                self.mode = .busC
            } else {
                self.mode = TransportMode(rawValue: modeString) ?? .bus
            }
        } else if modeString == "Navette maritime/fluviale" || modeString == "Navette" {
            self.mode = .navigone
        } else {
            self.mode = TransportMode(rawValue: modeString) ?? .bus
        }
        
        self.debut = try container.decodeIfPresent(String.self, forKey: .debut).flatMap(FeedDate.moment)
        self.fin = try container.decodeIfPresent(String.self, forKey: .fin).flatMap(FeedDate.moment)
        
        // L'identité d'une alerte vient de son contenu : le numéro du flux n'est que son rang.
        self.id = AlertIdentity.shared.of(
            ligneCom: self.ligneCom,
            ligneCli: self.ligneCli,
            titre: self.titre,
            debut: try container.decodeIfPresent(String.self, forKey: .debut),
            message: self.message
        )
    }
    
    init(id: String, type: String, cause: String, debut: Date?, fin: Date?, mode: TransportMode, ligneCom: String, ligneCli: String, titre: String, message: String) {
        self.id = id
        self.type = type
        self.cause = cause
        self.debut = debut
        self.fin = fin
        self.mode = mode
        self.ligneCom = ligneCom
        self.ligneCli = ligneCli
        self.titre = titre
        self.message = message
        self.niveauSeverite = nil
    }
    
    var severity: AlertSeverity {
        switch type.lowercased() {
        case let t where t.contains("majeure"):
            return .major
        case let t where t.contains("perturbation"):
            return .disruption
        default:
            return .info
        }
    }
    
    var isActive: Bool {
        let now = Date()
        if let end = fin {
            return now <= end
        }
        return true
    }
    
    /// L'alerte a déjà commencé (debut <= maintenant ou pas de date de début)
    var hasStarted: Bool {
        guard let debut = debut else { return true }
        return debut <= Date()
    }
    
    /// Perturbation en cours (active ET déjà commencée)
    var isOngoing: Bool {
        isActive && hasStarted
    }
    
    /// Perturbation à venir (active mais pas encore commencée)
    var isUpcoming: Bool {
        isActive && !hasStarted
    }
}

enum AlertSeverity: String, CaseIterable, Identifiable {
    case major = "Perturbation majeure"
    case disruption = "Perturbation"
    case info = "Information"
    
    var id: String { rawValue }
    
    var sortOrder: Int {
        switch self {
        case .major: return 0
        case .disruption: return 1
        case .info: return 2
        }
    }
    
    var icon: String {
        switch self {
        case .info: return "info.circle.fill"
        case .disruption: return "exclamationmark.triangle.fill"
        case .major: return "xmark.octagon.fill"
        }
    }
    
}

struct APIResponse: Codable {
    let values: [TCLAlert]
}

