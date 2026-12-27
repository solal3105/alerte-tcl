package com.alertetcl.shared.models

/** Ce que montre la fiche d'un arrêt : les sens de ses lignes, ou la raison pour laquelle elle n'en montre aucun. */
class StopSheet internal constructor(val rows: List<StopRow>, val notice: StopNotice?) {
    /** Une carte par ligne : celles que l'usager suit d'abord, puis les autres, dans l'ordre des modes. */
    fun lines(followed: List<String>): List<StopLine> =
        rows.groupBy { it.group.line }.map { (line, rows) -> StopLine(line, rows) }.sortedBy { it.line !in followed }

    companion object {
        /** À partir de ce nombre de lignes, la fiche les rappelle en haut : on y trouve la sienne sans tout parcourir. */
        const val LINES_WITH_SHORTCUTS = 4
    }
}

/** Une ligne à un arrêt, avec tous ses sens. */
class StopLine internal constructor(val line: String, val rows: List<StopRow>) {
    /** La coupure qui touche tous ses sens : elle ne se dit qu'une fois, au bas de la carte. */
    fun cut(cuts: List<NetworkCuts.StopCut>): NetworkCuts.StopCut? = rows.map { it.notice(cuts) }.distinct().singleOrNull()

    /** Celle qui n'en touche qu'un, à dire sous ce sens. */
    fun cut(row: StopRow, cuts: List<NetworkCuts.StopCut>): NetworkCuts.StopCut? = row.notice(cuts).takeIf { cut(cuts) == null }

    private fun StopRow.notice(cuts: List<NetworkCuts.StopCut>) = NetworkCuts.noticeFor(cuts, line, group.directionCode)
}

/** Ce que la fiche d'un arrêt écrit quand elle n'a aucun sens à montrer. */
enum class StopNotice(val title: String, val detail: String? = null) {
    LOADING("Chargement des passages…"),
    FAILED("Impossible de charger les passages."),
    ARRIVAL_ONLY("Quai d'arrivée", "C'est un terminus : on y descend, on n'y monte pas."),
    NONE_ANNOUNCED(PassageTexts.NONE_ANNOUNCED)
}

/** Un sens d'une ligne à un arrêt, tel que sa fiche le montre. */
class StopRow internal constructor(
    val group: PassageGroup,
    /** Ce qui s'écrit quand il n'a aucun passage à montrer. */
    val noPassage: String,
    private val direction: StopDirection?,
    private val vehicles: List<Vehicle>
) {
    /** Les véhicules en route vers l'arrêt, cherchés pour les seules cartes à l'écran. */
    private var approaching: List<ApproachingVehicle>? = null

    /** Ses passages à cet instant ; les horaires prévus pendant une des coupures [cuts] sont retirés. */
    fun board(cuts: List<NetworkCuts.StopCut>, nowEpochMs: Long): LineBoard = StopBoard.board(
        group = group,
        approaching = approaching ?: direction?.approaching(vehicles, nowEpochMs).orEmpty().also { approaching = it },
        timetable = direction?.timetable,
        stopIndexes = direction?.stopIndexes.orEmpty(),
        nowEpochMs = nowEpochMs,
        cutWindows = NetworkCuts.windowsAt(cuts, group.line, group.directionCode)
    )
}

/** Un sens dont la fiche horaire a répondu. [timetable] manque quand la ligne n'en a pas, ou que le réseau ne l'a pas donnée ([hasFailed]). */
internal class StopDirection(
    val timetable: LineTimetable?, private val stopIds: List<Int>, private val stopName: String, val hasFailed: Boolean = false
) {
    /** La place de l'arrêt dans cette fiche. */
    val stopIndexes: List<Int> = timetable?.stopIndexes(stopIds.toSet(), stopName).orEmpty()

    /** Les courses ne font qu'arriver ici : personne n'y monte. */
    val isArrivalOnly: Boolean = timetable?.isArrivalOnly(stopIndexes) == true

    /** Par destination annoncée, si la course finit ici. */
    private val ending = mutableMapOf<String, Boolean>()

    /** Une course annoncée vers [destination] finit ici, au milieu d'autres qui en repartent ou non : personne n'y monte. */
    fun endsHere(destination: String): Boolean = ending.getOrPut(destination) { timetable?.leavesFor(destination, stopIndexes) == false }

    fun approaching(vehicles: List<Vehicle>, nowEpochMs: Long): List<ApproachingVehicle> =
        timetable?.let { StopApproach.approaching(vehicles, it, stopIds, stopName, nowEpochMs) }.orEmpty()
}

