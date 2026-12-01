package com.alertetcl.shared.models

import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.fastDistance2D
import kotlin.math.min

/** Une station du trajet, où prendre ou rendre le vélo. */
data class VelovTripStop(
    val station: VelovStation,
    /** « Prendre à Chazette / Lassagne », « Rendre à Part-Dieu / Villette » */
    val title: String,
    /** « 8 min à pied · 3 vélos en ce moment · probable d'en trouver un à votre arrivée » */
    val detail: String,
    /** Le texte de son marqueur sur la carte : le compte du moment ou la fourchette prévue (« 12–22 »). */
    val label: String,
    val availability: AvailabilityColor
)

/** Une station possible, dans la liste « Autres stations ». */
data class VelovTripOption(
    val station: VelovStation,
    /** « 4 min à pied · 3 vélos · probable » */
    val detail: String,
    val availability: AvailabilityColor,
    val chosen: Boolean
)

/** Un trajet Vélo'v : la station où prendre le vélo, le trajet à vélo, la station où le rendre. */
data class VelovTrip(
    val departure: VelovTripStop,
    /** « Environ 12 min à vélo, 3,1 km » */
    val ride: String,
    val arrival: VelovTripStop,
    /** « Arrivée vers 10 h 05 », marche jusqu'à l'arrivée comprise. */
    val arrivalTime: String,
    /** Pourquoi les stations plus proches ont été écartées ; null quand ce sont les plus proches. */
    val note: String?,
    /** Toutes les stations possibles au départ et à l'arrivée, de la plus proche à la plus loin. */
    val departures: List<VelovTripOption>,
    val arrivals: List<VelovTripOption>
)

/** La réponse à « Où allez-vous ? » : un trajet, ou la phrase qui dit pourquoi il n'y en a pas. */
data class VelovTripPlan(val trip: VelovTrip?, val problem: String?)

/** Une heure de départ proposée par le menu « Départ maintenant ». */
data class VelovTripDeparture(val step: Int, val label: String)

/** Le bout d'un trajet que la recherche « Où allez-vous ? » remplit. */
enum class VelovTripField { FROM, TO }

/**
 * Où en est le choix d'un trajet : ses deux bouts, celui que la recherche remplit et si elle est ouverte.
 * Les deux applications gardent cet état tel quel, passent par ces fonctions pour le changer et ne font
 * que l'afficher ; un trajet se calcule dès qu'il est [complete].
 */
data class VelovTripDraft(
    val from: VelovPlace? = null,
    val to: VelovPlace? = null,
    val field: VelovTripField = VelovTripField.TO,
    val searching: Boolean = false
) {
    val complete: Boolean get() = from != null && to != null

    /** « Où allez-vous ? » : le départ est [position] quand elle est connue, sinon la recherche commence par lui. */
    fun beginSearch(position: VelovPlace?): VelovTripDraft {
        val start = from ?: position
        return copy(from = start, field = if (start == null) VelovTripField.FROM else VelovTripField.TO, searching = true)
    }

    /** « Partir d'ici » sur une station : elle devient le départ, et la recherche demande l'arrivée. */
    fun startFrom(station: VelovStation): VelovTripDraft =
        VelovTripDraft(from = VelovPlace.station(station), field = VelovTripField.TO, searching = true)

    fun edit(field: VelovTripField): VelovTripDraft = copy(field = field)

    /**
     * Un lieu choisi dans la recherche : il remplit le bout en cours, puis la recherche passe au bout qui
     * manque, ou se ferme quand les deux sont là.
     */
    fun choose(place: VelovPlace): VelovTripDraft {
        val filled = if (field == VelovTripField.FROM) copy(from = place) else copy(to = place)
        return when {
            filled.from == null -> filled.copy(field = VelovTripField.FROM)
            filled.to == null -> filled.copy(field = VelovTripField.TO)
            else -> filled.copy(searching = false)
        }
    }

    fun swap(): VelovTripDraft = copy(from = to, to = from)

    /** Ferme la recherche ; un trajet qui n'a pas ses deux bouts est abandonné. */
    fun cancelSearch(): VelovTripDraft = if (complete) copy(searching = false) else EMPTY

    companion object {
        /** Aucun trajet : la carte montre les stations. */
        val EMPTY = VelovTripDraft()
    }
}

