package com.alertetcl.shared.models

import com.alertetcl.shared.geo.fastDistance2D

/**
 * La feuille « Lignes et horaires » de la carte Transport, la même sur iOS et Android : l'état de chaque
 * ligne (son signe et la phrase qui le dit), la capsule de la carte, « Mes lignes », la recherche d'une
 * ligne ou d'un arrêt et la grille de toutes les lignes. Les coupures annoncées sont dans [NetworkCuts].
 * Règles dans DESIGN.md (« Lignes et horaires ») ; les vues ne font que dessiner ce que rendent ces fonctions.
 */
object LinesHub {
    /** Badges montrés dans la capsule de la carte avant « +N ». */
    private const val CAPSULE_BADGES = 3
    private const val MAX_STOP_RESULTS = 6
    private const val MAX_LINE_RESULTS = 12

    /** Deux quais de même nom plus proches que cela sont au même endroit : ceux d'un même lieu vont jusqu'à 400 mètres l'un de l'autre. */
    private const val SAME_PLACE_METERS = 500.0

    // ── État d'une ligne ─────────────────────────────────────────────────────

    data class LineState(
        val line: String,
        /** « Métro C », « Bus C13 ». */
        val name: String,
        /** Le signe de sa coupure (`NetworkCuts.sign`) ; null quand rien n'est annoncé. */
        val sign: NetworkCuts.Sign?,
        /** « Ne circule pas », « En partie coupé », « Perturbé », « Circule normalement ». */
        val status: String,
        /** Phrase de « Mes lignes » : « Ne circule pas sur toute la ligne, jusqu'au 30 mars inclus. » */
        val text: String,
        /** Faux quand les alertes de TCL ne sont pas arrivées ([TrafficNews.isKnown]) : autre chose peut toucher la ligne. */
        val isKnown: Boolean
    ) {
        /** Quelque chose la perturbe en ce moment ; une coupure de plus tard dans la journée ne compte pas. */
        val isDisrupted: Boolean get() = sign != null && sign != NetworkCuts.Sign.LATER
    }

    /**
     * État de la ligne [line] : sa coupure en cours la plus grave, sinon une alerte TCL en cours que la lecture
     * des coupures n'a pas su lire, sinon la coupure de plus tard dans la journée, sinon « Circule normalement »,
     * ce qui ne s'écrit que si les alertes de TCL sont arrivées.
     */
    fun state(file: NetworkCutsFile?, news: TrafficNews, line: String, nowEpoch: Long): LineState {
        val isKnown = news.isKnown(nowEpoch)
        fun says(sign: NetworkCuts.Sign?, status: String, text: String) = LineState(line, NetworkCuts.lineName(line), sign, status, text, isKnown)
        val fresh = file != null && NetworkCuts.isFresh(file, nowEpoch)
        val timed = if (file == null || !fresh) emptyList() else NetworkCuts.all(file)
            .filter { it.ligne.equals(line, ignoreCase = true) }
            .mapNotNull { cut -> NetworkCuts.timing(cut, nowEpoch)?.takeIf { it.phase != NetworkCuts.Phase.UPCOMING }?.let { cut to it } }
        val now = timed.filter { it.second.phase == NetworkCuts.Phase.NOW }.sortedWith(
            compareBy({ NetworkCuts.sign(it.first, it.second).ordinal }, { !it.first.wholeLine }, { it.second.window.end ?: Long.MAX_VALUE })
        )
        now.firstOrNull()?.let { (cut, timing) ->
            val sign = NetworkCuts.sign(cut, timing)
            val others = now.size - 1
            val more = if (others > 0) " Il y a aussi $others autre${plural(others)} perturbation${plural(others)} sur la ligne." else ""
            return says(sign, NetworkCuts.status(cut, sign), NetworkCuts.cutSentence(cut, nowEpoch) + more)
        }
        // Une alerte que la lecture a placée à d'autres heures (le métro D coupé le soir) n'en dit pas plus.
        val readIds = if (file != null && fresh) NetworkCuts.all(file).map { it.id }.toSet() else emptySet()
        val unread = news.alerts.filter { concerns(it, line) && it.isOngoing(nowEpoch) && it.severity != AlertSeverity.INFO && it.id !in readIds }
        unread.minByOrNull { it.severity.sortOrder }?.let { alert ->
            return says(NetworkCuts.Sign.DISRUPTED, "Perturbé", alertSentence(alert))
        }
        timed.firstOrNull { it.second.phase == NetworkCuts.Phase.LATER_TODAY }?.let { (cut, _) ->
            val sentence = NetworkCuts.cutSentence(cut, nowEpoch)
            return if (isKnown) says(NetworkCuts.Sign.LATER, NORMAL, "$NORMAL. $sentence") else says(NetworkCuts.Sign.LATER, UNKNOWN, sentence)
        }
        return if (isKnown) says(null, NORMAL, "$NORMAL.") else says(null, UNKNOWN, "$UNKNOWN : $NO_NEWS")
    }