/**
 * La fiche d'un arrêt pendant que tout arrive. Ses quais, les bouts de ligne et la fiche horaire de chaque sens répondent chacun de leur
 * côté, dans n'importe quel ordre, et les quais de nouveau toutes les trente secondes : les deux plateformes demandent, rapportent les
 * réponses, et montrent [sheet]. [dessertes] : id de quai → desserte (« B:A,C12:R »).
 */
class StopSheetAnswers(private val stopName: String, private val dessertes: Map<Int, String>) {
    private val stopIds = dessertes.keys.toList()

    /** Les derniers passages reçus de chaque quai. */
    private val passages = mutableMapOf<Int, List<Passage>>()

    /** Les quais qui n'ont pas pu répondre la dernière fois. */
    private val silent = mutableSetOf<Int>()
    private var termini: Map<String, String>? = null

    /** Les sens dont la fiche horaire a répondu, par [PassageGroup.key], comme [asked] et [failed]. */
    private val directions = mutableMapOf<String, StopDirection>()
    private val asked = mutableSetOf<String>()
    private val failed = mutableSetOf<String>()

    /** Le sens des courses que ni leur quai ni leur destination ne disent, lu dans leur fiche horaire. */
    private val learned = mutableMapOf<String, String>()

    /** Les véhicules du réseau, par clé de fiche horaire. */
    private var vehicles = emptyMap<String, List<Vehicle>>()

    /** Un groupe par ligne et par sens, refait seulement quand un passage ou un bout de ligne a changé. */
    private var groups: List<PassageGroup>? = null

    /** Avant de redemander les passages : les fiches horaires que le réseau n'a pas données se redemandent aussi. */
    fun startRefresh() {
        asked -= failed
        failed.clear()
    }

    /** « Réessayer » : la fiche dit de nouveau qu'elle charge, jusqu'aux prochaines réponses. */
    fun retry() {
        silent.clear()
        termini = termini?.ifEmpty { null }
        directions.values.removeAll { it.hasFailed }
        startRefresh()
    }

    /** [received] manque quand le quai n'a pas pu répondre : ses derniers passages restent, ils avancent avec l'heure. */
    fun quayAnswered(stopId: Int, received: List<Passage>?) {
        if (received == null) {
            silent += stopId
            return
        }
        silent -= stopId
        if (passages.put(stopId, received) != received) groups = null
    }

    /**
     * Les bouts de ligne (« ligne|A » ou « ligne|R » → terminus), demandés avec les quais. [received] est vide quand le réseau ne les a
     * pas donnés, et parfois incomplet : ceux qu'on connaît restent.
     */
    fun terminiAnswered(received: Map<String, String>) {
        val known = termini.orEmpty() + received
        if (known != termini) groups = null
        termini = known
    }

    /**
     * Les sens dont il faut demander la fiche horaire maintenant : chacun une fois, puis de nouveau à chaque rafraîchissement tant que le
     * réseau ne l'a pas donnée. Un sens que son quai ne donne pas attend les bouts de ligne, sans quoi on lirait parfois la fiche de l'autre.
     */
    fun timetablesToAsk(): List<PassageGroup> {
        val missing = groups().filter { it.key !in asked && (it.directionCode != null || termini != null) }
        asked += missing.map { it.key }
        return missing
    }

