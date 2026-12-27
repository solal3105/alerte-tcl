package com.alertetcl.shared.geo

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.math.roundToInt

/**
 * Le tracé d'une ligne : des points reliés, sans ceux dont l'absence ne déplace pas le trait d'un mètre.
 *
 * Ceux du réseau en ont des centaines de milliers. Rangés l'un après l'autre en entiers, ils prennent huit octets chacun ; en
 * listes de nombres, une centaine, et des téléphones Android en manquaient de mémoire.
 */
@Serializable(with = GeoJsonPath::class)
class LinePath private constructor(
    /** Latitude puis longitude de chaque point, en millionièmes de degré (onze centimètres). */
    private val places: IntArray
) {
    val size: Int get() = places.size / 2

    fun latitude(index: Int): Double = places[2 * index] / MICRO

    fun longitude(index: Int): Double = places[2 * index + 1] / MICRO

    val points: List<LatLng> get() = List(size) { LatLng(latitude(it), longitude(it)) }

    /**
     * Le tracé en quelques lettres, pour le garder dans un fichier : chaque point y dit de combien il s'écarte du précédent (les
     * « encoded polylines » de Google, au millionième de degré).
     */
    internal fun encoded(): String = buildString(places.size * 3) {
        for (i in places.indices) {
            val step = places[i] - previous(places, i)
            var rest = (step shl 1) xor (step shr 31)
            while (rest >= CARRY) {
                append((CARRY + rest % CARRY + FIRST_LETTER).toChar())
                rest /= CARRY
            }
            append((rest + FIRST_LETTER).toChar())
        }
    }

    companion object {
        private const val MICRO = 1e6

        /** Le plus grand écart, en mètres, entre le trait gardé et l'original : même de tout près, il ne se voit pas. */
        private const val TOLERANCE = 1.0

        /** Un nombre s'écrit par paquets de cinq bits, le plus petit d'abord ; un paquet suivi d'un autre vaut [CARRY] de plus. */
        private const val CARRY = 32
        private const val FIRST_LETTER = 63

        fun of(points: List<LatLng>): LinePath {
            // En mètres depuis le premier point
            val x = DoubleArray(points.size) { (points[it].longitude - points[0].longitude) * METERS_EAST }
            val y = DoubleArray(points.size) { (points[it].latitude - points[0].latitude) * METERS_NORTH }
            val kept = necessary(x, y)
            return LinePath(IntArray(2 * kept.size) {
                val point = points[kept[it / 2]]
                ((if (it % 2 == 0) point.latitude else point.longitude) * MICRO).roundToInt()
            })
        }

        /** Relit [encoded]. */
        internal fun decoded(text: String): LinePath {
            val places = IntArray(text.count { it.code - FIRST_LETTER < CARRY })
            var at = 0
            for (i in places.indices) {
                var number = 0
                var shift = 0
                do {
                    val part = text[at++].code - FIRST_LETTER
                    number = number or (part % CARRY shl shift)
                    shift += 5
                } while (part >= CARRY)
                places[i] = previous(places, i) + ((number ushr 1) xor -(number and 1))
            }
            return LinePath(places)
        }

        private fun previous(places: IntArray, i: Int) = if (i < 2) 0 else places[i - 2]

        /** Les rangs des points sans lesquels le trait s'écarterait de plus de [TOLERANCE] (méthode de Douglas et Peucker). */
        private fun necessary(x: DoubleArray, y: DoubleArray): List<Int> {
            if (x.size < 3) return x.indices.toList()
            val isKept = BooleanArray(x.size) { it == 0 || it == x.lastIndex }
            val spans = mutableListOf(0 to x.lastIndex)
            while (spans.isNotEmpty()) {
                val (first, last) = spans.removeAt(spans.lastIndex)
                var farthest = first
                var gap = TOLERANCE * TOLERANCE
                val wayX = x[last] - x[first]
                val wayY = y[last] - y[first]
                val length = wayX * wayX + wayY * wayY
                for (i in first + 1 until last) {
                    val fromX = x[i] - x[first]
                    val fromY = y[i] - y[first]
                    val share = if (length == 0.0) 0.0 else ((fromX * wayX + fromY * wayY) / length).coerceIn(0.0, 1.0)
                    val besideX = fromX - share * wayX
                    val besideY = fromY - share * wayY
                    val here = besideX * besideX + besideY * besideY
                    if (here > gap) {
                        farthest = i
                        gap = here
                    }
                }
                if (farthest == first) continue
                isKept[farthest] = true
                spans += first to farthest
                spans += farthest to last
            }
            return x.indices.filter { isKept[it] }
        }
    }
}

/** Un tracé tel que GeoJSON l'écrit, `[[longitude, latitude], …]` ; un point hors du globe est ignoré. */
@OptIn(ExperimentalSerializationApi::class)
internal object GeoJsonPath : KSerializer<LinePath> {
    private val places = ListSerializer(ListSerializer(Double.serializer()))
    override val descriptor = SerialDescriptor("GeoJsonPath", places.descriptor)

    override fun deserialize(decoder: Decoder) = LinePath.of(places.deserialize(decoder).mapNotNull(LatLng::fromGeoJSON))

    override fun serialize(encoder: Encoder, value: LinePath) = places.serialize(encoder, value.points.map { listOf(it.longitude, it.latitude) })
}
