package com.alertetcl.shared.models

import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.LinePath
import com.alertetcl.shared.geo.fastDistance2D
import com.alertetcl.shared.util.parseIsoEpoch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos

/**
 * Ce que l'application montre des coupures du réseau ([NetworkCutsFile]), le même sur iOS et Android :
 * l'état de chaque coupure à un instant, le dessin de la carte, les arrêts touchés, les blocs de la page
 * d'une ligne et la page « Coupures annoncées » de « Lignes et horaires » ([LinesHub]). Règles dans
 * DESIGN.md (« Coupures du réseau »). Les vues ne recalculent rien : elles dessinent ce que ces fonctions rendent.
 */
object NetworkCuts {
    const val TIME_ZONE = "Europe/Paris"

    /** Au-delà, la lecture des alertes ne tourne plus : mieux vaut ne rien montrer qu'une coupure peut-être levée. */
    const val MAX_AGE_SECONDS = 6 * 3600L

    /** État d'une ligne arrêtée de bout en bout. */
    const val WHOLE_LINE_STOPPED = "Ne circule pas"

    /** Un arrêt de la coupure et un arrêt de la carte sont le même lieu : même nom à cette distance, ou tout près. */
    private const val SAME_NAME_METERS = 400.0
    private const val SAME_PLACE_METERS = 60.0

    /** Une heure de fin avant 4 h du matin est la fin du service de la veille. */
    private const val SERVICE_END_HOUR = 4
    /** Une fenêtre qui commence avant 6 h commence avec le service : « toute la journée ». */
    private const val SERVICE_START_LATEST_HOUR = 6

    fun isFresh(file: NetworkCutsFile, nowEpoch: Long): Boolean =
        parseIsoEpoch(file.genere)?.let { nowEpoch - it <= MAX_AGE_SECONDS } ?: false

    /** Toutes les coupures du fichier, placées ou non, hors lignes scolaires. */
    fun all(file: NetworkCutsFile): List<NetworkCut> =
        (file.coupures + file.nonPlacees).filter { TransitStop.isDisplayedLine(it.ligne) }


    // ── État à un instant ────────────────────────────────────────────────────

    enum class Phase {
        /** Coupé en ce moment. */
        NOW,
        /** Coupé plus tard dans la journée (à partir de minuit le jour même). */
        LATER_TODAY,
        /** Coupé un autre jour. */
        UPCOMING
    }

    /** État d'une coupure : [window] est la fenêtre en cours ([Phase.NOW]) ou la prochaine. */
    data class Timing(val phase: Phase, val window: CutWindow)

    fun timing(cut: NetworkCut, nowEpoch: Long): Timing? {
        val remaining = cut.epochWindows.filter { it.end == null || it.end > nowEpoch }
        remaining.firstOrNull { it.contains(nowEpoch) }?.let { return Timing(Phase.NOW, it) }
        val next = remaining.firstOrNull { it.start > nowEpoch } ?: return null
        val sameDay = local(next.start).date == local(nowEpoch).date
        return Timing(if (sameDay) Phase.LATER_TODAY else Phase.UPCOMING, next)
    }

    /** Fenêtres encore à venir ou en cours. */
    fun remainingWindows(cut: NetworkCut, nowEpoch: Long): List<CutWindow> =
        cut.epochWindows.filter { it.end == null || it.end > nowEpoch }

    // ── Signe ────────────────────────────────────────────────────────────────

    /** Signe d'une coupure dans « Lignes et horaires » et la page de la ligne, du plus grave au moins grave (l'ordre sert au tri). */
    enum class Sign {
        /** Ne circule pas en ce moment : rond rouge barré. */
        STOPPED,
        /** Perturbé en ce moment sans qu'on sache où ou quand exactement : rond orange « ! ». */
        DISRUPTED,
        /** Coupé plus tard dans la journée : rond orange à l'horloge. */
        LATER
    }

    /**
     * Signe d'une coupure à son [timing] : coupé maintenant, perturbé (heures, lieu ou tronçon que la
     * lecture ne sait pas dire, ou seulement des arrêts fermés), ou coupé plus tard dans la journée.
     */
    fun sign(cut: NetworkCut, timing: Timing): Sign = when {
        timing.phase != Phase.NOW -> Sign.LATER
        cut.partialTimes || !cut.placed || (cut.traces.isEmpty() && !cut.wholeLine) -> Sign.DISRUPTED
        else -> Sign.STOPPED
    }

    /** Mot d'état d'une ligne coupée maintenant, selon son signe : « Ne circule pas », « En partie coupé », « Perturbé ». */
    fun status(cut: NetworkCut, sign: Sign): String = when {
        sign == Sign.STOPPED && cut.wholeLine -> WHOLE_LINE_STOPPED
        sign == Sign.STOPPED -> "En partie coupé"
        else -> "Perturbé"
    }

    // ── Carte ────────────────────────────────────────────────────────────────

    /**
     * Une coupure que la carte dessine en ce moment : la ligne passe en pointillés à sa couleur, entière
     * ([wholeLine]) ou le long de ses tronçons coupés dans les deux sens ([drawnLine]).
     */
    data class MapCut(val cut: NetworkCut) {
        val line: String get() = cut.ligne
        /** Toute la ligne est arrêtée, dans les deux sens. */
        val wholeLine: Boolean get() = cut.wholeLine && cut.directions.size != 1
        /**
         * Ses tronçons coupent les deux sens : un même tronçon pour les deux, ou un par sens (une boucle de
         * terminus, où chaque sens a ses rues, est alors coupée en entier). Coupé dans un seul sens, un tronçon
         * ne se dessine pas : la ligne y passe encore, et les deux sens ont souvent le même tracé.
         */
        val bothWays: Boolean get() = cut.traces.any { it.bothDirections } || cut.traces.map { it.direction }.toSet().size > 1
    }

