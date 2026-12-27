package com.alertetcl.shared.models

/** La section « En direct » de la fiche horaire d'un arrêt, dans le même état que sur la fiche de l'arrêt. */
object TimetableLive {
    /**
     * Les plus proches des passages annoncés dont la course part de l'arrêt dans le sens de [timetable], même si elle s'arrête avant le
     * terminus : la grille compte aussi celles-là. Un quai qui sert les deux sens annonce également ceux de l'autre, écartés ici.
     */
    fun nextPassages(passages: List<Passage>, timetable: LineTimetable, stopIndexes: List<Int>): List<Passage> =
        passages
            .filter { it.ligne.equals(timetable.line, ignoreCase = true) && timetable.leavesFor(it.direction, stopIndexes) == true }
            .distinctBy { "${it.heurepassage}|${it.direction}" }
            .sortedBy { it.heurepassage }
            .take(SHOWN)

    fun upcoming(passages: List<Passage>, approaching: List<ApproachingVehicle>, timetable: LineTimetable, stopIndexes: List<Int>, nowEpochMs: Long): List<PassageStatus> =
        StopBoard.upcoming(
            passages, approaching, timetable, stopIndexes, nowEpochMs,
            limit = SHOWN, terminus = timetable.terminusFrom(stopIndexes) ?: timetable.headsign
        )

    private const val SHOWN = 3
}
