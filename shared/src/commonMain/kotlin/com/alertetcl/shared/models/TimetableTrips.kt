package com.alertetcl.shared.models

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** Une course telle que la fiche l'écrit : motif d'arrêts [p], calendrier [s], heures de passage [t] (une par arrêt du motif). */
@Serializable
class TimetableTrip(val p: Int, val s: Int, val t: IntArray)

/**
 * Les courses d'un sens, rangées l'une après l'autre dans quatre tableaux.
 *
 * Un grand pôle lit les fiches d'une vingtaine de sens, près d'un demi-million d'heures. Avec un objet par heure, l'iPhone les
 * parcourait toutes à chaque ménage de sa mémoire, et l'application attendait.
 */
@Serializable(with = WrittenTrips::class)
class TimetableTrips(trips: List<TimetableTrip>) {
    private val patterns = IntArray(trips.size) { trips[it].p }
    private val services = IntArray(trips.size) { trips[it].s }

    /** Où commencent, dans [times], les heures de chaque course ; puis où finissent celles de la dernière. */
    private val starts = IntArray(trips.size + 1)
    private val times = ShortArray(trips.sumOf { it.t.size })

    init {
        var read = 0
        trips.forEachIndexed { trip, written ->
            for (time in written.t) times[read++] = time.toShort()
            starts[trip + 1] = read
        }
    }

    val size: Int get() = patterns.size

    /** Le motif d'arrêts de la course [trip]. */
    fun pattern(trip: Int): Int = patterns[trip]

    /** Son calendrier. */
    fun service(trip: Int): Int = services[trip]

    /** Son heure de passage, en minutes, au rang [position] de son motif. */
    fun time(trip: Int, position: Int): Int = times[starts[trip] + position].toInt()

    internal fun written(trip: Int) = TimetableTrip(patterns[trip], services[trip], IntArray(starts[trip + 1] - starts[trip]) { time(trip, it) })
}

/** Les courses telles que la fiche les écrit : une liste. */
@OptIn(ExperimentalSerializationApi::class)
internal object WrittenTrips : KSerializer<TimetableTrips> {
    private val trips = ListSerializer(TimetableTrip.serializer())
    override val descriptor = SerialDescriptor("TimetableTrips", trips.descriptor)

    override fun deserialize(decoder: Decoder) = TimetableTrips(trips.deserialize(decoder))

    override fun serialize(encoder: Encoder, value: TimetableTrips) = trips.serialize(encoder, List(value.size, value::written))
}