    /**
     * [timetable] manque quand la ligne n'a pas de fiche horaire. Celle d'une course au sens inconnu, plus courte que sa ligne à un quai qui
     * sert les deux sens, dit lequel est le sien : elle rejoint sa carte.
     */
    fun timetableAnswered(key: String, timetable: LineTimetable?) {
        directions[key] = StopDirection(timetable, stopIds, stopName)
        if (timetable != null && groups().any { it.key == key && it.directionCode == null }) {
            learned[key] = timetable.dir
            groups = null
        }
    }

    fun timetableFailed(key: String) {
        failed += key
        directions[key] = StopDirection(null, stopIds, stopName, hasFailed = true)
    }

    /** De nouvelles positions : elles disent où est le véhicule de chaque passage. */
    fun vehiclesMoved(vehicles: List<Vehicle>) {
        this.vehicles = vehicles.groupBy { TimetableKeys.keyFor(it.lineName) }
    }

    /**
     * La première carte qui a quelque chose à dire ouvre la fiche, un passage annoncé ou, dès qu'un quai a répondu, des horaires prévus : la
     * nuit, un quai qui tarde ne les retient pas. Les autres cartes suivent, chacune à sa place.
     */
    fun sheet(): StopSheet {
        val groups = groups().map(::leaving)
        val shown = groups.filter(::isShown)
        val pending = stopIds.filter { it !in passages && it !in silent }
        val notice = when {
            groups.any { it.passages.isNotEmpty() } -> null
            pending.size < stopIds.size && shown.any { directions[it.key]?.timetable != null } -> null
            termini == null || pending.isNotEmpty() || groups.any { it.key !in directions } -> StopNotice.LOADING
            // Sans les bouts de ligne, rien ne dit quels sens passent ici
            silent.isNotEmpty() || termini?.isEmpty() == true -> StopNotice.FAILED
            shown.isNotEmpty() -> if (shown.all { directions[it.key]?.hasFailed == true }) StopNotice.FAILED else null
            groups.isNotEmpty() -> StopNotice.ARRIVAL_ONLY
            else -> StopNotice.NONE_ANNOUNCED
        }
        return StopSheet(if (notice == null) shown.map { row(it, pending) } else emptyList(), notice)
    }

    /** [pending] : les quais qui n'ont encore rien répondu. */
    private fun row(group: PassageGroup, pending: List<Int>): StopRow {
        val direction = directions[group.key]
        return StopRow(
            group = group,
            // Rien ne dit qu'aucun passage ne vient tant que son quai ou sa fiche horaire n'a pas répondu
            noPassage = when {
                direction == null || group.stopId in pending -> PassageTexts.READING_TIMETABLE
                direction.timetable != null -> PassageTexts.NONE_PLANNED
                group.stopId in silent || direction.hasFailed -> StopNotice.FAILED.title
                else -> PassageTexts.NONE_ANNOUNCED
            },
            direction = direction,
            vehicles = vehicles[TimetableKeys.keyFor(group.line)].orEmpty()
        )
    }

    /**
     * Le sens sans les courses qui finissent ici, que TCL annonce comme les autres. Tant que sa fiche horaire n'est pas lue, leur
     * destination, au nom de l'arrêt, les laisse deviner : mieux vaut un passage qui vient un instant plus tard qu'un passage qui s'en va.
     */
    private fun leaving(group: PassageGroup): PassageGroup {
        val direction = directions[group.key]
        return group.copy(passages = group.passages.filterNot { direction?.endsHere(it.direction) ?: DirectionMatching.namesMatch(it.direction, stopName) })
    }

    /** Un sens qui ne fait qu'arriver ici n'est pas montré, et son terminus le laisse deviner de la même façon. */
    private fun isShown(group: PassageGroup): Boolean {
        val direction = directions[group.key]
        return when {
            group.passages.isNotEmpty() -> true
            direction == null -> !DirectionMatching.namesMatch(group.terminus, stopName)
            else -> !direction.isArrivalOnly
        }
    }

    private fun groups(): List<PassageGroup> = groups
        ?: StopPassages.group(passages.values.flatten().sortedBy { it.heurepassage }, dessertes, termini.orEmpty(), learned).also { groups = it }
}
