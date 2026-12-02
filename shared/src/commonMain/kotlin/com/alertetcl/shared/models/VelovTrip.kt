package com.alertetcl.shared.models

import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.fastDistance2D
import kotlin.math.min

/** Une station possible à un bout du trajet, sur la carte et dans la liste de la fiche. */
data class VelovTripOption(
    val station: VelovStation,
    /** « Prendre à Chazette / Lassagne », « Rendre à Part-Dieu / Villette » pour la station retenue, son nom pour les autres. */
    val title: String,
    /** « 4 min à pied · 4 à 9 vélos vers 8 h 10 · probable » */
    val detail: String,
    /** Le texte de son marqueur : le compte du moment ou la fourchette prévue (« 12–22 »). */
    val label: String,
    val availability: AvailabilityColor,
    /** Vrai pour la station retenue. */
    val chosen: Boolean
)

/**
 * Un bout du trajet vu d'ensemble : toutes les stations ouvertes à moins de 600 m du départ, ou de
 * l'arrivée, avec leur état à l'heure où l'on y sera, et une phrase qui en fait le bilan.
 */
data class VelovTripEnd(
    /** « 3 des 5 stations à moins de 600 m de votre départ devraient avoir un vélo quand vous y arriverez à pied. » */
    val summary: String,
    /** Pourquoi les stations plus proches ont été écartées ; null quand la retenue est la plus proche, ou choisie à la main. */
    val note: String?,
    /** Toutes les stations possibles, la retenue d'abord, puis de la plus proche à la plus loin : la carte les montre toutes. */
    val options: List<VelovTripOption>
) {
    val chosen: VelovTripOption get() = options.first()

    /** Ce que la fiche liste : la station retenue et les deux plus proches, celles qu'explique [note]. */
    val listed: List<VelovTripOption> get() = options.take(LISTED)

    private companion object {
        const val LISTED = 3
    }
}

/** Un trajet Vélo'v : où prendre le vélo, où le rendre, et l'heure d'arrivée. */
data class VelovTrip(
    val departure: VelovTripEnd,
    val arrival: VelovTripEnd,
    /** « Arrivée vers 10 h 05 · environ 12 min à vélo, 3,1 km », marche jusqu'à l'arrivée comprise. */
    val timing: String
) {
    fun end(zone: VelovTripZone): VelovTripEnd = if (zone == VelovTripZone.DEPARTURE) departure else arrival
}

/** La réponse à « Où allez-vous ? » : un trajet, ou la phrase qui dit pourquoi il n'y en a pas. */
data class VelovTripPlan(val trip: VelovTrip?, val problem: String?)

/** Ce que la fiche du trajet montre de la carte : la zone du départ ou celle de l'arrivée. */
enum class VelovTripZone {
    DEPARTURE, ARRIVAL;

