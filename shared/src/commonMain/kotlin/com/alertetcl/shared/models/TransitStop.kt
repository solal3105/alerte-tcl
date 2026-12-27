package com.alertetcl.shared.models

import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.distanceSquaredMeters
import kotlinx.serialization.Serializable

@Serializable
data class Passage(
    val stopId: Int,
    val ligne: String,
    val direction: String,
    val delaipassage: String,
    val heurepassage: String,
    val type: String  // "E" estimé (temps réel) ou "T" théorique (horaire papier)
) {
    val id: String get() = "$stopId-$ligne-$heurepassage"
    val isRealTime: Boolean get() = type == "E"
}

/** Un quai du réseau. */
data class TransitStop(
    val id: Int,
    val nom: String,
    val commune: String,
    val latitude: Double,
    val longitude: Double,
    /** Les lignes qui y passent et leur sens, comme Grand Lyon les écrit : « C20:A,JD975:R ». */
    val desserte: String,
    val pmr: Boolean
) {
    companion object {
        /**
         * Les lignes « Junior Direct » (JD…) sont des services scolaires réservés : elles n'apparaissent
         * ni sur les arrêts de la carte ni dans les prochains passages (décision du 19 septembre 2026).
         */
        fun isDisplayedLine(name: String): Boolean = !name.trim().uppercase().startsWith("JD")

        /** Le Navigône s'appelle « N1 » pour les voyageurs et dans les fiches horaires, « NAVI1 » dans les arrêts de Grand Lyon, « 7601 » dans ses passages. */
        internal fun withPublicNames(lines: String): String = lines.replace("NAVI", "N").replace("7601", "N1")

        /** Les lignes d'une [desserte], hors lignes scolaires (voir [isDisplayedLine]). */
        internal fun linesOf(desserte: String): Set<String> =
            desserte.split(",").map { it.substringBefore(":").trim() }.filterTo(LinkedHashSet()) { it.isNotEmpty() && isDisplayedLine(it) }
    }
}

/** Un arrêt de la carte : les quais voisins que desservent les mêmes lignes n'en font qu'un ([StopMergingEngine]). */
data class MergedStop(
    val id: String,
    val nom: String,
    val latitude: Double,
    val longitude: Double,
    val stops: List<TransitStop>,
    /** Dans l'ordre du réseau : la carte n'en montre que les premières, le métro et le tram d'abord. */
    val allLines: List<String>
) {
    val coordinate: LatLng get() = LatLng(latitude, longitude)
    val pmr: Boolean get() = stops.any { it.pmr }
    /** Vide quand Grand Lyon ne la donne pas. */
    val commune: String get() = stops.firstOrNull { it.commune.isNotEmpty() }?.commune.orEmpty()
}

/**
 * Retrouve les arrêts que TCL cite pour ses véhicules, dont elle ne donne que l'identifiant (« ActIV:StopArea:SP:11518:SYTRAL »). Ils
 * viennent de ceux que le téléphone garde et redemande tous les deux jours, jamais d'une liste livrée avec l'application : quand TCL
 * refait un arrêt, ses quais changent d'identifiant. Un arrêt inconnu n'a pas de nom : son identifiant ne s'affiche jamais.
 */
class StopFinder internal constructor(internal val stops: List<TransitStop>) {
    private val byId = stops.sortedBy { it.id }

    private fun find(ref: String): TransitStop? =
        StopInfo.idOf(ref)?.let { id -> byId.getOrNull(byId.binarySearch { it.id.compareTo(id) }) }

    /**
     * L'arrêt donné pour un véhicule. Les positions viennent de deux systèmes : l'un dit le cap de chaque véhicule, et le dernier arrêt
     * qu'il a atteint ; l'autre, celui du Navigône et d'une quinzaine de lignes (86, 106, 165, 217…), ne dit pas de cap, et l'arrêt est
     * celui où le véhicule va (mesuré sur 23 minutes de tout le réseau, le 27 décembre 2026).
     *
     * @param bearing le cap tel que TCL le donne, null s'il n'y est pas ; un cap de 0 y est écrit.
     * @param order le rang de l'arrêt dans la course du véhicule, à partir de 1.
     */
    fun stop(ref: String, aimedTimeEpoch: Long?, bearing: Double?, order: Int?) =
        StopInfo(ref, find(ref)?.nom, aimedTimeEpoch, isAhead = bearing == null, isStart = order == 1)

    /** Le nom d'un terminus. */
    fun destination(ref: String): String? = find(ref)?.nom

    /** Où sont ces arrêts, sans ceux qu'on ne connaît pas. */
    fun places(refs: List<String>): List<LatLng> = refs.mapNotNull(::find).map { LatLng(it.latitude, it.longitude) }
}

/** Réunit les quais voisins que desservent les mêmes lignes. */
object StopMergingEngine {
    private const val MERGE_DISTANCE_METERS = 30.0

    /** En degrés, une quarantaine de mètres : les voisins d'un quai sont dans son carré ou dans les huit autour. */
    private const val GRID_CELL_SIZE = 0.0005

    /** Un quai où ne passent que des lignes scolaires n'aurait rien à dire : il n'est pas sur la carte. */
    fun merge(stops: List<TransitStop>): List<MergedStop> {
        // Des milliers de quais, mais quelques centaines de listes de lignes : ceux que desservent les mêmes ont la même liste
        val lists = HashMap<Set<String>, List<String>>()
        val linesByService = stops.mapTo(HashSet()) { it.desserte }.associateWith { desserte ->
            val lines = TransitStop.linesOf(desserte)
            lists.getOrPut(lines) { LinesHub.sortLines(lines.toList()) }
        }
        val quays = stops.filter { linesByService.getValue(it.desserte).isNotEmpty() }
        val lines = quays.map { linesByService.getValue(it.desserte) }

        // Chaque quai en désigne un autre du même arrêt ; celui qui se désigne lui-même, au bout de la chaîne, les représente tous
        val leaders = IntArray(quays.size) { it }
        fun leaderOf(index: Int): Int {
            var at = index
            while (leaders[at] != at) at = leaders[at]
            leaders[index] = at
            return at
        }

        val grid = HashMap<Pair<Int, Int>, MutableList<Int>>()
        quays.forEachIndexed { index, quay ->
            val x = (quay.latitude / GRID_CELL_SIZE).toInt()
            val y = (quay.longitude / GRID_CELL_SIZE).toInt()
            for (nearX in x - 1..x + 1) for (nearY in y - 1..y + 1) {
                for (other in grid[nearX to nearY].orEmpty()) {
                    if (lines[other] === lines[index] && distanceSquaredMeters(quays[other].place, quay.place) <= MERGE_DISTANCE_METERS * MERGE_DISTANCE_METERS) {
                        leaders[leaderOf(index)] = leaderOf(other)
                    }
                }
            }
            grid.getOrPut(x to y) { mutableListOf() }.add(index)
        }

        return quays.indices.groupBy(::leaderOf).map { (leader, members) ->
            val group = members.map { quays[it] }
            MergedStop(
                id = group.minOf { it.id }.toString(),
                nom = group.first().nom,
                latitude = group.sumOf { it.latitude } / group.size,
                longitude = group.sumOf { it.longitude } / group.size,
                stops = group,
                allLines = lines[leader]
            )
        }
    }

    private val TransitStop.place: LatLng get() = LatLng(latitude, longitude)
}
