package com.alertetcl.shared.models

import com.alertetcl.shared.util.LYON_TIME
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable

/**
 * Fiches horaires théoriques (GTFS SYTRAL découpé par horaires/build_timetables.py).
 * Le format des fichiers est décrit dans horaires/README.md.
 */

/** Clé de fichier d'une ligne : majuscules, lettres et chiffres uniquement (identique au script Python). */
object TimetableKeys {
    fun keyFor(line: String): String = line.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
}

/** Heures des fiches : minutes depuis minuit ; une valeur ≥ 1440 est un passage après minuit. */
object TimetableTime {
    const val MINUTES_PER_DAY = 1440

    /** Heure du changement de journée de service : avant 4 h du matin, on est encore sur la veille. */
    const val SERVICE_DAY_START_HOUR = 4
    const val SERVICE_DAY_START_MINUTES = SERVICE_DAY_START_HOUR * 60

    fun format(minutes: Int): String {
        val m = ((minutes % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
        return "${(m / 60).toString().padStart(2, '0')}:${(m % 60).toString().padStart(2, '0')}"
    }

    fun isAfterMidnight(minutes: Int): Boolean = minutes >= MINUTES_PER_DAY

    /** Journée de service courante (les passages de nuit sont rattachés à la veille). */
    fun serviceDate(now: LocalDateTime): LocalDate =
        if (now.hour < SERVICE_DAY_START_HOUR) now.date.minus(1, DateTimeUnit.DAY) else now.date

    /** Minutes écoulées dans la journée de service courante (après minuit : 1440 + heure). */
    fun serviceMinutes(now: LocalDateTime): Int =
        now.hour * 60 + now.minute + (if (now.hour < SERVICE_DAY_START_HOUR) MINUTES_PER_DAY else 0)

    // Les mêmes à un instant donné : c'est l'heure de Lyon qui compte, pas celle du téléphone.

    private fun local(epochMillis: Long): LocalDateTime = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(LYON_TIME)

    fun serviceDate(epochMillis: Long): LocalDate = serviceDate(local(epochMillis))

    /** Journée de service au format `yyyy-MM-dd`. */
    fun serviceDateIso(epochMillis: Long): String = serviceDate(epochMillis).toString()

    fun serviceMinutes(epochMillis: Long): Int = serviceMinutes(local(epochMillis))

    /** Instant (epoch, secondes) d'une heure de fiche [minutes] de la journée de service [isoDate]. */
    fun epochSeconds(isoDate: String, minutes: Int): Long {
        val date = LocalDate.parse(isoDate).plus(minutes / MINUTES_PER_DAY, DateTimeUnit.DAY)
        val inDay = minutes % MINUTES_PER_DAY
        return LocalDateTime(date.year, date.monthNumber, date.dayOfMonth, inDay / 60, inDay % 60)
            .toInstant(LYON_TIME).epochSeconds
    }

    /** Date `yyyy-MM-dd` décalée de [days] jours. */
    fun addDays(isoDate: String, days: Int): String =
        LocalDate.parse(isoDate).plus(days, DateTimeUnit.DAY).toString()
}

@Serializable
data class TimetableIndex(
    val format: Int = 1,
    val generatedAt: String = "",
    val validFrom: String,
    val validTo: String,
    val lines: List<TimetableLineSummary> = emptyList()
) {
    val validToDate: LocalDate by lazy { LocalDate.parse(validTo) }

    /** Vrai quand les fiches n'ont pas été renouvelées : le jour demandé dépasse le dernier jour couvert. */
    fun isStaleOn(date: LocalDate): Boolean = date > validToDate
    fun isStaleOn(isoDate: String): Boolean = isStaleOn(LocalDate.parse(isoDate))

    fun line(name: String): TimetableLineSummary? {
        val key = TimetableKeys.keyFor(name)
        return lines.firstOrNull { it.key == key }
    }

    /** Terminus de chaque sens des fiches, `"ligne|A"` / `"ligne|R"` → destination affichée. */
    fun termini(): Map<String, String> =
        lines.flatMap { line -> line.directions.filter { it.headsign.isNotBlank() }.map { "${line.line}|${it.dir}" to it.headsign } }.toMap()
}

@Serializable
data class TimetableLineSummary(
    val line: String,
    val key: String,
    val mode: String = "bus",
    /** Couleurs officielles du pictogramme (`#RRGGBB`), vides si le GTFS n'en fournit pas. */
    val color: String = "",
    val textColor: String = "",
    val directions: List<TimetableDirectionSummary> = emptyList()
) {
    /**
     * Le sens d'une carte de la fiche d'un arrêt : [code], celui que sert son quai, sinon celui que désigne [destination]. Null quand elle ne
     * le dit pas : une course qui s'arrête avant le bout de la ligne (le T4 vers « Gare Part-Dieu Villette ») ne nomme aucun des deux.
     */
    fun directionOf(code: String?, destination: String): String? =
        directions.firstOrNull { it.dir == code }?.dir
            ?: directions.singleOrNull { DirectionMatching.namesMatch(it.headsign, destination) }?.dir
            ?: directions.singleOrNull()?.dir
}

@Serializable
data class TimetableDirectionSummary(
    val dir: String,
    val headsign: String,
    val stops: Int = 0,
    val trips: Int = 0
)

@Serializable
data class TimetableStop(val id: Int, val name: String)

/** Arrêt présenté dans la liste d'un sens : un nom, et les indices des quais qui le portent. */
data class TimetableStopGroup(val name: String, val stopIndexes: List<Int>)

/** Passage d'une course à un arrêt donné. */
data class TimetableDeparture(
    /** Minutes depuis minuit de la journée de service (≥ 1440 après minuit). */
    val minutes: Int,
    val tripIndex: Int,
    val stopIndex: Int,
    /** Terminus réel de la course (peut différer de la destination de la ligne : course partielle). */
    val terminus: String,
    /** True si l'arrêt est le dernier de la course (arrivée, pas de départ). */
    val isTerminus: Boolean,
    /** Décalage ajouté aux heures brutes de la course (1440 pour une course de nuit datée du lendemain par le GTFS). */
    val shiftMinutes: Int = 0
) {
    val time: String get() = TimetableTime.format(minutes)
}

/** Un arrêt d'une course avec son heure. [position] : rang dans la course (un arrêt peut revenir sur une boucle). */
data class TimetableCall(val position: Int, val stopIndex: Int, val stop: TimetableStop, val minutes: Int) {
    val time: String get() = TimetableTime.format(minutes)
}

@Serializable
data class LineTimetable(
    val format: Int = 1,
    val line: String,
    val key: String,
    val dir: String,
    val mode: String = "bus",
    val color: String = "",
    val textColor: String = "",
    val headsign: String = "",
    val validFrom: String,
    val validTo: String,
    val stops: List<TimetableStop> = emptyList(),
    val patterns: List<List<Int>> = emptyList(),
    val services: List<List<Int>> = emptyList(),
    val trips: TimetableTrips = TimetableTrips(emptyList())
) {
    val validFromDate: LocalDate by lazy { LocalDate.parse(validFrom) }
    val validToDate: LocalDate by lazy { LocalDate.parse(validTo) }

    /** Position de chaque arrêt dans chaque motif (null si le motif ne le dessert pas). Une boucle finit là d'où elle part : c'est son départ qui compte. */
    private val positionInPattern: List<Map<Int, Int>> by lazy {
        patterns.map { pattern -> pattern.withIndex().reversed().associate { (pos, stopIndex) -> stopIndex to pos } }
    }
    private val serviceDays: List<Set<Int>> by lazy { services.map { it.toSet() } }

    /** Là où finissent les courses de ce sens, terminus partiels compris. */
    private val ends: List<String> by lazy { patterns.map { stops[it.last()].name }.distinct() }

    /** Décalage de [date] par rapport au premier jour couvert, ou null hors période. */
    fun dayOffset(date: LocalDate): Int? {
        val offset = date.toEpochDays() - validFromDate.toEpochDays()
        val last = validToDate.toEpochDays() - validFromDate.toEpochDays()
        return offset.takeIf { it in 0..last }
    }

    fun isValidOn(date: LocalDate): Boolean = dayOffset(date) != null

    /**
     * Arrêts du sens sans doublon : le GTFS distingue les quais d'un même arrêt par des identifiants
     * différents sous le même nom ; on les regroupe, dans l'ordre de première apparition.
     */
    val stopGroups: List<TimetableStopGroup> by lazy {
        val groups = linkedMapOf<String, MutableList<Int>>()
        stops.forEachIndexed { index, stop -> groups.getOrPut(stop.name.trim().lowercase()) { mutableListOf() }.add(index) }
        groups.values.map { indexes -> TimetableStopGroup(stops[indexes.first()].name, indexes) }
    }

    /** Vrai quand la fiche n'a pas été renouvelée : le jour demandé dépasse le dernier jour couvert. */
    fun isStaleOn(date: LocalDate): Boolean = date > validToDate
    fun isStaleOn(isoDate: String): Boolean = isStaleOn(LocalDate.parse(isoDate))

    /** Variante Swift : date au format `yyyy-MM-dd`. */
    fun isValidOn(isoDate: String): Boolean = isValidOn(LocalDate.parse(isoDate))

    /** Variante Swift : identifiants d'arrêts en liste. */
    fun stopIndexesForIds(stopIds: List<Int>, stopName: String?): List<Int> = stopIndexes(stopIds.toSet(), stopName)

    /**
     * Indices des arrêts de cette fiche correspondant à un arrêt physique (un ou plusieurs
     * identifiants GeoServer). Si aucun identifiant ne correspond, on retombe sur le nom.
     */
    fun stopIndexes(stopIds: Set<Int>, stopName: String? = null): List<Int> {
        val byId = stops.indices.filter { stops[it].id in stopIds }
        if (byId.isNotEmpty() || stopName == null) return byId
        return stops.indices.filter { DirectionMatching.sameName(stops[it].name, stopName) }
    }

    /**
     * Vrai quand l'arrêt n'est que le terminus de ce sens : les courses y arrivent, aucune n'en part
     * (un arrêt de départ d'une boucle qui y revient n'est pas concerné). Faux si la fiche ne connaît
     * pas l'arrêt.
     */
    fun isArrivalOnly(stopIndexes: Collection<Int>): Boolean {
        val used = patterns.filter { pattern -> pattern.any { it in stopIndexes } }
        return used.isNotEmpty() && used.none { it.leaves(stopIndexes) }
    }

    /**
     * Une course que TCL annonce à l'arrêt vers [destination] en repart-elle ? Non quand elle y finit : TCL l'annonce comme les autres,
     * mais personne n'y monte. Null quand aucune course de ce sens ne passe ici pour aller là.
     */
    fun leavesFor(destination: String, stopIndexes: Collection<Int>): Boolean? {
        val named = endsNamed(destination)
        val used = patterns.filter { pattern -> stops[pattern.last()].name in named && pattern.any { it in stopIndexes } }
        return if (used.isEmpty()) null else used.any { it.leaves(stopIndexes) }
    }

    /** Une course de ce tracé repart de l'arrêt : il n'en est pas que le terminus. */
    private fun List<Int>.leaves(stopIndexes: Collection<Int>): Boolean = dropLast(1).any { it in stopIndexes }

    /** Les terminus de ce sens que désigne [destination], écrite à la façon de TCL : le même nom, sinon le plus approchant. */
    private fun endsNamed(destination: String): List<String> =
        ends.filter { DirectionMatching.sameName(it, destination) }.ifEmpty { ends.filter { DirectionMatching.namesMatch(it, destination) } }

    /**
     * Vrai quand l'arrêt n'est que le point de départ de ce sens : un véhicule qui y est encore n'a pas
     * commencé sa course. Faux si la fiche ne connaît pas l'arrêt.
     */
    fun isDepartureOnly(stopIndexes: Collection<Int>): Boolean {
        val used = patterns.filter { pattern -> pattern.any { it in stopIndexes } }
        return used.isNotEmpty() && used.all { pattern -> pattern.indices.filter { pattern[it] in stopIndexes }.all { it == 0 } }
    }

    /**
     * Terminus de toutes les courses qui partent de l'arrêt quand il n'y en a qu'un, sinon null : sur une
     * branche (la 121 vers Saint-Germain), c'est lui et non le terminus général du sens qui fait le titre.
     */
    fun terminusFrom(stopIndexes: Collection<Int>): String? =
        patterns.filter { it.leaves(stopIndexes) }
            .map { stops[it.last()].name }
            .distinct()
            .singleOrNull()

    /**
     * Vrai quand [destination] est le terminus d'une autre branche que [terminus] : aucune course qui finit
     * à [terminus] n'y passe (Saint-Germain pour la 121 vers Limonest). Faux pour un terminus partiel
     * desservi en route (Debourg sur le métro B), ou quand la fiche ne connaît pas les deux noms.
     */
    fun isBranch(destination: String, terminus: String): Boolean {
        val destinations = endsNamed(destination)
        val ends = endsNamed(terminus)
        return destinations.isNotEmpty() && ends.isNotEmpty() &&
            patterns.none { pattern -> stops[pattern.last()].name in ends && pattern.any { stops[it].name in destinations } }
    }

    /** Variante Swift : journée de service au format `yyyy-MM-dd`. */
    fun departures(stopIndexes: List<Int>, isoDate: String): List<TimetableDeparture> =
        departures(stopIndexes, LocalDate.parse(isoDate))

    /**
     * Passages aux arrêts [stopIndexes] pour la journée de service [date], triés par heure.
     *
     * Une journée de service court de 4 h du matin au dernier service de la nuit. Le GTFS SYTRAL date
     * les courses de nuit du lendemain calendaire, à 00:xx : elles sont reprises ici avec 1440 minutes
     * de plus (« +1 »), et les courses d'avant 4 h datées du jour même, qui appartiennent à la nuit
     * précédente, sont écartées. Les heures déjà écrites ≥ 1440 (notation 25:00) restent telles quelles.
     */
    fun departures(stopIndexes: Collection<Int>, date: LocalDate): List<TimetableDeparture> {
        if (stopIndexes.isEmpty()) return emptyList()
        val result = ArrayList<TimetableDeparture>()
        dayOffset(date)?.let { offset ->
            collectDepartures(offset, stopIndexes, result) { minutes -> minutes.takeIf { it >= TimetableTime.SERVICE_DAY_START_MINUTES } }
        }
        dayOffset(date.plus(1, DateTimeUnit.DAY))?.let { offset ->
            collectDepartures(offset, stopIndexes, result, shiftMinutes = TimetableTime.MINUTES_PER_DAY) { minutes ->
                minutes.takeIf { it < TimetableTime.SERVICE_DAY_START_MINUTES }?.plus(TimetableTime.MINUTES_PER_DAY)
            }
        }
        result.sortWith(compareBy({ it.minutes }, { it.tripIndex }))
        return result
    }

    /** Ajoute à [result] les passages des courses actives au jour [offset], l'heure passée par [keep] (null = écartée). */
    private inline fun collectDepartures(
        offset: Int,
        stopIndexes: Collection<Int>,
        result: MutableList<TimetableDeparture>,
        shiftMinutes: Int = 0,
        keep: (Int) -> Int?
    ) {
        val runs = BooleanArray(serviceDays.size) { offset in serviceDays[it] }
        for (trip in 0 until trips.size) {
            if (!runs.getOrElse(trips.service(trip)) { false }) continue
            val positions = positionInPattern.getOrNull(trips.pattern(trip)) ?: continue
            val pattern = patterns[trips.pattern(trip)]
            for (stopIndex in stopIndexes) {
                val pos = positions[stopIndex] ?: continue
                val minutes = keep(trips.time(trip, pos)) ?: continue
                result.add(
                    TimetableDeparture(
                        minutes = minutes,
                        tripIndex = trip,
                        stopIndex = stopIndex,
                        terminus = stops[pattern.last()].name,
                        isTerminus = pos == pattern.lastIndex,
                        shiftMinutes = shiftMinutes
                    )
                )
            }
        }
    }

    /**
     * Heure de départ, à son premier arrêt, de la course qui fait le passage [departure] (même journée de
     * service). Une coupure annoncée « dès 21 h 20 » vaut pour les départs des terminus : une course partie
     * avant roule jusqu'au bout.
     */
    fun tripStartMinutes(departure: TimetableDeparture): Int {
        val trip = departure.tripIndex
        val pos = positionInPattern[trips.pattern(trip)][departure.stopIndex] ?: return departure.minutes
        return departure.minutes - (trips.time(trip, pos) - trips.time(trip, 0))
    }

    /** Tous les arrêts d'une course avec leurs heures, dans l'ordre de passage. */
    fun calls(tripIndex: Int): List<TimetableCall> = calls(tripIndex, 0)

    /** Variante avec le décalage d'une course de nuit ([TimetableDeparture.shiftMinutes]) : ses heures passent en « +1 ». */
    fun calls(tripIndex: Int, shiftMinutes: Int): List<TimetableCall> {
        if (tripIndex !in 0 until trips.size) return emptyList()
        val pattern = patterns.getOrNull(trips.pattern(tripIndex)) ?: return emptyList()
        return pattern.mapIndexed { pos, stopIndex -> TimetableCall(pos, stopIndex, stops[stopIndex], trips.time(tripIndex, pos) + shiftMinutes) }
    }

    companion object {
        /**
         * Des deux sens d'une ligne, celui dont une course passe à l'arrêt pour aller à [destination], de préférence une qui en repart :
         * à un quai qui sert les deux, c'est ce qui dit le sens d'une course plus courte que la ligne. Null quand aucun ne la connaît.
         */
        fun goingTo(destination: String, directions: List<LineTimetable>, stopIds: List<Int>, stopName: String): LineTimetable? {
            val known = directions.mapNotNull { direction ->
                direction.leavesFor(destination, direction.stopIndexes(stopIds.toSet(), stopName))?.let { leaves -> direction to leaves }
            }
            return (known.firstOrNull { (_, leaves) -> leaves } ?: known.firstOrNull())?.first
        }
    }
}

/** Textes des fiches horaires, identiques sur les deux plateformes. */
object TimetableTexts {
    /** Avertissement quand les fiches n'ont pas pu être renouvelées ; [validToLong] est la date en toutes lettres. */
    fun staleNotice(validToLong: String): String =
        "Ces horaires ne sont plus à jour : ils étaient valables jusqu'au $validToLong. " +
            "Les nouvelles fiches n'ont pas encore pu être chargées ; fiez-vous aux prochains passages affichés à l'arrêt."

    /** Quand la ligne n'a pas de fiche horaire, ou qu'aucune ne connaît cette destination. */
    fun unpublished(line: String, destination: String): String = "Aucune fiche horaire n'est publiée pour la ligne $line vers $destination."
}