    /** L'autre bout du trajet, dont la carte ne montre que la station retenue. */
    val other: VelovTripZone get() = if (this == DEPARTURE) ARRIVAL else DEPARTURE
}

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
    const val DEPARTURE = "Départ"
    const val ARRIVAL = "Arrivée"
    const val LEAVE_AT = "Heure de départ"
    const val CLOSE = "Fermer le trajet"

    /** « Depuis votre position », « Depuis Herriot / Maupin » */
    fun from(place: VelovPlace): String =
        if (place.kind == VelovPlaceKind.POSITION) "Depuis votre position" else "Depuis ${place.name}"

    /** Le titre de chaque vue de la fiche : « Départ », « Arrivée ». */
    fun zone(zone: VelovTripZone): String = if (zone == VelovTripZone.DEPARTURE) DEPARTURE else ARRIVAL

    /**
     * Ce que montre le marqueur d'une station de la zone [zone], sur la carte et sur la fiche du trajet :
     * au départ, les vélos que compte le filtre de la carte (le vélo classique pour « Tous » et pour
     * « Places ») ; à l'arrivée, les places.
     */
    fun symbol(zone: VelovTripZone, filter: VelovFilter): VelovFilter = when {
        zone == VelovTripZone.ARRIVAL -> VelovFilter.STANDS
        filter == VelovFilter.ALL || filter == VelovFilter.STANDS -> VelovFilter.MECHANICAL
        else -> filter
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
        val later = startStep > 0
        val start = VelovForecastTimeline.bounded(startStep) * VelovForecast.STEP_MINUTES
        val departures = starts.map { judge(it, start + it.walk, bikes) }
        val departure = departures.firstOrNull { it.station.id == departureId } ?: pick(departures)
        val arrivals = ends.map { judge(it, departure.minutes + ride(departure.station, it.station), VelovFilter.STANDS) }
        val arrival = arrivals.firstOrNull { it.station.id == arrivalId } ?: pick(arrivals)
        if (departure.station.id == arrival.station.id) return VelovTripPlan(null, walkOnly(direct))

        val rideMeters = fastDistance2D(departure.station.coordinate, arrival.station.coordinate)
        val end = arrival.minutes + arrival.candidate.walk
        val endDay = if (timeline.isNextDayAfter(end)) " demain" else ""
        return VelovTripPlan(
            VelovTrip(
                departure = VelovTripEnd(
                    summary = summary(departures, "votre départ", Need.bikes(bikes), "à pied", bikes),
                    note = note(departures, departure, forced = departureId != null) { many -> departureReason(bikes, many) },
                    options = options(departures, departure, "Prendre à") { judged ->
                        departureLine(judged, bikes, later) to departureLabel(judged, later)
                    }
                ),
                arrival = VelovTripEnd(
                    summary = summary(arrivals, "votre arrivée", Need.PLACE, "à vélo", VelovFilter.STANDS),
                    note = note(arrivals, arrival, forced = arrivalId != null) { many -> arrivalReason(arrival, many) },
                    options = options(arrivals, arrival, "Rendre à") { judged ->
                        arrivalLine(judged) to (judged.outlook?.let { VelovTexts.shortRange(it.range) } ?: "${judged.present}")
                    }
                ),
                timing = "Arrivée$endDay vers ${timeline.clockAfter(end)} · environ " +
                    "${VelovDistances.rideMinutes(rideMeters)} min à vélo, ${VelovDistances.ride(rideMeters)}"
            ),
            null
        )
    }

    /** Toutes les stations ouvertes à moins de 600 m, de la plus proche à la plus loin, sans [except]. */
    private fun near(point: LatLng, except: Int?): List<Candidate> = stations
        .filter { it.open && it.id != except }
        .map { Candidate(it, fastDistance2D(point, it.coordinate)) }
        .filter { it.meters < VelovForecastNearby.RADIUS_METERS }
        .sortedBy { it.meters }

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

    /** Les stations d'un bout, la retenue d'abord ; [line] donne la ligne et le texte du marqueur de chacune. */
    private fun options(judged: List<Judged>, chosen: Judged, verb: String, line: (Judged) -> Pair<String, String>): List<VelovTripOption> =
        (listOf(chosen) + judged.filter { it !== chosen }).map {
            val (detail, label) = line(it)
            val isChosen = it === chosen
            VelovTripOption(it.station, if (isChosen) "$verb ${it.station.displayName}" else it.station.displayName, detail, label, it.availability, isChosen)
        }

    /** Ce que l'on cherche à un bout du trajet, au singulier : « un vélo », « une place ». */
    private class Need(val some: String, val none: String) {
        companion object {
            val PLACE = Need("une place", "de place")

            fun bikes(filter: VelovFilter): Need = when (filter) {
                VelovFilter.MECHANICAL -> Need("un vélo classique", "de vélo classique")
                VelovFilter.ELECTRIC -> Need("un vélo électrique", "de vélo électrique")
                else -> Need("un vélo", "de vélo")
            }
        }
    }

    /**
     * Le bilan des stations d'un bout : « 3 des 5 stations à moins de 600 m de votre départ devraient avoir
     * un vélo quand vous y arriverez à pied. » Sans prévision, le compte du moment de ce que [counts]
     * compte : « … ont au moins 3 vélos en ce moment. »
     */
    private fun summary(judged: List<Judged>, end: String, need: Need, way: String, counts: VelovFilter): String {
        val total = judged.size
        val safe = judged.count { it.isSafe }
        val where = "à moins de 600 m de $end"
        val counted = VelovTexts.count(SAFE_COUNT, counts)
        val arriving = "quand vous y arriverez $way"
        val one = if (model != null) "devrait avoir ${need.some} $arriving" else "a au moins $counted en ce moment"
        val many = if (model != null) "devraient avoir ${need.some} $arriving" else "ont au moins $counted en ce moment"
        return when {
            total == 1 && safe == 1 -> "La seule station $where $one."
            total == 1 -> "La seule station $where " +
                (if (model != null) "risque de ne pas avoir ${need.none} $arriving." else "a moins de $counted en ce moment.")
            safe == total -> "Les $total stations $where $many."
            safe == 0 -> "Aucune des $total stations $where " +
                (if (model != null) "n'a de bonnes chances d'avoir ${need.some} $arriving." else "n'a au moins $counted en ce moment.")
            safe == 1 -> "Une des $total stations $where $one."
            else -> "$safe des $total stations $where $many."
        }
    }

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

    /**
     * « 4 min à pied · 6 vélos en ce moment · probable » pour un départ immédiat, « 4 min à pied · 4 à 9
     * vélos vers 20 h 50 · probable » pour un départ plus tard ; sans prévision, le compte du moment seul.
     */
    private fun departureLine(judged: Judged, filter: VelovFilter, later: Boolean): String {
        val walk = VelovDistances.walk(judged.candidate.meters)
        val now = "${VelovTexts.count(judged.present, filter)} en ce moment"
        val outlook = judged.outlook ?: return "$walk · $now"
        val counted = if (later) "${VelovTexts.range(outlook.range, filter)} vers ${timeline.clockAfter(judged.minutes)}" else now
        return "$walk · $counted · ${VelovChance.of(outlook.probability).level.label}"
    }

    /** Le marqueur d'une station de départ : le compte du moment pour un départ immédiat, la fourchette prévue sinon. */
    private fun departureLabel(judged: Judged, later: Boolean): String =
        judged.outlook?.takeIf { later }?.let { VelovTexts.shortRange(it.range) } ?: "${judged.present}"

    /** « 5 min à pied de votre arrivée · 3 à 8 places vers 21 h · quasi sûr » ; sans prévision, le compte du moment. */
    private fun arrivalLine(judged: Judged): String {
        val walk = "${VelovDistances.walk(judged.candidate.meters)} de votre arrivée"
        val outlook = judged.outlook ?: return "$walk · ${VelovTexts.count(judged.present, VelovFilter.STANDS)} en ce moment"
        val chance = VelovChance.of(outlook.probability).level.label
        return "$walk · ${VelovTexts.range(outlook.range, VelovFilter.STANDS)} vers ${timeline.clockAfter(judged.minutes)} · $chance"
    }

    companion object {
        /** Sans prévision, une station est sûre à partir de trois vélos, ou de trois places. */
        private const val SAFE_COUNT = 3

        /** En deçà, le vélo ne fait pas gagner de temps : on le dit plutôt que de proposer deux stations. */
        private const val WALK_ONLY_METERS = 700.0

        const val NO_START = "Aucune station Vélo'v ouverte à moins de 600 m de votre départ."
        const val NO_END = "Aucune station Vélo'v ouverte à moins de 600 m de votre arrivée."

        fun walkOnly(meters: Double): String = "Votre arrivée est à ${VelovDistances.walk(meters)} : le vélo ne vous ferait pas gagner de temps."
    }
}