/** Les textes d'un trajet qui ne dépendent pas des stations choisies. */
object VelovTripTexts {
    const val OTHER_STATIONS = "Autres stations"
    const val WALK_THERE = "Y aller à pied"
    const val DEPARTURE = "Départ"
    const val ARRIVAL = "Arrivée"
    const val TAKE_SECTION = "Pour prendre un vélo"
    const val RETURN_SECTION = "Pour le rendre"
    const val CLOSE = "Fermer le trajet"

    /** Les départs proposés par le menu, en échéances de 15 minutes. */
    private val DEPARTURE_STEPS = listOf(0, 1, 2, 4, 8)

    /** « Depuis votre position », « Depuis Herriot / Maupin » */
    fun from(place: VelovPlace): String =
        if (place.kind == VelovPlaceKind.POSITION) "Depuis votre position" else "Depuis ${place.name}"

    /** « Départ maintenant », « Départ vers 23 h », « Départ demain vers 0 h 15 » */
    fun departure(originEpochMs: Long, step: Int): String {
        val timeline = VelovForecastTimeline(originEpochMs)
        val shown = VelovForecastTimeline.bounded(step)
        if (shown == 0) return "Départ maintenant"
        val day = if (timeline.isNextDay(shown)) " demain" else ""
        return "Départ$day vers ${timeline.clock(shown)}"
    }

    /**
     * Ce que montre le marqueur de la station de départ, sur la carte et sur la fiche du trajet : les vélos
     * que compte le filtre de la carte, le vélo classique pour « Tous » et pour « Places ».
     */
    fun departureSymbol(filter: VelovFilter): VelovFilter =
        if (filter == VelovFilter.ALL || filter == VelovFilter.STANDS) VelovFilter.MECHANICAL else filter

    /** Le menu des heures de départ : « Maintenant », « Dans 15 min · 9 h 55 »… jusqu'à dans 2 h. */
    fun departures(originEpochMs: Long): List<VelovTripDeparture> {
        val timeline = VelovForecastTimeline(originEpochMs)
        return DEPARTURE_STEPS.map { step ->
            VelovTripDeparture(step, if (step == 0) VelovForecastTimeline.NOW else "Dans ${VelovForecastTimeline.delay(step)} · ${timeline.clock(step)}")
        }
    }
}

/**
 * Choisit les stations d'un trajet Vélo'v de [from] à [to], avec les stations relevées à [originEpochMs]
 * et, s'il y en a une, la prévision de [model].
 *
 * Les stations possibles sont les stations ouvertes à moins de 600 m du départ et de l'arrivée (le rayon
 * de « Plus sûr à côté »). Au départ, chacune est jugée sur la chance d'y trouver un vélo à l'heure où
 * l'on y arrive à pied ; à l'arrivée, sur la chance d'y trouver une place à l'heure où l'on y arrive à
 * vélo. Est retenue la plus proche où cette chance est au moins « probable », sinon celle où elle est la
 * meilleure. Sans prévision (ou pour une station que le modèle ne connaît pas), le compte du moment
 * décide : trois vélos ou trois places au moins. On marche à 80 m par minute, on roule à environ 15 km/h
 * ([VelovDistances]).
 */
