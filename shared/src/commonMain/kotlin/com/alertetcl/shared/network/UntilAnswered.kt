package com.alertetcl.shared.network

import com.alertetcl.shared.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Ce sans quoi il manque quelque chose à l'écran : [ask] est redemandé tant qu'il échoue, vite d'abord, puis de moins en moins souvent,
 * jusqu'à une fois par minute. Une application ouverte dans le métro se complète ainsi toute seule quand le réseau revient.
 */
internal suspend fun <T> untilAnswered(ask: suspend () -> T): T {
    var wait = 5L
    while (true) {
        try {
            return ask()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.debug("Pas de réponse, nouvel essai dans $wait s (${e.message})")
        }
        delay(wait * 1000)
        wait = minOf(wait * 3, SLOWEST_SECONDS)
    }
}

private const val SLOWEST_SECONDS = 60L
