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
    fun isKnown(nowEpoch: Long): Boolean = wasReadWithin(KNOWN_SECONDS, nowEpoch)

    /** Vrai quand il est temps de les relire : revenir dans l'application au bout de dix secondes ne redemande rien. */
    fun isOutdated(nowEpoch: Long): Boolean = !wasReadWithin(REFRESH_SECONDS, nowEpoch)

    private fun wasReadWithin(seconds: Long, nowEpoch: Long): Boolean = readAtEpoch != null && nowEpoch - readAtEpoch < seconds

    private companion object {
        const val REFRESH_SECONDS = 5 * 60L

        /** Sans nouvelle lecture depuis une heure, le réseau manque depuis longtemps. */
        const val KNOWN_SECONDS = 60 * 60L
    }
}
