import Foundation
import Shared

enum ServiceError: LocalizedError {
    case invalidURL
    case invalidResponse
    case unauthorized
    case forbidden
    case notFound
    case httpError(Int)
    case decodingError(Error)
    case networkError(Error)
    /// Le téléphone n'a pas de réseau : aucun serveur n'y est pour rien.
    case offline

    var errorDescription: String? {
        switch self {
        case .invalidURL:
            return "URL invalide"
        case .invalidResponse:
            return "Réponse invalide du serveur"
        case .unauthorized:
            return "Les serveurs Grand Lyon refusent l'accès en ce moment (incident côté fournisseur de données)"
        case .forbidden:
            return "Accès refusé"
        case .notFound:
            return "Ressource introuvable"
        case .httpError(let code):
            return "Erreur HTTP (\(code))"
        case .decodingError(let error):
            return "Erreur de décodage: \(error.localizedDescription)"
        case .networkError(let error):
            return "Erreur réseau: \(error.localizedDescription)"
        case .offline:
            return ApiError.Offline.shared.message
        }
    }
}
