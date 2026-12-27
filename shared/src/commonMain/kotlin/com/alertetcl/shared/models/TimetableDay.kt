package com.alertetcl.shared.models

/**
 * Les passages d'une journée à un arrêt, rangés comme sur une fiche papier : l'heure à gauche, les minutes à droite. Se prépare une
 * fois par jour affiché. Chaque seconde, seul le rang du prochain départ se relit ([nextIndex]) : une heure de la grille n'est à
 * redessiner que si l'un de ses départs vient de passer.
 */
class TimetableDay(private val timetable: LineTimetable, private val stopIndexes: List<Int>, isoDate: String) {
    val departures: List<TimetableDeparture> = timetable.departures(stopIndexes, isoDate)
    /** Où l'on va ce jour-là : au bout de la ligne ou, quand aucune course n'y va, là où finissent la plupart (les T4 des vacances, à La Doua). */
    val terminus: String
    val hours: List<TimetableHour>
    /** Ce que veulent dire les repères écrits à côté des minutes. */
    val legend: List<TimetableMark>
    val hasAfterMidnight: Boolean = departures.any { TimetableTime.isAfterMidnight(it.minutes) }

    init {
        val ends = departures.filterNot { it.isTerminus }.groupingBy { it.terminus }.eachCount()
        terminus = if (ends.isEmpty() || timetable.headsign in ends) timetable.headsign else ends.maxBy { it.value }.key
        // Une lettre par terminus inhabituel, dans l'ordre où ils se présentent
        val letters = (ends.keys - terminus).withIndex().associate { (rank, end) -> end to ('a' + rank).toString() }
        legend = letters.map { (end, letter) -> TimetableMark(letter, "vers $end") } +
            listOf(TimetableMark(ARRIVAL, "heure d'arrivée, cet arrêt est le terminus")).filter { departures.any { it.isTerminus } }
        hours = departures.withIndex().groupBy { it.value.minutes / 60 }.map { (hour, ranked) ->
            TimetableHour(hour, ranked.first().index, ranked.map { (_, it) -> TimetableEntry(it, if (it.isTerminus) ARRIVAL else letters[it.terminus]) })
        }
    }

    /** Les passages à venir quand cette journée est celle en cours, dans le même état que sur la fiche de l'arrêt. */
    fun upcoming(passages: List<Passage>, approaching: List<ApproachingVehicle>, nowEpochMs: Long): List<PassageStatus> =
        StopBoard.upcoming(passages, approaching, timetable, stopIndexes, nowEpochMs, limit = LiveDepartures.SHOWN, terminus = terminus)

    /**
     * Rang du prochain départ de la journée en cours, -1 quand elle est finie. Un départ ne compte comme passé qu'une fois le bus
     * passé : le premier des passages à venir ([upcoming]) dit lequel est attendu.
     */
    fun nextIndex(upcoming: List<PassageStatus>, nowEpochMs: Long): Int {
        // Sans passage rattaché à la fiche, un départ ne se grise qu'avec la marge d'une annonce dépassée.
        val threshold = upcoming.firstOrNull { !it.isTomorrow }?.scheduledMinutes
            ?: (TimetableTime.serviceMinutes(nowEpochMs) - (StopBoard.ANNOUNCED_GRACE_SECONDS / 60).toInt())
        return departures.indexOfFirst { it.minutes >= threshold }
    }

    private companion object {
        const val ARRIVAL = "†"
    }
}

/** Les départs d'une même heure. */
class TimetableHour(hour: Int, private val firstIndex: Int, val entries: List<TimetableEntry>) {
    /** « 8 h », et « 0 h +1 » après minuit. */
    val label: String = if (hour < 24) "$hour h" else "${hour - 24} h +1"

    /** Combien de ces départs sont passés quand le prochain de la journée est au rang [nextIndex]. */
    fun gone(nextIndex: Int): Int = if (nextIndex < 0) entries.size else (nextIndex - firstIndex).coerceIn(0, entries.size)

    /** Le prochain départ de la journée, au rang [nextIndex], est l'un de ceux-ci. */
    fun hasNext(nextIndex: Int): Boolean = nextIndex - firstIndex in entries.indices
}

/** Un départ de la grille ; [mark] renvoie à la légende quand sa course ne va pas au terminus habituel. */
class TimetableEntry(val departure: TimetableDeparture, val mark: String?) {
    val minute: String = (departure.minutes % 60).toString().padStart(2, '0')
}

data class TimetableMark(val mark: String, val text: String)
