package com.alertetcl.shared.models

import kotlin.math.abs

/**
 * Les mots d'un véhicule, partagés par iOS et Android.
 *
 * Un écart à l'horaire s'écrit toujours avec son sens (« 2 min de retard », « 3 min d'avance ») et
 * c'est lui seul qui passe en orange. Sous une minute, l'écart n'est pas nommable : le véhicule est
 * annoncé à l'heure, sans chiffre.
 */
object VehicleTexts {
    /** En deçà de cet écart, en secondes, le véhicule est annoncé à l'heure. */
    private const val TOLERANCE_SECONDS = 60

    /** Retard ou avance d'au moins une minute. */
    fun isOffSchedule(delaySeconds: Int): Boolean = abs(delaySeconds) > TOLERANCE_SECONDS

    /** La ponctualité en une phrase : « 2 min de retard », « 3 min d'avance », « À l'heure ». */
    fun punctuality(delaySeconds: Int): String {
        if (!isOffSchedule(delaySeconds)) return "À l'heure"
        val minutes = (abs(delaySeconds) + 30) / 60
        return "$minutes min ${if (delaySeconds > 0) "de retard" else "d'avance"}"
    }

    /** Titre du seul arrêt que TCL donne pour un véhicule : le dernier qu'il a atteint, ou le prochain pour le Navigône. */
    const val LAST_STOP = "Dernier arrêt atteint"
    const val NEXT_STOP = "Prochain arrêt"

    /** Dans sa fiche, quand il a quitté la carte faute de position récente. */
    const val STALE = "TCL n'a rien envoyé de plus récent pour ce véhicule, sa position réelle a probablement changé."

    /** Le bas de sa fiche : son modèle, son numéro, ses photos et d'où ils viennent. */
    const val ABOUT = "Le véhicule"
    const val PHOTOS = "Photos de ce véhicule"
    fun fleetNumber(number: String): String = "Numéro de parc $number"
    fun sources(hasPhotos: Boolean): String = "Modèle : bus-tracker.fr" + if (hasPhotos) ". Photos : Wikimedia Commons (CC-BY-SA)" else ""
}