internal class VelovTripPlanner(
    private val model: VelovForecastModel?,
    private val stations: List<VelovStation>,
    originEpochMs: Long
) {
    private val origin = originEpochMs
    private val timeline = VelovForecastTimeline(originEpochMs)

    private class Candidate(val station: VelovStation, val meters: Double) {
        val walk: Int = VelovDistances.walkMinutes(meters)
    }

    /** Une station possible, jugée à l'échéance [step] où l'on y arrive. */
    private class Judged(val candidate: Candidate, val step: Int, val minutes: Int, val outlook: VelovForecastOutlook?, val present: Int) {
        val station: VelovStation get() = candidate.station
        val chance: VelovChance? = outlook?.let { VelovChance.of(it.probability) }
        val isSafe: Boolean get() = chance?.level?.isSafe ?: (present >= SAFE_COUNT)

        /** Pour départager quand aucune n'est sûre : la probabilité, ou le compte du moment ramené entre 0 et 1. */
        val score: Double get() = outlook?.probability ?: (min(present, SAFE_COUNT).toDouble() / (SAFE_COUNT + 1))

        val availability: AvailabilityColor get() = chance?.level?.availability ?: when {
            present >= SAFE_COUNT -> AvailabilityColor.GREEN
            present > 0 -> AvailabilityColor.ORANGE
            else -> AvailabilityColor.RED
        }
    }

    fun plan(from: VelovPlace, to: VelovPlace, startStep: Int, filter: VelovFilter, departureId: Int?, arrivalId: Int?): VelovTripPlan {
        val direct = fastDistance2D(from.coordinate, to.coordinate)
        if (direct < WALK_ONLY_METERS) return VelovTripPlan(null, walkOnly(direct))
        val starts = near(from.coordinate, except = to.stationId)
        if (starts.isEmpty()) return VelovTripPlan(null, NO_START)
        val ends = near(to.coordinate, except = from.stationId)
        if (ends.isEmpty()) return VelovTripPlan(null, NO_END)

        val bikes = if (filter == VelovFilter.STANDS) VelovFilter.ALL else filter
        val start = VelovForecastTimeline.bounded(startStep) * VelovForecast.STEP_MINUTES
        val departures = starts.map { judge(it, start + it.walk, bikes) }
        val departure = departures.firstOrNull { it.station.id == departureId } ?: pick(departures)
        val arrivals = ends.map { judge(it, departure.minutes + ride(departure.station, it.station), VelovFilter.STANDS) }
        val arrival = arrivals.firstOrNull { it.station.id == arrivalId } ?: pick(arrivals)
        if (departure.station.id == arrival.station.id) return VelovTripPlan(null, walkOnly(direct))

        val rideMeters = fastDistance2D(departure.station.coordinate, arrival.station.coordinate)
        val end = arrival.minutes + arrival.candidate.walk
        val endDay = if (timeline.isNextDayAfter(end)) " demain" else ""
        val skipped = listOfNotNull(
            note(departures, departure, forced = departureId != null) { many -> departureReason(bikes, many) },
            note(arrivals, arrival, forced = arrivalId != null) { many -> arrivalReason(arrival, many) }
        )
        return VelovTripPlan(
            VelovTrip(
                departure = VelovTripStop(
                    station = departure.station,
                    title = "Prendre à ${departure.station.displayName}",
                    detail = departureDetail(departure, bikes, startStep > 0),
                    label = if (startStep > 0) departure.outlook?.let { VelovTexts.shortRange(it.range) } ?: "${departure.present}" else "${departure.present}",
                    availability = departure.availability
                ),
                ride = "Environ ${VelovDistances.rideMinutes(rideMeters)} min à vélo, ${VelovDistances.ride(rideMeters)}",
                arrival = VelovTripStop(
                    station = arrival.station,
                    title = "Rendre à ${arrival.station.displayName}",
                    detail = arrivalDetail(arrival),
                    label = arrival.outlook?.let { VelovTexts.shortRange(it.range) } ?: "${arrival.present}",
                    availability = arrival.availability
                ),
                arrivalTime = "Arrivée$endDay vers ${timeline.clockAfter(end)}",
                note = skipped.joinToString(" ").ifEmpty { null },
                departures = departures.map { option(it, it === departure, departureOption(it, bikes)) },
                arrivals = arrivals.map { option(it, it === arrival, arrivalOption(it)) }
            ),
            null
        )
    }

    /** Les stations ouvertes à moins de 600 m, de la plus proche à la plus loin, sans [except]. */
    private fun near(point: LatLng, except: Int?): List<Candidate> = stations
        .filter { it.open && it.id != except }
        .map { Candidate(it, fastDistance2D(point, it.coordinate)) }
        .filter { it.meters < VelovForecastNearby.RADIUS_METERS }
        .sortedBy { it.meters }
        .take(MAX_CANDIDATES)

    /** La station jugée à l'heure où l'on y arrive, [minutes] après le relevé. */
    private fun judge(candidate: Candidate, minutes: Int, filter: VelovFilter): Judged {
        val step = ((minutes + VelovForecast.STEP_MINUTES / 2) / VelovForecast.STEP_MINUTES).coerceIn(1, VelovForecast.STEP_COUNT)
        val outlook = model?.takeIf { it.knows(candidate.station.id) }?.outlooks(listOf(candidate.station), origin, step, filter)?.first()
        return Judged(candidate, step, minutes, outlook, candidate.station.shownCount(filter))
    }

    private fun ride(from: VelovStation, to: VelovStation): Int = VelovDistances.rideMinutes(fastDistance2D(from.coordinate, to.coordinate))

    /** La plus proche qui est sûre, sinon la meilleure, la plus proche à égalité. */
    private fun pick(judged: List<Judged>): Judged =
        judged.firstOrNull { it.isSafe } ?: judged.maxWith(compareBy<Judged> { it.score }.thenByDescending { it.candidate.meters })

    /**
     * La phrase qui dit pourquoi les stations plus proches que [chosen] ont été écartées (deux au plus) ;
     * null quand la plus proche est retenue, ou que la station a été choisie à la main.
     */
    private fun note(judged: List<Judged>, chosen: Judged, forced: Boolean, reason: (Boolean) -> String): String? {
        if (forced) return null
        val closer = judged.takeWhile { it !== chosen }.take(2)
        if (closer.isEmpty()) return null
        return "${closer.joinToString(" et ") { it.station.displayName }}, ${reason(closer.size > 1)}."
    }

    /** « plus proche, risque d'être vide à votre arrivée », « plus proches, ont peu de vélos en ce moment » */
    private fun departureReason(filter: VelovFilter, many: Boolean): String {
        val nearer = if (many) "plus proches" else "plus proche"
        if (model == null) return "$nearer, ${if (many) "ont" else "a"} peu de ${VelovTexts.unit(filter, 2)} en ce moment"
        val empty = when (filter) {
            VelovFilter.MECHANICAL -> "sans vélo classique"
            VelovFilter.ELECTRIC -> "sans vélo électrique"
            else -> if (many) "vides" else "vide"
        }
        return "$nearer, ${if (many) "risquent" else "risque"} d'être $empty à votre arrivée"
    }

    /** « plus près de votre arrivée, risque d'être pleine vers 10 h » */
    private fun arrivalReason(arrival: Judged, many: Boolean): String {
        val nearer = "plus près de votre arrivée"
        if (model == null) return "$nearer, ${if (many) "ont" else "a"} peu de places en ce moment"
        return "$nearer, ${if (many) "risquent" else "risque"} d'être ${if (many) "pleines" else "pleine"} vers ${timeline.clockAfter(arrival.minutes)}"
    }

    private fun departureDetail(departure: Judged, filter: VelovFilter, later: Boolean): String {
        val walk = VelovDistances.walk(departure.candidate.meters)
        val now = "${VelovTexts.count(departure.present, filter)} en ce moment"
        val outlook = departure.outlook ?: return "$walk · $now"
        val counted = if (later) "${VelovTexts.range(outlook.range, filter)} vers ${timeline.clockAfter(departure.minutes)}" else now
        return "$walk · $counted · ${VelovChance.of(outlook.probability).level.label} d'en trouver un à votre arrivée"
    }

    private fun arrivalDetail(arrival: Judged): String {
        val then = "puis ${VelovDistances.walk(arrival.candidate.meters)}"
        val chance = arrival.chance ?: return "${VelovTexts.count(arrival.present, VelovFilter.STANDS)} en ce moment · $then"
        return "Vers ${timeline.clockAfter(arrival.minutes)} · ${chance.level.label} d'y trouver une place · $then"
    }

    private fun departureOption(judged: Judged, filter: VelovFilter): String {
        val walk = VelovDistances.walk(judged.candidate.meters)
        val count = VelovTexts.count(judged.present, filter)
        return judged.chance?.let { "$walk · $count · ${it.level.label}" } ?: "$walk · $count en ce moment"
    }

    private fun arrivalOption(judged: Judged): String {
        val walk = "${VelovDistances.walk(judged.candidate.meters)} de votre arrivée"
        return judged.chance?.let { "$walk · ${it.level.label} d'y trouver une place" }
            ?: "$walk · ${VelovTexts.count(judged.present, VelovFilter.STANDS)} en ce moment"
    }

    private fun option(judged: Judged, chosen: Boolean, detail: String) = VelovTripOption(judged.station, detail, judged.availability, chosen)

    companion object {
        /** Sans prévision, une station est sûre à partir de trois vélos, ou de trois places. */
        private const val SAFE_COUNT = 3
        private const val MAX_CANDIDATES = 6

        /** En deçà, le vélo ne fait pas gagner de temps : on le dit plutôt que de proposer deux stations. */
        private const val WALK_ONLY_METERS = 700.0

        const val NO_START = "Aucune station Vélo'v ouverte à moins de 600 m de votre départ."
        const val NO_END = "Aucune station Vélo'v ouverte à moins de 600 m de votre arrivée."

        fun walkOnly(meters: Double): String = "Votre arrivée est à ${VelovDistances.walk(meters)} : le vélo ne vous ferait pas gagner de temps."
    }
}
