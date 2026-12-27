package com.alertetcl.shared.geo

import com.alertetcl.shared.models.NetworkLine
import com.alertetcl.shared.vehicle3d.smoothstep
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Les rues d'une ligne, telles que Grand Lyon les trace. Quand la carte montre les rues, ses véhicules les suivent d'une
 * position connue à la suivante ([ride]) au lieu de couper à travers les immeubles.
 *
 * @param traces les tracés de la ligne, dans l'ordre du fichier ; un tracé en plusieurs morceaux est remis bout à bout.
 */
class StreetRoutes(traces: List<List<LatLng>>) {
    /** Celles de la ligne [name], parmi toutes les [lines] du réseau ; aucune si Grand Lyon ne donne pas son tracé. */
    constructor(name: String, lines: List<NetworkLine>) :
        this(lines.filter { it.name.equals(name, ignoreCase = true) }.flatMap { it.paths }.map { it.points })

    private val tracks = joined(traces.filter { it.isNotEmpty() }.map { it.map(::flat) }).map(::FlatPath)

    /**
     * De [from] à [to], sans jamais aller plus loin : par la rue de la ligne si elle passe aux deux endroits, sinon tout droit.
     *
     * @param heading le cap du véhicule à l'arrivée selon TCL, 0 s'il ne le donne pas. Quand une position est corrigée vers
     * l'arrière, le véhicule recule sans se retourner.
     */
    fun ride(from: LatLng, to: LatLng, heading: Double): StreetRide {
        val start = flat(from)
        val end = flat(to)
        val straight = start.distanceTo(end)
        val way = tracks.flatMap { track ->
            val arrivals = track.passagesNear(end)
            track.passagesNear(start).flatMap { a -> arrivals.map { b -> Way(track, a, b, heading) } }
        }.filter { it.length < LONGEST_DETOUR * straight + SLACK }.minByOrNull { it.gap + 0.3 * abs(it.length - straight) + if (it.isAgainst) AGAINST else 0.0 }
        if (way != null) return way.ride(start)
        val line = FlatPath(listOf(start, end))
        return StreetRide(line, 0.0, line.length, Flat(0.0, 0.0), if (heading == 0.0) 0.0 else heading - line.bearing(line.length))
    }

    /** Une façon d'aller d'un passage du tracé à un autre. */
    private class Way(private val track: FlatPath, private val from: Passage, private val to: Passage, heading: Double) {
        val length = abs(to.along - from.along)
        val gap = from.gap + to.gap

        /** Le véhicule est tourné à l'envers du tracé : c'est sans doute celui de l'autre côté de la rue. */
        val isAgainst = if (heading == 0.0) to.along < from.along else abs(turn(heading, track.bearing(to.along))) > OPPOSED

        /** [start] peut être un peu à côté de la rue : on la rejoint en route. */
        fun ride(start: Flat) = StreetRide(track, from.along, to.along, start - track.at(from.along), if (isAgainst) 180.0 else 0.0)
    }

    private companion object {
        /** Une position est au plus à cette distance de la rue où roule le véhicule, en mètres. */
        const val REACH = 40.0

        /** Au-delà, ce n'est pas le chemin qu'il a pris. */
        const val LONGEST_DETOUR = 1.8
        const val SLACK = 60.0

        /** Un tracé pris à l'envers ne vaut que si aucun autre ne va dans le bon sens. */
        const val AGAINST = 30.0

        /** Deux caps qui diffèrent de plus que ça, en degrés, se tournent le dos : dans un virage, on peut être loin de celui de la rue. */
        const val OPPOSED = 120.0

        /** Deux morceaux dont les bouts sont plus proches que ça, en mètres, n'en font qu'un. */
        const val TOUCHING = 25.0

        fun joined(pieces: List<List<Flat>>): List<List<Flat>> = pieces.fold(emptyList()) { whole, piece ->
            if (whole.isNotEmpty() && whole.last().last().distanceTo(piece.first()) < TOUCHING) whole.dropLast(1) + listOf(whole.last() + piece)
            else whole + listOf(piece)
        }

        fun FlatPath.passagesNear(place: Flat): List<Passage> {
            val passages = mutableListOf<Passage>()
            var nearest: Passage? = null
            for (i in 1 until size) {
                val here = closest(i, place, REACH)
                if (here == null) {
                    nearest?.let(passages::add)
                    nearest = null
                } else if (here.gap < (nearest?.gap ?: REACH)) nearest = here
            }
            nearest?.let(passages::add)
            return passages
        }
    }
}

/**
 * Le trajet d'un véhicule d'une position connue à la suivante : il démarre et s'arrête en douceur, un peu plus vite que le vrai
 * pour ne pas ajouter au retard de la position.
 *
 * @param from d'où il part et [to] où il arrive, en mètres depuis le début de la rue [street].
 * @param beside l'écart entre la rue et l'endroit d'où il part.
 * @param turn l'angle entre la rue, dans le sens où elle est tracée, et le véhicule.
 */
