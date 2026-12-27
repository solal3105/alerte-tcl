package com.alertetcl.shared.models

/** Un arrêt où un véhicule doit encore passer. */
class JourneyStop internal constructor(val name: String, private val arrivalEpoch: Long?) {
    /** L'heure à laquelle il devrait y être (« 10:31 »), la même que sur la fiche de cet arrêt. Null si elle est passée, ou inconnue. */
    fun time(nowEpochMs: Long): String? =
        arrivalEpoch?.let { it * 1000 }?.takeIf { it > nowEpochMs }?.let { TimetableTime.format(TimetableTime.serviceMinutes(it)) }
}

/**
 * Le trajet que montre la fiche d'un véhicule : l'arrêt derrière lui, le prochain, puis les autres jusqu'au bout de sa course. TCL ne donne que l'un
 * des deux premiers ; le reste se lit dans la fiche horaire, où l'on reconnaît la course de 97 véhicules sur 100 ([VehicleRun] ; 12 715 positions de
 * tout le réseau, relevées pendant 23 minutes le 27 décembre 2026). Pour les autres, la fiche ne montre que l'arrêt que TCL donne.
 */
class VehicleJourney private constructor(
    /** L'arrêt derrière lui : le dernier atteint, ou celui d'où il va partir. Null quand on ne le sait pas. */
    val last: String?,
    /** Celui où il va. Null quand on ne le sait pas, ou qu'il est arrivé au bout. */
    val next: JourneyStop?,
    following: List<JourneyStop> = emptyList(),
    /** Le départ de sa course, s'il y est encore. */
    private val start: JourneyStop? = null,
    /** [next] est le bout de la course. */
    internal val isLastLeg: Boolean = false
) {
    /** Il n'y a rien avant [last] : c'est le départ de sa course. */
    internal val isLeaving: Boolean get() = start != null


    /** Le bout de la course ; null quand c'est déjà [next]. */
    val terminus: JourneyStop? = following.lastOrNull()

    /** Les arrêts entre [next] et [terminus] : tous, ou les premiers quand il y en a trop ; les autres attendent alors dans [folded]. */
    val nearest: List<JourneyStop>
    val folded: List<JourneyStop>

    init {
        val between = following.dropLast(1)
        val shown = if (between.size > MAX_SHOWN) SHOWN_WHEN_FOLDED else between.size
        nearest = between.take(shown)
        folded = between.drop(shown)
    }

    /** « 12 autres arrêts ». */
    val foldedTitle: String get() = "${folded.size} autres arrêts"

    /** Vrai quand il vient de passer l'arrêt où il allait dans [before]. */
    fun follows(before: VehicleJourney): Boolean = last != null && last == before.next?.name

    /** Faux tant qu'il attend à [last] l'heure de partir. */
    fun hasLeft(nowEpochMs: Long): Boolean = start?.time(nowEpochMs) == null

    /** Ce qui s'écrit au-dessus de [last]. */
    fun lastTitle(nowEpochMs: Long): String = start?.time(nowEpochMs)?.let { "Départ prévu à $it" } ?: VehicleTexts.LAST_STOP

    /** Ce qui s'écrit au-dessus de [next]. */
    fun nextTitle(nowEpochMs: Long): String {
        val title = if (isLastLeg) "Terminus" else VehicleTexts.NEXT_STOP
        return next?.time(nowEpochMs)?.let { "$title à $it" } ?: title
    }

    companion object {
        /** Au-delà, la liste ne montre que les [SHOWN_WHEN_FOLDED] premiers et le terminus. */
        private const val MAX_SHOWN = 5
        private const val SHOWN_WHEN_FOLDED = 3

        /** Le titre de la liste, et ce que valent ses heures. */
        const val THEN = "Ensuite"
        const val ESTIMATED = "heures estimées"

        /** [timetable] : la fiche horaire de sa ligne dans son sens ; null tant qu'elle n'est pas lue. */
        fun of(vehicle: Vehicle, timetable: LineTimetable?, nowEpochMs: Long): VehicleJourney {
            val known = vehicle.knownStop
            val run = known?.let { runOf(vehicle, it, timetable ?: return@let null, nowEpochMs) } ?: return VehicleJourney(
                last = known?.stopName?.takeIf { !known.isAhead },
                next = known?.stopName?.takeIf { known.isAhead }?.let { JourneyStop(it, null) }
            )
            val ahead = run.ahead
            val stops = run.calls.drop(ahead).map { JourneyStop(it.stop.name, run.arrivalAt(it)) }
            val behind = run.calls.getOrNull(ahead - 1)
            return VehicleJourney(
                last = behind?.stop?.name,
                next = stops.firstOrNull(),
                following = stops.drop(1),
                start = behind?.takeIf { run.isAtStart }?.let { JourneyStop(it.stop.name, run.arrivalAt(it)) },
                isLastLeg = stops.size == 1
            )
        }

        /** La course qu'il fait : elle finit là où il va. Une course qui ne part pas avant une heure n'est pas la sienne. */
        private fun runOf(vehicle: Vehicle, known: StopInfo, timetable: LineTimetable, nowEpochMs: Long): VehicleRun? {
            if (vehicle.knownStopTimeEpoch.let { it == null || it - nowEpochMs / 1000 > StopApproach.KNOWN_STOP_HORIZON_SECONDS }) return null
            return VehicleRun.candidates(vehicle, known, timetable, TimetableTime.serviceDate(nowEpochMs))
                .firstOrNull { run -> vehicle.destination?.let { DirectionMatching.namesMatch(run.calls.last().stop.name, it) } != false }
        }
    }
}