    /**
     * Ce que la carte dessine maintenant : seulement ce qui ne roule pas à cette minute, à des heures que TCL
     * a dites, et dont on sait où. Ne se dessinent pas : une coupure plus tard ou un autre jour, à des heures
     * que TCL ne précise pas, une alerte que la lecture n'a pas su placer, des arrêts seuls fermés (ils
     * gardent leur marque, [stopMark]) et un tronçon coupé dans un seul sens (la ligne y passe encore).
     */
    fun mapCuts(file: NetworkCutsFile?, nowEpoch: Long): List<MapCut> {
        if (file == null || !isFresh(file, nowEpoch)) return emptyList()
        return file.coupures.filter { cut ->
            TransitStop.isDisplayedLine(cut.ligne) && !cut.partialTimes && timing(cut, nowEpoch)?.phase == Phase.NOW
        }.mapNotNull(::mapCut)
    }

    /** Aperçu d'une coupure annoncée, pour la carte « comme elle sera ». */
    fun previewCut(cut: NetworkCut, nowEpoch: Long): MapCut? =
        if (remainingWindows(cut, nowEpoch).isEmpty()) null else mapCut(cut)

    private fun mapCut(cut: NetworkCut): MapCut? =
        MapCut(cut).takeIf { it.wholeLine || it.bothWays }

    /** Ce que la carte dessine d'une ligne : des traits pleins, et des pointillés là où elle ne roule pas. */
    class DrawnLine(val solid: List<LinePath>, val dotted: List<LinePath>)

    /** Le dessin de [line] selon ses coupures [cuts] en cours. */
    fun drawnLine(line: NetworkLine, cuts: List<MapCut>): DrawnLine {
        if (cuts.isEmpty()) return DrawnLine(line.paths, emptyList())
        val (dotted, solid) = linePieces(line.paths.map { it.points }, cuts).flatten().filter { it.points.size >= 2 }.partition { it.cut }
        return DrawnLine(solid.map { LinePath.of(it.points) }, dotted.map { LinePath.of(it.points) })
    }

    /** Un morceau du tracé d'une ligne sur la carte : plein, ou en pointillés là où elle ne roule pas. */
    internal data class RoutePiece(val points: List<LatLng>, val cut: Boolean)

    /** Un point du tracé de la ligne est sur un tronçon coupé à moins de cette distance (les deux viennent du GeoServer). */
    private const val ON_CUT_METERS = 25.0
    /** Écart entre deux points examinés le long du tracé. */
    private const val ROUTE_STEP_METERS = 15.0
    /** Un morceau plus court prend l'aspect de ses voisins : un croisement n'est pas une coupure, un petit écart n'en interrompt pas une. */
    private const val MIN_PIECE_METERS = 60.0
    /** Deux tracés d'une même ligne plus proches se superposent sur la carte (l'aller et le retour sur la même voie). */
    private const val SAME_TRACK_METERS = 20.0

    /**
     * Les tracés [routes] d'une ligne (un par sens, souvent le même chemin parcouru à l'envers), chacun en
     * morceaux pleins et en pointillés comme le fait [routePieces]. Là où deux tracés en pointillés se
     * superposent, seul le premier les garde : deux suites de points qui partent de bouts opposés se
     * décaleraient et se fondraient en tirets. Une ligne sans coupure garde ses tracés entiers.
     */
    internal fun linePieces(routes: List<List<LatLng>>, cuts: List<MapCut>): List<List<RoutePiece>> {
        val dotted = mutableListOf<Zone>()
        return routes.map { route ->
            val pieces = routePieces(route, cuts).flatMap { piece ->
                if (!piece.cut || dotted.isEmpty()) listOf(piece) else uncovered(piece.points, dotted)
            }
            dotted += pieces.filter { it.cut && it.points.size >= 2 }.map { Zone(it.points, SAME_TRACK_METERS) }
            pieces
        }
    }

    /** Les parties en pointillés de [points] qu'aucune des [zones] ne couvre déjà ; les bouts trop courts tombent. */
    private fun uncovered(points: List<LatLng>, zones: List<Zone>): List<RoutePiece> {
        val dense = densify(points)
        val covered = dense.map { p -> zones.any { it.near(p) } }
        val out = mutableListOf<RoutePiece>()
        var start = -1
        var length = 0.0
        for (i in 0 until dense.size - 1) {
            if (covered[i] && covered[i + 1]) {
                if (start >= 0 && length >= MIN_PIECE_METERS) out += RoutePiece(dense.subList(start, i + 1), cut = true)
                start = -1
                continue
            }
            if (start < 0) { start = i; length = 0.0 }
            length += fastDistance2D(dense[i], dense[i + 1])
        }
        if (start >= 0 && length >= MIN_PIECE_METERS) out += RoutePiece(dense.subList(start, dense.size), cut = true)
        return out
    }