class StreetRide internal constructor(
    private val street: FlatPath,
    private val from: Double,
    private val to: Double,
    private val beside: Flat,
    private val turn: Double,
) {
    /** Le temps qu'il met, en secondes : il est arrivé bien avant la position d'après. */
    val duration: Double = (abs(to - from) / PACE).coerceIn(SHORTEST, LONGEST)

    /** Où il est, [elapsed] secondes après son départ, et vers où il est tourné. */
    fun at(elapsed: Double): Place {
        val done = smoothstep(0.0, duration, elapsed)
        val along = from + (to - from) * done
        return Place((street.at(along) + beside * (1 - done)).toLatLng(), Headings.known(street.bearing(along) + turn))
    }

    /** @param bearing son cap, en degrés depuis le nord. */
    data class Place(val position: LatLng, val bearing: Double)

    companion object {
        /** Son allure, en mètres par seconde. */
        private const val PACE = 14.0
        private const val SHORTEST = 2.0
        private const val LONGEST = 12.0

        /** Le temps qu'il met à se retourner quand sa nouvelle position le donne dans l'autre sens, en secondes. */
        const val TURN = 0.8

        /**
         * Le cap d'un véhicule [elapsed] secondes après avoir reçu sa nouvelle position : il était tourné vers [from] et va vers [to]. Il
         * se retourne vite, un vrai ne pivote pas sur place. Un cap de 0 n'est pas connu : il ne s'en approche pas peu à peu.
         */
        fun bearing(from: Double, to: Double, elapsed: Double): Double {
            if (from == 0.0 || to == 0.0 || elapsed >= TURN) return to
            return Headings.known(from + turn(from, to) * smoothstep(0.0, TURN, elapsed))
        }
    }
}

/** De combien se tourner pour aller d'un cap à un autre au plus court, en degrés dans le sens des aiguilles d'une montre. */
fun turn(from: Double, to: Double): Double = (to - from + 540).mod(360.0) - 180

/** Un point de la carte à plat autour de Lyon, en mètres vers l'est et vers le nord. */
internal class Flat(val x: Double, val y: Double) {
    operator fun plus(other: Flat) = Flat(x + other.x, y + other.y)

    operator fun minus(other: Flat) = Flat(x - other.x, y - other.y)

    operator fun times(factor: Double) = Flat(x * factor, y * factor)

    fun distanceTo(other: Flat) = hypot(other.x - x, other.y - y)

    /** Le cap de qui avance ainsi vers l'est et vers le nord, en degrés depuis le nord. */
    val bearing: Double get() = Headings.known(atan2(x, y) * 180 / PI)

    fun toLatLng() = LatLng(y / METERS_NORTH, x / METERS_EAST)
}

internal fun flat(place: LatLng) = Flat(place.longitude * METERS_EAST, place.latitude * METERS_NORTH)

/** Un endroit où une rue passe près d'une position : à [gap] mètres d'elle, et à [along] mètres du début de la rue. */
internal class Passage(val gap: Double, val along: Double)

/** Des points reliés, rangés en nombres plutôt qu'en objets, et la distance parcourue à chacun. */
internal class FlatPath(points: List<Flat>) {
    val size = points.size
    private val x = DoubleArray(size) { points[it].x }
    private val y = DoubleArray(size) { points[it].y }
    private val along = DoubleArray(size).also { for (i in 1 until size) it[i] = it[i - 1] + points[i - 1].distanceTo(points[i]) }
    val length: Double get() = along.last()

    fun at(distance: Double): Flat {
        val i = firstAtOrAfter(distance)
        val share = if (i == 0 || i == size) 0.0 else (distance - along[i - 1]) / (along[i] - along[i - 1])
        val from = if (i == 0) 0 else i - 1
        val to = if (i == size) from else i
        return Flat(x[from] + (x[to] - x[from]) * share, y[from] + (y[to] - y[from]) * share)
    }

    /** Le premier point à cette distance du début ou plus loin, [size] s'il n'y en a pas : une dichotomie, la question revient à chaque image. */
    private fun firstAtOrAfter(distance: Double): Int {
        var low = 0
        var high = size
        while (low < high) {
            val middle = (low + high) / 2
            if (along[middle] >= distance) high = middle else low = middle + 1
        }
        return low
    }

    /** Le cap d'un véhicule à cet endroit, en degrés depuis le nord : dans un virage, il est tourné comme la rue sous toute sa longueur. */
    fun bearing(distance: Double): Double = (at(distance + HALF_LENGTH) - at(distance - HALF_LENGTH)).bearing

    /** L'endroit du segment qui finit au point [i] le plus proche de [place], s'il en est à moins de [reach] mètres. */
    fun closest(i: Int, place: Flat, reach: Double): Passage? {
        val wayX = x[i] - x[i - 1]
        val wayY = y[i] - y[i - 1]
        val besideX = place.x - x[i - 1]
        val besideY = place.y - y[i - 1]
        val length = along[i] - along[i - 1]
        val share = if (length == 0.0) 0.0 else ((besideX * wayX + besideY * wayY) / (length * length)).coerceIn(0.0, 1.0)
        val gap = hypot(besideX - wayX * share, besideY - wayY * share)
        return if (gap < reach) Passage(gap, along[i - 1] + share * length) else null
    }

    private companion object {
        const val HALF_LENGTH = 8.0
    }
}
