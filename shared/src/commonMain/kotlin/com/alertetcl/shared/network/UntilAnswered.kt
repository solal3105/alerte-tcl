package com.alertetcl.shared.network

import com.alertetcl.shared.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Ce sans quoi il manque quelque chose à l'écran : [ask] est redemandé tant qu'il échoue, vite d'abord, puis de moins en moins souvent,
 * jusqu'à une fois par minute ; toutes les trois secondes tant que le réseau manque. Une application ouverte dans le métro se complète
 * ainsi toute seule dès la sortie.
 */
internal suspend fun <T> untilAnswered(ask: suspend () -> T): T {
    var wait = 5L
    while (true) {
        try {
            return ask()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.debug("Pas de réponse, nouvel essai dans $wait s au plus (${e.message})")
            delay(PhoneNetwork.pauseMs(wait * 1000))
            if (e !is ApiError.Offline) wait = minOf(wait * 3, SLOWEST_SECONDS)
        }
    }
}

private const val SLOWEST_SECONDS = 60L