    /**
     * Le tracé [route] d'une ligne, en morceaux pleins et en pointillés selon ses coupures [cuts] en cours :
     * tout en pointillés quand la ligne entière est arrêtée, sinon le long de ses tronçons coupés dans les deux
     * sens ([MapCut.bothWays]). Un seul morceau plein quand rien ne la coupe.
     */
    internal fun routePieces(route: List<LatLng>, cuts: List<MapCut>): List<RoutePiece> {
        if (route.size < 2 || cuts.isEmpty()) return listOf(RoutePiece(route, cut = false))
        if (cuts.any { it.wholeLine }) return listOf(RoutePiece(route, cut = true))
        val zones = cuts.filter { it.bothWays }.flatMap { it.cut.traces }.filter { it.points.size >= 2 }.map { Zone(it.points, ON_CUT_METERS) }
        val points = densify(route)
        val onCut = points.map { p -> zones.any { it.near(p) } }
        val runs = mutableListOf<Run>()
        for (i in 0 until points.size - 1) {
            val cut = onCut[i] && onCut[i + 1]
            val length = fastDistance2D(points[i], points[i + 1])
            val last = runs.lastOrNull()
            if (last != null && last.cut == cut) { last.end = i + 1; last.length += length } else runs += Run(cut, i, i + 1, length)
        }
        if (runs.none { it.cut }) return listOf(RoutePiece(route, cut = false))
        // Les morceaux trop courts prennent l'aspect de leurs voisins, puis les voisins pareils se rejoignent.
        val smoothed = mutableListOf<Run>()
        for (run in runs) {
            val cut = if (runs.size > 1 && run.length < MIN_PIECE_METERS) !run.cut else run.cut
            val last = smoothed.lastOrNull()
            if (last != null && last.cut == cut) { last.end = run.end; last.length += run.length } else smoothed += Run(cut, run.start, run.end, run.length)
        }
        return smoothed.map { RoutePiece(points.subList(it.start, it.end + 1), it.cut) }
    }

    private class Run(val cut: Boolean, val start: Int, var end: Int, var length: Double)

    /** Les abords, à [reach] mètres, d'un tracé, et son rectangle élargi pour écarter vite les points loin de lui. */
    private class Zone(private val points: List<LatLng>, private val reach: Double) {
        private val margin = reach / 111_000.0 * 2
        private val minLat = points.minOf { it.latitude } - margin
        private val maxLat = points.maxOf { it.latitude } + margin
        private val minLon = points.minOf { it.longitude } - margin
        private val maxLon = points.maxOf { it.longitude } + margin

        fun near(p: LatLng): Boolean {
            if (p.latitude < minLat || p.latitude > maxLat || p.longitude < minLon || p.longitude > maxLon) return false
            val kx = 111_320.0 * cos(p.latitude * PI / 180)
            val ky = 110_540.0
            for (i in 1 until points.size) {
                val ax = (points[i - 1].longitude - p.longitude) * kx; val ay = (points[i - 1].latitude - p.latitude) * ky
                val bx = (points[i].longitude - p.longitude) * kx; val by = (points[i].latitude - p.latitude) * ky
                val dx = bx - ax; val dy = by - ay
                val lengthSquared = dx * dx + dy * dy
                val t = if (lengthSquared == 0.0) 0.0 else (-(ax * dx + ay * dy) / lengthSquared).coerceIn(0.0, 1.0)
                val x = ax + t * dx; val y = ay + t * dy
                if (x * x + y * y <= reach * reach) return true
            }
            return false
        }
    }

    /** Le tracé avec un point au moins tous les [ROUTE_STEP_METERS]. */
    private fun densify(route: List<LatLng>): List<LatLng> {
        val out = mutableListOf(route.first())
        for (i in 1 until route.size) {
            val a = route[i - 1]; val b = route[i]
            val steps = ceil(fastDistance2D(a, b) / ROUTE_STEP_METERS).toInt().coerceAtLeast(1)
            for (k in 1..steps) {
                val f = k.toDouble() / steps
                out += LatLng(a.latitude + (b.latitude - a.latitude) * f, a.longitude + (b.longitude - a.longitude) * f)
            }
        }
        return out
    }

    /**
     * Ce que la coupure fait à sa ligne, sans nommer la ligne : « Ne circule pas de X à Y, jusqu'à 20 h. »,
     * « Ce soir, dès 21 h 20, ne circulera pas de X à Y. ». Sert à « Mes lignes ».
     */
    fun cutSentence(cut: NetworkCut, nowEpoch: Long): String {
        val shape = shape(cut)
        val timing = timing(cut, nowEpoch)
        val text = when {
            timing == null -> capitalize(shape.short)
            timing.phase != Phase.NOW -> "${capitalize(whenText(remainingWindows(cut, nowEpoch), timing, nowEpoch))}, ${shape.future}"
            cut.partialTimes -> "${capitalize(shape.present)} à certaines heures, ${untilText(timing.window.end, nowEpoch)}"
            else -> "${capitalize(shape.present)}, ${untilText(timing.window.end, nowEpoch)}"
        }
        return "$text."
    }

    // ── Arrêts ───────────────────────────────────────────────────────────────

    /** Une ligne coupée à un arrêt. [direction] : « A » ou « R » quand un seul sens est touché, null pour les deux. */
    data class StopCut(val cut: NetworkCut, val line: String, val direction: String?, val timing: Timing) {
        fun appliesTo(directionCode: String?): Boolean = direction == null || directionCode == null || direction == directionCode
        fun isFor(line: String, directionCode: String?): Boolean = this.line.equals(line, ignoreCase = true) && appliesTo(directionCode)
    }

