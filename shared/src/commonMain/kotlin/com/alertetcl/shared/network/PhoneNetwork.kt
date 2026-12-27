package com.alertetcl.shared.network

import kotlin.concurrent.Volatile

/**
 * Le réseau du téléphone, d'après ce que deviennent les demandes. Quand il manque, une demande échoue sur place et ne coûte rien : ce qui
 * se redemande d'ordinaire toutes les demi-minutes ou toutes les minutes se redemande alors toutes les trois secondes, et l'écran se
 * complète dès la sortie du métro.
 */
object PhoneNetwork {
    private const val RETRY_MS = 3_000L

    @Volatile
    private var isMissing = false

    /** Une demande n'a pas pu partir, faute de réseau. */
    fun lost() {
        isMissing = true
    }

    /** Une demande a reçu sa réponse : il est là. */
    fun answered() {
        isMissing = false
    }

    /** Combien de temps attendre avant de redemander : [ms], ou trois secondes tant que le réseau manque. */
    fun pauseMs(ms: Long): Long = if (isMissing) minOf(ms, RETRY_MS) else ms
}
