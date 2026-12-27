package com.alertetcl.shared.models

/**
 * Les alertes de TCL, et quand elles ont été lues. Une ligne sans alerte ne circule normalement que si elles sont arrivées :
 * dans le métro, sans réseau, l'application n'en sait rien et le dit au lieu de rassurer.
 */
data class TrafficNews(
    val alerts: List<TCLAlert> = emptyList(),
    /** Heure de la dernière lecture réussie ; null avant la première. */
    val readAtEpoch: Long? = null
) {
    fun isKnown(nowEpoch: Long): Boolean = readAtEpoch != null && nowEpoch - readAtEpoch < KNOWN_SECONDS

    private companion object {
        /** Les alertes se relisent toutes les cinq minutes au plus : une heure plus tard, le réseau manque depuis longtemps. */
        const val KNOWN_SECONDS = 60 * 60L
    }
}