    /**
     * Coupures, en cours ou plus tard aujourd'hui, des lignes [lines] à l'arrêt [name] situé en [position].
     * Une ligne entière coupée l'est à tous ses arrêts, même quand TCL ne les cite pas.
     */
    fun stopCuts(file: NetworkCutsFile?, name: String, position: LatLng, lines: List<String>, nowEpoch: Long): List<StopCut> {
        if (file == null || !isFresh(file, nowEpoch)) return emptyList()
        val normalized = DirectionMatching.normalize(name)
        return all(file).mapNotNull { cut ->
            val line = lines.firstOrNull { it.equals(cut.ligne, ignoreCase = true) } ?: return@mapNotNull null
            val timing = timing(cut, nowEpoch)?.takeIf { it.phase != Phase.UPCOMING } ?: return@mapNotNull null
            if (cut.wholeLine) return@mapNotNull StopCut(cut, line, cut.directions.singleOrNull(), timing)
            val here = cut.stops.filter { stop ->
                val distance = fastDistance2D(stop.coordinate, position)
                distance <= SAME_PLACE_METERS || (distance <= SAME_NAME_METERS && DirectionMatching.normalize(stop.name) == normalized)
            }
            if (here.isEmpty()) return@mapNotNull null
            // Un arrêt n'est publié qu'une fois par lieu : le sens ne se lit que sur la coupure entière.
            StopCut(cut, line, cut.directions.singleOrNull(), timing)
        }
    }

    enum class StopMark { NONE, SOME_LINES, ALL_LINES }

    /** Marque d'un arrêt sur la carte : badge rouge si une de ses lignes ne passe plus, gris barré si plus aucune. */
    fun stopMark(cuts: List<StopCut>, lines: List<String>): StopMark {
        val now = cuts.filter { it.timing.phase == Phase.NOW && !it.cut.partialTimes }
        if (now.isEmpty()) return StopMark.NONE
        val fullyCut = now.filter { it.direction == null }.map { it.line.uppercase() }.toSet()
        return if (lines.isNotEmpty() && lines.all { it.uppercase() in fullyCut }) StopMark.ALL_LINES else StopMark.SOME_LINES
    }

    /** Fenêtres où la ligne [line] ne passe pas à l'arrêt dans le sens [directionCode] : les horaires prévus y sont retirés. */
    fun windowsAt(cuts: List<StopCut>, line: String, directionCode: String?): List<CutWindow> =
        cuts.filter { it.isFor(line, directionCode) && !it.cut.partialTimes }.map { it.timing.window }

    /** La coupure à dire sur la carte de passages de la ligne [line] dans le sens [directionCode]. */
    fun noticeFor(cuts: List<StopCut>, line: String, directionCode: String?): StopCut? =
        cuts.filter { it.isFor(line, directionCode) }.minByOrNull { it.timing.window.start }

    /** Phrase de la fiche d'arrêt pour une ligne coupée ici, dans le sens d'une carte de passages. */
    fun stopNotice(stopCut: StopCut, nowEpoch: Long): String {
        val subject = subject(stopCut.cut)
        val towards = stopCut.direction?.let { stopCut.cut.destinations[it] }?.let { " vers $it" }.orEmpty()
        val window = stopCut.timing.window
        return when {
            stopCut.cut.partialTimes -> "$subject ne passe pas ici$towards à certaines heures, ${untilText(window.end, nowEpoch)}. Les horaires prévus peuvent être faux."
            stopCut.timing.phase == Phase.NOW -> "$subject ne passe pas ici$towards, ${untilText(window.end, nowEpoch)}."
            else -> "$subject est coupé ici$towards ${dayPart(window.start)} dès ${hour(window.start)}. Les horaires s'arrêtent au dernier passage avant la coupure."
        }
    }

    // ── Fiche de ligne ───────────────────────────────────────────────────────

    /** Un arrêt du schéma de la ligne : [cut] barré, [gapAfter] des arrêts omis jusqu'au suivant. */
    data class DiagramStop(val name: String, val cut: Boolean, val bound: Boolean, val gapAfter: Boolean, val cutAfter: Boolean)

    data class LineBlock(
        val cut: NetworkCut,
        val phase: Phase,
        /** Phrase principale : ce qui ne roule pas, et quand si ce n'est pas maintenant. */
        val headline: String,
        /** Jusqu'à quand, ou ce qui roule en attendant. */
        val detail: String?,
        /** Écart signalé dans les dates de TCL. */
        val note: String?,
        /** Schéma de la ligne, vide quand seuls des arrêts sont fermés. */
        val diagram: List<DiagramStop>,
        /** Son signe, celui de son badge dans « Lignes et horaires ». */
        val sign: Sign,
        /** Titre du bloc quand la coupure est en cours : « Ne circule pas », « En partie coupé », « Perturbé ». */
        val status: String?
    )

    /** Blocs de la fiche d'une ligne : ses coupures en cours, puis la prochaine annoncée. */
    fun lineBlocks(file: NetworkCutsFile?, line: String, nowEpoch: Long): List<LineBlock> {
        if (file == null || !isFresh(file, nowEpoch)) return emptyList()
        val timed = all(file).filter { it.ligne.equals(line, ignoreCase = true) }
            .mapNotNull { cut -> timing(cut, nowEpoch)?.let { cut to it } }
            .sortedBy { it.second.window.start }
        val now = timed.filter { it.second.phase == Phase.NOW }
        val next = timed.firstOrNull { it.second.phase != Phase.NOW }
        return (now + listOfNotNull(next)).map { (cut, timing) -> lineBlock(cut, timing, nowEpoch, runningNow = now.isEmpty()) }
    }

