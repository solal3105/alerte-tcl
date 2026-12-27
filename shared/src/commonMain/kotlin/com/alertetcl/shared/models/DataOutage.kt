package com.alertetcl.shared.models

import com.alertetcl.shared.design.Film
import com.alertetcl.shared.util.LYON_TIME
import kotlinx.datetime.Clock
import kotlinx.datetime.toLocalDateTime

/** Ce qu'une carte dit quand ses données n'arrivent pas. La nuit, Grand Lyon coupe ses serveurs : ce n'est pas une panne. */
enum class DataOutage(val message: String, val title: String = "Données temporairement indisponibles", val film: Film = Film.LOST) {
    NIGHT("Grand Lyon coupe ses serveurs la nuit. Revenez après 6\u00A0h.", "Les serveurs se reposent", Film.ASLEEP),
    SLOW("Le serveur de Grand Lyon prend son temps. Réessayez dans quelques instants."),
    MAINTENANCE("Le serveur de Grand Lyon est en maintenance. Revenez un peu plus tard."),
    OFFLINE("Vérifiez votre connexion internet."),
    UNKNOWN("Une erreur inattendue s'est produite. Réessayez dans quelques instants.");

    companion object {
        const val RETRY = "Réessayer"

        /** D'après l'erreur reçue, telle que le réseau ou le téléphone l'écrit, et l'heure qu'il est à Lyon. */
        fun of(error: String): DataOutage = of(error, Clock.System.now().toLocalDateTime(LYON_TIME).hour)

        internal fun of(error: String, hour: Int): DataOutage {
            fun says(vararg words: String) = words.any { error.contains(it, ignoreCase = true) }
            return when {
                // Le téléphone n'a pas de réseau : même la nuit, aucun serveur n'y est pour rien
                says("connexion internet", "internet connection") -> OFFLINE
                hour >= 22 || hour < 6 -> NIGHT
                says("500", "502", "503") -> MAINTENANCE
                // Pas de réponse, ou trop lente : « La requête a expiré », « Impossible de se connecter au serveur »…
                says("504", "timed out", "expiré", "network", "réseau", "server", "serveur") -> SLOW
                else -> UNKNOWN
            }
        }
    }
}
