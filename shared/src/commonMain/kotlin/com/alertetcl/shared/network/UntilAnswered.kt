package com.alertetcl.shared.network

import com.alertetcl.shared.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Le rythme auquel se redemande ce qui n'est pas venu : vite d'abord, puis de moins en moins souvent, jusqu'à une fois par minute ; toutes
 * les trois secondes tant que le réseau manque.
 */
class RetryPace {
    private var waitMs = 5_000L

    /** Combien de temps attendre après un nouvel échec. */
    fun nextMs(): Long {
        val pause = PhoneNetwork.pauseMs(waitMs)
        if (pause == waitMs) waitMs = minOf(waitMs * 3, SLOWEST_MS)
        return pause
    }

    private companion object {
        const val SLOWEST_MS = 60_000L
    }
}

/**
 * Ce sans quoi il manque quelque chose à l'écran : [ask] est redemandé tant qu'il échoue, au rythme de [RetryPace]. Une application ouverte
 * dans le métro se complète ainsi toute seule dès la sortie.
 */
internal suspend fun <T> untilAnswered(ask: suspend () -> T): T {
    val pace = RetryPace()
    while (true) {
        try {
            return ask()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val pause = pace.nextMs()
            AppLogger.debug("Pas de réponse, nouvel essai dans ${pause / 1000} s (${e.message})")
            delay(pause)
        }
    }
}