    private fun lineBlock(cut: NetworkCut, timing: Timing, nowEpoch: Long, runningNow: Boolean): LineBlock {
        val sign = sign(cut, timing)
        val subject = subject(cut)
        val shape = shape(cut)
        val window = timing.window
        val headline: String
        val detail: String?
        if (timing.phase == Phase.NOW) {
            headline = "$subject ${shape.present}."
            detail = if (cut.partialTimes) "À certaines heures que TCL ne précise pas, ${untilText(window.end, nowEpoch)}."
                else "${capitalize(untilText(window.end, nowEpoch))}."
        } else {
            headline = "${whenTitle(cut, timing, nowEpoch)}, ${subject.replaceFirstChar { it.lowercase() }} ${shape.future}."
            detail = if (runningNow) "En ce moment, il circule sur toute la ligne." else null
        }
        return LineBlock(
            cut = cut,
            phase = timing.phase,
            headline = headline,
            detail = detail,
            note = if (cut.conflictingDates) "Le titre de l'alerte de TCL cite d'autres jours que ses dates officielles, qui sont celles indiquées ici." else null,
            diagram = diagram(cut),
            sign = sign,
            status = if (timing.phase == Phase.NOW) status(cut, sign) else null
        )
    }

    /** Bandeau de l'aperçu d'une coupure annoncée sur la carte : « Lundi 23 et mardi 24 novembre, dès 21 h 20 ». */
    fun previewTitle(cut: NetworkCut, nowEpoch: Long): String? {
        val timing = timing(cut, nowEpoch) ?: return null
        return whenTitle(cut, timing, nowEpoch)
    }

    private fun whenTitle(cut: NetworkCut, timing: Timing, nowEpoch: Long): String =
        capitalize(whenText(remainingWindows(cut, nowEpoch), timing, nowEpoch))

    // ── Lignes et horaires : coupures annoncées ──────────────────────────────

    /**
     * Une carte de la page « Coupures annoncées » : une ou plusieurs lignes coupées au même moment pour
     * la même cause (une manifestation, des travaux), regroupées comme TCL les annonce.
     */
    data class UpcomingCard(
        val cuts: List<NetworkCut>,
        /** Lignes de la carte, sans doublon, dans l'ordre du réseau. */
        val lines: List<String>,
        /** Une des lignes suivies est touchée. */
        val mine: Boolean,
        /** « Dès 21 h 20 », « De 20 h à 6 h », « Toute la journée », « Du vendredi 4 au lundi 7 décembre inclus ». */
        val time: String,
        /** Ce qui ne roulera pas, quand la carte n'a qu'une ligne : « Le métro D ne circulera pas de X à Y. » */
        val detail: String?,
        /** La cause telle que TCL l'écrit : « Une manifestation aura lieu à Lyon 3eme et 7eme. » */
        val cause: String?
    )

    data class UpcomingDay(
        /** Puce du jour : « Ce soir », « Aujourd'hui », « Demain », « Jeudi 3 ». */
        val label: String,
        /** « Jeudi 3 décembre ». */
        val title: String,
        /** Une des lignes suivies est touchée ce jour-là. */
        val mine: Boolean,
        /** Les lignes suivies d'abord, puis par heure de début. */
        val cards: List<UpcomingCard>
    )

    /** Jours couverts par la page « Coupures annoncées », aujourd'hui compris. */
    private const val UPCOMING_DAYS = 21
    private const val DAY_SECONDS = 86_400L

    /**
     * Ce que TCL a déjà publié pour plus tard, jour par jour. Ce qui est coupé en ce moment n'y est pas :
     * c'est sur la carte. Une coupure de plusieurs jours paraît à chacun de ses jours ; une coupure de nuit
     * (« de 20 h à 6 h ») au jour où elle commence. [followed] : les lignes suivies, mises en avant.
     */
    fun upcomingDays(file: NetworkCutsFile?, followed: List<String>, nowEpoch: Long): List<UpcomingDay> {
        if (file == null || !isFresh(file, nowEpoch)) return emptyList()
        val today = serviceDate(nowEpoch)
        val horizon = today.plus(UPCOMING_DAYS - 1, DateTimeUnit.DAY)
        val mine = followed.map { it.uppercase() }.toSet()
        data class Entry(val day: LocalDate, val cut: NetworkCut, val window: CutWindow, val time: String)
        val entries = all(file).flatMap { cut ->
            cut.epochWindows.filter { it.start > nowEpoch }.flatMap { window ->
                val time = windowTime(cut, window, nowEpoch)
                windowDays(window, horizon).map { Entry(it, cut, window, time) }
            }
        }
        return entries.groupBy { it.day }.toList().sortedBy { it.first }.map { (day, dayEntries) ->
            val cards = dayEntries
                .groupBy { "${cause(it.cut)?.let(DirectionMatching::normalize) ?: "ligne ${it.cut.ligne.uppercase()}"}|${it.time}" }
                .values.map { group ->
                    val cuts = group.map { it.cut }.distinctBy { it.id }
                    val lines = LinesHub.sortLines(cuts.map { it.ligne }.distinctBy { it.uppercase() })
                    val first = cuts.first()
                    UpcomingCard(
                        cuts = cuts,
                        lines = lines,
                        mine = lines.any { it.uppercase() in mine },
                        time = group.first().time,
                        detail = if (lines.size == 1) "${subject(first)} ${shape(first).future}." else null,
                        cause = cause(first)
                    ) to group.minOf { it.window.start }
                }
                .sortedWith(compareBy({ !it.first.mine }, { it.second }))
                .map { it.first }
            val evening = dayEntries.all { local(it.window.start).hour >= 18 || local(it.window.start).hour < SERVICE_END_HOUR }
            val label = when (day) {
                today -> if (evening) "Ce soir" else "Aujourd'hui"
                today.plus(1, DateTimeUnit.DAY) -> "Demain"
                else -> capitalize("${WEEKDAYS[day.dayOfWeek.isoDayNumber - 1]} ${dayNumber(day)}")
            }
            UpcomingDay(label, capitalize("${WEEKDAYS[day.dayOfWeek.isoDayNumber - 1]} ${dayMonth(day)}"), cards.any { it.mine }, cards)
        }
    }