    private const val NORMAL = "Circule normalement"
    private const val UNKNOWN = "Trafic inconnu pour l'instant"
    private const val NO_NEWS = "les informations de TCL ne sont pas arrivées."

    /** Signe de chaque ligne touchée (clé : nom en majuscules), pour la grille et la recherche. */
    fun signs(file: NetworkCutsFile?, news: TrafficNews, nowEpoch: Long): Map<String, NetworkCuts.Sign> {
        val lines = (file?.let { NetworkCuts.all(it).map { cut -> cut.ligne } }.orEmpty() + news.alerts.map { lineOf(it) })
            .distinctBy { it.uppercase() }
        return lines.mapNotNull { line -> state(file, news, line, nowEpoch).sign?.let { line.uppercase() to it } }.toMap()
    }

    /** Phrase sous l'état en haut de la page d'une ligne, quand aucune coupure n'y est en cours (elles ont leur bloc). */
    fun calmText(state: LineState): String = when {
        state.sign == NetworkCuts.Sign.DISRUPTED -> state.text
        !state.isKnown -> NO_NEWS.replaceFirstChar { it.uppercase() }
        else -> "Aucune perturbation en ce moment."
    }

    /** Ce que dit « À venir » quand il n'y a rien à y mettre, sous les [blocks] de la page ; null quand l'application n'en sait rien. */
    fun nothingAhead(state: LineState, blocks: List<NetworkCuts.LineBlock>): String? = when {
        !state.isKnown -> null
        blocks.any { it.phase != NetworkCuts.Phase.NOW } -> "TCL n'a rien annoncé d'autre pour cette ligne."
        else -> "TCL n'a rien annoncé pour cette ligne."
    }

    /** Alertes de TCL de la page d'une ligne, hors simples informations : en cours, puis à venir. */
    data class LineAlerts(val ongoing: List<TCLAlert>, val upcoming: List<TCLAlert>)

    /**
     * Alertes de TCL à montrer sur la page de la ligne [line] : celles que la lecture des coupures a déjà
     * placées ([shownIds], dans leur bloc avec leur message) n'y sont pas une seconde fois.
     */
    fun lineAlerts(alerts: List<TCLAlert>, line: String, shownIds: Set<String>, nowEpoch: Long): LineAlerts {
        val mine = alerts.filter { concerns(it, line) && it.severity != AlertSeverity.INFO && it.id !in shownIds }
        return LineAlerts(
            ongoing = mine.filter { it.isOngoing(nowEpoch) }.sortedBy { it.severity.sortOrder },
            upcoming = mine.filter { it.isUpcoming(nowEpoch) }.sortedBy { it.debutEpoch ?: Long.MAX_VALUE }
        )
    }

    /** Sous-titre d'un sens dans « Horaires » de la page d'une ligne. */
    fun directionNote(state: LineState, direction: TimetableDirectionSummary): String =
        if (state.status == NetworkCuts.WHOLE_LINE_STOPPED) "Aucun passage tant que la ligne est coupée"
        else "${direction.stops} arrêt${plural(direction.stops)}"

    /** Les lignes suivies (la cloche), sous leur nom affiché : un abonnement porte le code commercial et le code client. */
    fun followed(subscriptions: Map<String, LineSubscription>, lines: List<TransportLine>): List<String> =
        LineSubscriptions.subscribedLines(subscriptions, lines).map { it.displayName }.distinctBy { it.uppercase() }

    /** « Mes lignes » : les lignes suivies, les plus touchées d'abord, puis dans l'ordre du réseau. */
    fun myLines(file: NetworkCutsFile?, news: TrafficNews, followed: List<String>, nowEpoch: Long): List<LineState> {
        val states = sortLines(followed.distinctBy { it.uppercase() }).map { state(file, news, it, nowEpoch) }
        return states.sortedBy { it.sign?.ordinal ?: NetworkCuts.Sign.entries.size }
    }

