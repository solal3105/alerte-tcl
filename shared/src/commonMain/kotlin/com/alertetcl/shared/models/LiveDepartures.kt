package com.alertetcl.shared.models

/**
 * Les passages annoncés dans la section « En direct » de la fiche horaire d'un arrêt, relus toutes les trente secondes. Quand elle n'en
 * montre aucun, [notice] dit pourquoi.
 */
class LiveDepartures private constructor(val passages: List<Passage>, val notice: String) {
    val isLoading: Boolean get() = this === LOADING

    /** [received] manque quand aucun quai n'a pu répondre : les passages connus restent, ils avancent avec l'heure. */
    fun refreshed(received: List<Passage>?, timetable: LineTimetable, stopIndexes: List<Int>): LiveDepartures =
        if (received == null) LiveDepartures(passages, StopNotice.FAILED.title)
        else LiveDepartures(next(received, timetable, stopIndexes), PassageTexts.NONE_ANNOUNCED)

    companion object {
        /** Combien de passages montre la section. */
        const val SHOWN = 3

        val LOADING = LiveDepartures(emptyList(), "Chargement des passages en direct…")

        /**
         * Les plus proches des passages dont la course part de l'arrêt dans le sens de [timetable], même si elle s'arrête avant le terminus :
         * la grille compte aussi celles-là. Un quai qui sert les deux sens annonce également ceux de l'autre, écartés ici.
         */
        private fun next(passages: List<Passage>, timetable: LineTimetable, stopIndexes: List<Int>): List<Passage> =
            passages
                .filter { it.ligne.equals(timetable.line, ignoreCase = true) && timetable.leavesFor(it.direction, stopIndexes) == true }
                .distinctBy { "${it.heurepassage}|${it.direction}" }
                .sortedBy { it.heurepassage }
                .take(SHOWN)
    }
}