    /** Sous-titre de la rangée « Coupures annoncées » : « Ce soir et les jours suivants, dont 1 sur vos lignes ». */
    fun upcomingSummary(days: List<UpcomingDay>): String? {
        val first = days.firstOrNull() ?: return null
        val start = if (days.size > 1) "${first.label} et les jours suivants" else first.label
        val mine = days.flatMap { day -> day.cards.filter { it.mine }.flatMap { it.cuts } }.distinctBy { it.id }.size
        return if (mine > 0) "$start, dont $mine sur vos lignes" else start
    }

    /** Jours de service où la fenêtre s'applique, jusqu'à [horizon] : un seul pour une coupure de moins de 24 heures. */
    private fun windowDays(window: CutWindow, horizon: LocalDate): List<LocalDate> {
        val first = serviceDate(window.start)
        val end = window.end
        val last = if (end != null && end - window.start < DAY_SECONDS) first else end?.let { minOf(serviceDate(it - 1), horizon) } ?: horizon
        val days = mutableListOf<LocalDate>()
        var day = first
        while (day <= last && day <= horizon) {
            days += day
            day = day.plus(1, DateTimeUnit.DAY)
        }
        return days
    }

    /** Heure d'une fenêtre sur la page « Coupures annoncées ». */
    private fun windowTime(cut: NetworkCut, window: CutWindow, nowEpoch: Long): String {
        if (cut.partialTimes) return "À certaines heures"
        val end = window.end
        val fromService = startsWithService(window.start)
        if (end != null && end - window.start < DAY_SECONDS) {
            val toService = endsWithService(end)
            return when {
                fromService && toService -> "Toute la journée"
                fromService -> "Jusqu'à ${hour(end)}"
                toService -> "Dès ${hour(window.start)}"
                else -> "De ${hour(window.start)} à ${hour(end)}"
            }
        }
        val startDay = serviceDate(window.start)
        val startHour = if (fromService) "" else " à ${hour(window.start)}"
        if (end == null) return "À partir ${dayPhrase(startDay, nowEpoch, withDe = true, tomorrowByName = false)}$startHour, sans date de fin annoncée"
        val endDay = serviceDate(end - 1)
        val from = "Du ${dayPhrase(startDay, nowEpoch, withMonth = endDay.monthNumber != startDay.monthNumber, tomorrowByName = false)}$startHour"
        return "$from au ${dayPhrase(endDay, nowEpoch, tomorrowByName = false)}${if (endsWithService(end)) " inclus" else " à ${hour(end)}"}"
    }

    // ── Cause ────────────────────────────────────────────────────────────────

    /** Débuts des phrases où TCL dit pourquoi : la même phrase revient dans les alertes de toutes les lignes d'un évènement. */
    private val CAUSE_STARTS = listOf(
        "une manifestation", "un événement", "un évènement", "des travaux", "une panne", "un stationnement",
        "un accident", "un incident", "une rue est fermée", "une intervention", "un marché", "une fête", "un spectacle"
    )
    private val BECAUSE = Regex("^en raison (?:de la |de l'|de l’|du |des |de |d'|d’)([^,.]+)", RegexOption.IGNORE_CASE)

    /** La cause d'une coupure telle que TCL l'écrit (« Des travaux sont en cours rue Baraban. »), ou null. */
    fun cause(cut: NetworkCut): String? {
        val sentences = Regex("[^.!?]+[.!?]*").findAll(cut.message).map { it.value.trim() }.filter { it.isNotEmpty() }.toList()
        sentences.firstOrNull { sentence -> CAUSE_STARTS.any { sentence.lowercase().startsWith(it) } }
            ?.let { return it.trimEnd('.', ' ') + "." }
        return sentences.firstNotNullOfOrNull { BECAUSE.find(it)?.groupValues?.get(1)?.trim() }?.let { "${capitalize(it)}." }
    }

    // ── Phrases ──────────────────────────────────────────────────────────────

    /** « Le métro B », « Le tram T3 », « Le bus 38 ». */
    fun subject(cut: NetworkCut): String {
        val name = lineName(cut.ligne)
        return when {
            cut.ligne.equals("RX", ignoreCase = true) -> "Le $name"
            name.startsWith("Navette") -> "La ${name.replaceFirstChar { it.lowercase() }}"
            else -> "Le ${name.replaceFirstChar { it.lowercase() }}"
        }
    }

