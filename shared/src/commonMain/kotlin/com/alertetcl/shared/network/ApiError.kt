package com.alertetcl.shared.network

/** Erreurs unifiées pour tous les services réseau. */
sealed class ApiError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    object Unauthorized     : ApiError("Les serveurs Grand Lyon refusent l'accès en ce moment (incident côté fournisseur de données)")
    object NotFound         : ApiError("Service non trouvé")
    /** Le téléphone n'a pas de réseau : aucun serveur n'y est pour rien. */
    object Offline          : ApiError("Pas de connexion internet")
    data class HttpError(val code: Int)   : ApiError("Erreur HTTP ($code)")
    data class DecodingError(val cause0: Throwable) : ApiError("Erreur de décodage", cause0)
    /** Le téléphone a du réseau, mais le serveur ne répond pas, ou trop lentement. */
    data class NetworkError(val cause0: Throwable)  : ApiError("Erreur réseau", cause0)
}