    /**
     * « Mes lignes » rangée en peu de place : chaque ligne qui a quelque chose à dire (coupée, perturbée,
     * coupée plus tard dans la journée) garde sa rangée et sa phrase ; celles qui circulent normalement
     * tiennent toutes dans une seule rangée de badges, sous [calmText]. [isKnown] est faux quand l'application
     * ne sait pas comment elles circulent, et [calmText] le dit.
     */
    data class MyLinesSummary(val touched: List<LineState>, val calm: List<String>, val calmText: String?, val isKnown: Boolean)

    fun myLinesSummary(myLines: List<LineState>): MyLinesSummary {
        val (calm, touched) = myLines.partition { it.sign == null }
        val isKnown = calm.all { it.isKnown }
        val text = when {
            calm.isEmpty() -> null
            !isKnown && touched.isEmpty() -> calm.first().text
            !isKnown && calm.size == 1 -> "Pour l'autre ligne, $NO_NEWS"
            !isKnown -> "Pour les autres lignes, $NO_NEWS"
            touched.isEmpty() && calm.size == 1 -> "Votre ligne circule normalement."
            touched.isEmpty() -> "Toutes vos lignes circulent normalement."
            calm.size == 1 -> "L'autre ligne circule normalement."
            else -> "Les autres lignes circulent normalement."
        }
        return MyLinesSummary(touched, calm.map { it.line }, text, isKnown)
    }

    /** Une ligne suivie touchée, dans la capsule de la carte. */
    data class CapsuleBadge(val line: String, val sign: NetworkCuts.Sign)

    /** La capsule « Lignes et horaires » : jusqu'à trois lignes suivies touchées, puis « +N ». */
    data class Capsule(val badges: List<CapsuleBadge>, val more: Int)

    fun capsule(myLines: List<LineState>): Capsule {
        val touched = myLines.mapNotNull { state -> state.sign?.let { CapsuleBadge(state.line, it) } }
        return Capsule(touched.take(CAPSULE_BADGES), (touched.size - CAPSULE_BADGES).coerceAtLeast(0))
    }

    /** Ligne d'une alerte TCL, celle de sa page : son nom client (« C » pour le métro), sinon son code. */
    fun lineOf(alert: TCLAlert): String = alert.ligneCli.ifEmpty { alert.ligneCom }

    private fun concerns(alert: TCLAlert, line: String): Boolean =
        lineOf(alert).equals(line, ignoreCase = true) || alert.ligneCom.equals(line, ignoreCase = true)

    /** Première phrase du message de TCL, qui dit d'habitude ce qui se passe ; le titre s'il n'y a pas de message. */
    private fun alertSentence(alert: TCLAlert): String {
        val first = Regex("[^.!?]+[.!?]*").find(alert.message)?.value?.trim()?.takeIf { it.length >= 12 }
        val text = (first ?: alert.titre.trim()).trimEnd('-', ' ', '.')
        return "D'après TCL : $text."
    }

    private fun plural(n: Int): String = if (n > 1) "s" else ""

    // ── Toutes les lignes ────────────────────────────────────────────────────

    /** Les lignes dans l'ordre du réseau : métro, funiculaire, tram, trambus, lignes C, bus ; C9 avant C10. */
    fun sortLines(lines: List<String>): List<String> = lines.sortedWith(LINE_ORDER)

    private val LINE_ORDER: Comparator<String> = compareBy(
        { TransportMode.detectFromLine(it).sortOrder },
        { it.takeWhile { c -> !c.isDigit() }.uppercase() },
        { it.dropWhile { c -> !c.isDigit() }.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 },
        { it.uppercase() }
    )

    /** Une famille de lignes et le véhicule dessiné devant son titre. */
    data class LineSection(val title: String, val vehicle: VehicleModel, val lines: List<String>)

    /** La grille « Toutes les lignes », par familles, d'après l'index des fiches horaires. */
    fun sections(index: TimetableIndex): List<LineSection> {
        val shown = index.lines.filter { TransitStop.isDisplayedLine(it.line) }
        fun section(title: String, vehicle: VehicleModel, keep: (TimetableLineSummary) -> Boolean) =
            LineSection(title, vehicle, sortLines(shown.filter(keep).map { it.line }))
        val named = setOf("metro", "funicular", "tram", "trambus", "ferry")
        return listOf(
            section("Métro et funiculaire", VehicleModel.METRO) { it.mode == "metro" || it.mode == "funicular" },
            section("Tram", VehicleModel.TRAM) { it.mode == "tram" },
            section("Trambus", VehicleModel.TRAMBUS) { it.mode == "trambus" },
            section("Lignes C", VehicleModel.TROLLEYBUS) { it.mode !in named && isCLine(it.line) },
            section("Bus", VehicleModel.BUS) { it.mode !in named && !isCLine(it.line) },
            section("Navette fluviale", VehicleModel.NAVIGONE) { it.mode == "ferry" }
        ).filter { it.lines.isNotEmpty() }
    }