    /** Nom d'une ligne pour un titre : « Métro C », « Tram T3 », « Trambus TB11 », « Bus C9 », « Rhônexpress ». */
    fun lineName(line: String): String {
        val upper = line.uppercase()
        if (upper == "RX") return "Rhônexpress"
        val noun = when {
            upper.startsWith("TB") -> "Trambus"
            upper.length >= 2 && upper[0] == 'T' && upper.drop(1).all { it.isDigit() } -> "Tram"
            else -> when (TransportMode.detectFromLine(line)) {
                TransportMode.METRO -> "Métro"
                TransportMode.FUNICULAR -> "Funiculaire"
                TransportMode.TRAMWAY -> "Tram"
                TransportMode.NAVIGONE -> "Navette"
                TransportMode.BUS_C, TransportMode.BUS -> "Bus"
            }
        }
        return "$noun $line"
    }

    private data class Shape(val present: String, val future: String, val short: String)

    private fun shape(cut: NetworkCut): Shape {
        if (cut.wholeLine) return Shape("ne circule pas sur toute la ligne", "ne circulera pas", "ne circule pas")
        // TCL annonce l'arrêt sans que la lecture sache où : on n'en dit pas plus que l'alerte, affichée dessous.
        if (!cut.placed) return Shape("ne circule pas partout", "ne circulera pas partout", "ne circule pas partout")
        val direction = cut.directions.singleOrNull()
        val towards = direction?.let { cut.destinations[it] }?.let { " vers $it" }.orEmpty()
        if (cut.traces.isEmpty()) {
            val names = cut.stops.map { it.name }.distinct()
            val list = if (names.size <= 3) joinNames(names) else "${names.size} de ses arrêts"
            return Shape("ne dessert pas $list$towards", "ne desservira pas $list$towards", "ne dessert pas $list$towards")
        }
        val (from, to, between) = section(cut)
        val span = if (between) "entre $from et $to" else "de $from à $to"
        return Shape("ne circule pas $span$towards", "ne circulera pas $span$towards", "coupé $span$towards")
    }

    /** Bornes du tronçon coupé : deux arrêts desservis qui l'encadrent, ou un arrêt desservi et le bout de la coupure. */
    private fun section(cut: NetworkCut): Triple<String, String, Boolean> {
        val bounds = cut.bounds.distinctBy { it.name }
        if (bounds.size >= 2) return Triple(bounds[0].name, bounds[1].name, true)
        val stops = cut.stops.distinctBy { it.name }
        val bound = bounds.firstOrNull()
        if (bound == null || stops.isEmpty()) return Triple(stops.firstOrNull()?.name ?: cut.ligne, stops.lastOrNull()?.name ?: cut.ligne, false)
        val farthest = stops.maxBy { fastDistance2D(it.coordinate, bound.coordinate) }
        return Triple(bound.name, farthest.name, false)
    }

    private fun diagram(cut: NetworkCut): List<DiagramStop> {
        if (cut.traces.isEmpty() && !cut.wholeLine) return emptyList()
        val direction = cut.traces.firstOrNull()?.direction ?: cut.stops.firstOrNull()?.direction ?: return emptyList()
        val stops = cut.stops.filter { it.direction == direction }.distinctBy { it.name }
        if (cut.wholeLine) {
            if (stops.isEmpty()) return emptyList()
            val picks = listOf(stops.first(), stops[stops.size / 2], stops.last()).distinctBy { it.name }
            return picks.mapIndexed { i, s -> DiagramStop(s.name, cut = true, bound = false, gapAfter = i < picks.lastIndex, cutAfter = i < picks.lastIndex) }
        }
        val bounds = cut.bounds.filter { it.direction == direction }.ifEmpty { cut.bounds }.distinctBy { it.name }
        if (stops.isEmpty() || bounds.isEmpty()) return emptyList()
        val origin = cut.destinations[opposite(direction)]
        val destination = cut.destinations[direction]
        if (bounds.size >= 2) {
            return listOfNotNull(
                origin?.let { DiagramStop(it, cut = false, bound = false, gapAfter = true, cutAfter = false) },
                DiagramStop(bounds[0].name, cut = false, bound = true, gapAfter = false, cutAfter = true),
                DiagramStop(stops.first().name, cut = true, bound = false, gapAfter = stops.size > 1, cutAfter = true),
                DiagramStop(bounds[1].name, cut = false, bound = true, gapAfter = destination != null, cutAfter = false),
                destination?.let { DiagramStop(it, cut = false, bound = false, gapAfter = false, cutAfter = false) }
            ).distinctBy { it.name }
        }
        val bound = bounds[0]
        val boundFirst = fastDistance2D(bound.coordinate, stops.first().coordinate) <= fastDistance2D(bound.coordinate, stops.last().coordinate)
        val cutStops = listOf(stops.first(), stops.last()).distinctBy { it.name }
        val nodes = if (boundFirst) {
            listOfNotNull(origin?.let { DiagramStop(it, cut = false, bound = false, gapAfter = true, cutAfter = false) }) +
                DiagramStop(bound.name, cut = false, bound = true, gapAfter = false, cutAfter = true) +
                cutStops.mapIndexed { i, s -> DiagramStop(s.name, cut = true, bound = false, gapAfter = i < cutStops.lastIndex, cutAfter = i < cutStops.lastIndex) }
        } else {
            cutStops.mapIndexed { i, s -> DiagramStop(s.name, cut = true, bound = false, gapAfter = i < cutStops.lastIndex, cutAfter = true) } +
                DiagramStop(bound.name, cut = false, bound = true, gapAfter = destination != null, cutAfter = false) +
                listOfNotNull(destination?.let { DiagramStop(it, cut = false, bound = false, gapAfter = false, cutAfter = false) })
        }
        return nodes.distinctBy { it.name }
    }

