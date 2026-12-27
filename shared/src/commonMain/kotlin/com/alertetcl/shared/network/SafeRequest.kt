package com.alertetcl.shared.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Si la requête a échoué parce que le téléphone n'a pas de réseau. */
internal expect fun isOffline(error: Throwable): Boolean

/**
 * Demande au réseau : re-lance l'annulation, convertit tout autre échec en [ApiError.Offline] ou en [ApiError.NetworkError]. Ce qui se
 * redemande sans cesse apprend ainsi si le réseau manque ([PhoneNetwork]).
 */
internal suspend fun <T> safeRequest(request: suspend () -> T): T =
    offInterface({ if (isOffline(it)) ApiError.Offline.also { PhoneNetwork.lost() } else ApiError.NetworkError(it) }) {
        request().also { PhoneNetwork.answered() }
    }

/** Lit une réponse et en fait ce que montre l'application : re-lance l'annulation, convertit tout autre échec en [ApiError.DecodingError]. */
internal suspend fun <T> safeDecode(decode: suspend () -> T): T = offInterface({ ApiError.DecodingError(it) }, decode)

/**
 * Ktor reçoit une réponse par petits morceaux, chacun sur le fil de qui l'attend : sur Android, celui qui dessine l'écran. Un morceau y
 * attendait alors son tour entre deux images, et les chantiers (1,6 Mo) mettaient jusqu'à quarante secondes à se lire.
 */
private suspend fun <T> offInterface(wrap: (Throwable) -> ApiError, block: suspend () -> T): T = withContext(Dispatchers.Default) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        throw wrap(e)
    }
}
