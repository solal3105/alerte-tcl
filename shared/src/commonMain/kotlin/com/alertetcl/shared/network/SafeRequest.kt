package com.alertetcl.shared.network

import kotlinx.coroutines.CancellationException

/**
 * Exécute [block] en préservant l'annulation structurée : les [CancellationException]
 * sont re-lancées telles quelles, toute autre erreur est convertie via [wrap].
 */
suspend inline fun <T> runRethrowingCancellation(wrap: (Throwable) -> ApiError, block: () -> T): T =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        throw wrap(e)
    }

/** Si la requête a échoué parce que le téléphone n'a pas de réseau. */
@PublishedApi
internal expect fun isOffline(error: Throwable): Boolean

/** Requête réseau : re-lance l'annulation, convertit tout autre échec en [ApiError.Offline] ou en [ApiError.NetworkError]. */
suspend inline fun <T> safeRequest(block: () -> T): T =
    runRethrowingCancellation({ if (isOffline(it)) ApiError.Offline else ApiError.NetworkError(it) }, block)

/** Décodage de réponse : re-lance l'annulation, convertit tout autre échec en [ApiError.DecodingError]. */
suspend inline fun <T> safeDecode(block: () -> T): T =
    runRethrowingCancellation({ ApiError.DecodingError(it) }, block)