    /** « Ce soir, dès 21 h 20 », « Lundi 23 et mardi 24 novembre, dès 21 h 20 », « À partir du lundi 23 novembre ». */
    private fun whenText(windows: List<CutWindow>, timing: Timing, nowEpoch: Long): String {
        val first = timing.window
        if (spansDays(first)) {
            val from = "à partir ${dayPhrase(serviceDate(first.start), nowEpoch, withDe = true)}"
            return if (startsWithService(first.start)) from else "$from, dès ${hour(first.start)}"
        }
        val days = if (timing.phase == Phase.LATER_TODAY) dayPart(first.start) else dayList(windows.map { serviceDate(it.start) }.distinct(), nowEpoch)
        return if (startsWithService(first.start)) days else "$days, dès ${hour(first.start)}"
    }

    /** « jusqu'à 13 h », « jusqu'à la fin du service », « jusqu'au 30 mars inclus ». */
    fun untilText(end: Long?, nowEpoch: Long): String {
        if (end == null) return "sans date de fin annoncée"
        val endDay = serviceDate(end - 1)
        if (endDay == serviceDate(nowEpoch)) return if (endsWithService(end)) "jusqu'à la fin du service" else "jusqu'à ${hour(end)}"
        return if (endsWithService(end)) "jusqu'au ${dayMonth(endDay)} inclus" else "jusqu'au ${dayMonth(endDay)} à ${hour(end)}"
    }

    private fun spansDays(w: CutWindow): Boolean = w.end == null || serviceDate(w.end - 1) != serviceDate(w.start)
    private fun startsWithService(epoch: Long): Boolean = local(epoch).hour in SERVICE_END_HOUR until SERVICE_START_LATEST_HOUR
    private fun endsWithService(epoch: Long): Boolean = local(epoch).hour < SERVICE_END_HOUR || (local(epoch).hour == SERVICE_END_HOUR && local(epoch).minute == 0)

    /** « ce soir » à partir de 18 h, « cet après-midi » à partir de midi, sinon « aujourd'hui ». */
    private fun dayPart(epoch: Long): String = when (local(epoch).hour) {
        in 18..23 -> "ce soir"
        in 12..17 -> "cet après-midi"
        else -> "aujourd'hui"
    }

    private fun dayList(days: List<LocalDate>, nowEpoch: Long): String {
        val sorted = days.sorted()
        if (sorted.size >= 3 && sorted.zipWithNext().all { (a, b) -> b == a.plus(1, DateTimeUnit.DAY) }) {
            return "du ${dayPhrase(sorted.first(), nowEpoch, withMonth = sorted.first().monthNumber != sorted.last().monthNumber, tomorrowByName = false)} au ${dayPhrase(sorted.last(), nowEpoch, tomorrowByName = false)}"
        }
        val shown = sorted.take(4)
        val parts = shown.mapIndexed { i, d ->
            val nextSameMonth = i < shown.lastIndex && shown[i + 1].monthNumber == d.monthNumber
            dayPhrase(d, nowEpoch, withMonth = !nextSameMonth, tomorrowByName = shown.size == 1)
        }
        val list = joinNames(parts)
        return if (sorted.size > shown.size) "$list, puis d'autres jours" else list
    }

    /** « demain », « lundi 23 novembre » ; [withDe] : « de demain », « du lundi 23 novembre ». */
    private fun dayPhrase(day: LocalDate, nowEpoch: Long, withMonth: Boolean = true, withDe: Boolean = false, tomorrowByName: Boolean = true): String {
        if (tomorrowByName && day == serviceDate(nowEpoch).plus(1, DateTimeUnit.DAY)) return if (withDe) "de demain" else "demain"
        val text = "${WEEKDAYS[day.dayOfWeek.isoDayNumber - 1]} ${dayNumber(day)}" + if (withMonth) " ${MONTHS[day.monthNumber - 1]}" else ""
        return if (withDe) "du $text" else text
    }

    private fun dayMonth(day: LocalDate): String = "${dayNumber(day)} ${MONTHS[day.monthNumber - 1]}"
    private fun dayNumber(day: LocalDate): String = if (day.dayOfMonth == 1) "1er" else day.dayOfMonth.toString()

    /** « 21 h 20 », « 13 h ». */
    fun hour(epoch: Long): String {
        val t = local(epoch)
        return if (t.minute == 0) "${t.hour} h" else "${t.hour} h ${t.minute.toString().padStart(2, '0')}"
    }

    private fun joinNames(names: List<String>): String = when (names.size) {
        0 -> ""
        1 -> names[0]
        else -> names.dropLast(1).joinToString(", ") + " et " + names.last()
    }

    private fun capitalize(text: String): String = text.replaceFirstChar { it.uppercase() }
    private fun opposite(direction: String): String = if (direction == "A") "R" else "A"
    private fun local(epoch: Long): LocalDateTime = Instant.fromEpochSeconds(epoch).toLocalDateTime(TimeZone.of(TIME_ZONE))

    /** Journée de service : avant 4 h du matin, c'est encore la veille. */
    private fun serviceDate(epoch: Long): LocalDate {
        val t = local(epoch)
        return if (t.hour < SERVICE_END_HOUR) t.date.plus(-1, DateTimeUnit.DAY) else t.date
    }

    private val WEEKDAYS = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche")
    private val MONTHS = listOf("janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre", "novembre", "décembre")
}