    private fun isCLine(line: String): Boolean = line.length >= 2 && line[0].uppercaseChar() == 'C' && line[1].isDigit()

    /** « Hôtel de Ville L. Pradel ↔ Cuire ». */
    fun termini(line: TimetableLineSummary): String = line.directions.map { it.headsign }.distinct().joinToString(" ↔ ")

    // ── Recherche ────────────────────────────────────────────────────────────

    /** Un arrêt qu'on peut chercher : le lieu entier, avec tous ses quais et toutes ses lignes. C'est lui que sa fiche montre. */
    class SearchStop internal constructor(val place: MergedStop, internal val normalized: String)

    /**
     * Les arrêts de la carte prêts à chercher, à préparer une fois : un seul par lieu. La commune ne le dit pas, « Grange Blanche »
     * et « Charpennes » sont chacune sur deux ; le nom et la distance, si.
     */
    fun searchableStops(stops: List<MergedStop>): List<SearchStop> =
        stops.groupBy { DirectionMatching.normalize(it.nom) }.flatMap { (name, namesakes) ->
            val places = namesakes.fold(emptyList<List<MergedStop>>()) { places, stop ->
                val (here, elsewhere) = places.partition { place -> place.any { fastDistance2D(it.coordinate, stop.coordinate) < SAME_PLACE_METERS } }
                elsewhere + listOf(here.flatten() + stop)
            }
            places.map { SearchStop(it.singleOrNull() ?: place(it), name) }
        }

    /** Le lieu que forment ces arrêts, celui qui a le plus de lignes d'abord. */
    private fun place(parts: List<MergedStop>): MergedStop {
        val main = parts.maxBy { it.allLines.size }
        val quays = main.stops + (parts - main).flatMap { it.stops }
        return MergedStop(
            id = main.id,
            nom = main.nom,
            latitude = quays.sumOf { it.latitude } / quays.size,
            longitude = quays.sumOf { it.longitude } / quays.size,
            stops = quays,
            allLines = sortLines(parts.flatMap { it.allLines }.distinct())
        )
    }

    data class SearchResults(val stops: List<SearchStop>, val lines: List<TimetableLineSummary>) {
        val isEmpty: Boolean get() = stops.isEmpty() && lines.isEmpty()
    }

    /** Ce qu'on lit quand la recherche ne trouve rien. Les guillemets restent collés à la saisie en fin de ligne. */
    fun nothingFound(query: String): String = "Aucune ligne ni aucun arrêt ne correspond à «\u00A0${query.trim()}\u00A0»."

    /**
     * « Ligne, arrêt ou terminus » : les lignes dont le nom commence par la saisie ou dont un terminus la
     * contient, et les arrêts dont le nom la contient, sans tenir compte des accents ni de la ponctuation.
     */
    fun search(query: String, lines: List<TimetableLineSummary>, stops: List<SearchStop>): SearchResults {
        val wanted = DirectionMatching.normalize(query)
        if (wanted.isEmpty()) return SearchResults(emptyList(), emptyList())
        val foundLines = lines.filter { TransitStop.isDisplayedLine(it.line) }.mapNotNull { line ->
            val name = DirectionMatching.normalize(line.line)
            val rank = when {
                name == wanted -> 0
                name.startsWith(wanted) -> 1
                line.directions.any { DirectionMatching.normalize(it.headsign).contains(wanted) } -> 2
                else -> return@mapNotNull null
            }
            rank to line
        }.sortedWith(compareBy<Pair<Int, TimetableLineSummary>> { it.first }.thenBy(LINE_ORDER) { it.second.line })
        val foundStops = stops.mapNotNull { stop ->
            val rank = when {
                stop.normalized.startsWith(wanted) -> 0
                stop.normalized.contains(wanted) -> 1
                else -> return@mapNotNull null
            }
            rank to stop
        }.sortedWith(compareBy({ it.first }, { -it.second.place.allLines.size }, { it.second.place.nom }))
        return SearchResults(foundStops.take(MAX_STOP_RESULTS).map { it.second }, foundLines.take(MAX_LINE_RESULTS).map { it.second })
    }
}
