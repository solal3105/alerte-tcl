package com.alertetcl.shared.models

import com.alertetcl.shared.vehicle3d.MascotMood
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Ce qu'une carte dit quand ses données n'arrivent pas. La nuit, Grand Lyon coupe ses serveurs : ce n'est pas une panne. */
enum class DataOutage(val message: String, val title: String = "Données temporairement indisponibles", val mood: MascotMood = MascotMood.LOST) {
    NIGHT("Grand Lyon coupe ses serveurs la nuit. Revenez après 6\u00A0h.", "Les serveurs se reposent", MascotMood.ASLEEP),
    SLOW("Le serveur de Grand Lyon prend son temps. Réessayez dans quelques instants."),
    MAINTENANCE("Le serveur de Grand Lyon est en maintenance. Revenez un peu plus tard."),
    OFFLINE("Vérifiez votre connexion internet."),
    UNKNOWN("Une erreur inattendue s'est produite. Réessayez dans quelques instants.");

    companion object {
        const val RETRY = "Réessayer"

        /** D'après l'erreur reçue, telle que le réseau ou le téléphone l'écrit, et l'heure qu'il est à Lyon. */
        fun of(error: String): DataOutage = of(error, Clock.System.now().toLocalDateTime(TimeZone.of(StopApproach.TIME_ZONE)).hour)

        internal fun of(error: String, hour: Int): DataOutage {
            fun says(vararg words: String) = words.any { error.contains(it, ignoreCase = true) }
            return when {
                hour >= 22 || hour < 6 -> NIGHT
                says("504", "timeout", "timed out") -> SLOW
                says("500", "502", "503") -> MAINTENANCE
                says("connection", "connexion", "network", "réseau") -> OFFLINE
                else -> UNKNOWN
            }
        }
    }
}
