package com.alertetcl.shared.models

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Les distances autour des Vélo'v telles qu'on les écrit, à partir du vol d'oiseau : un trajet, à pied
 * comme à vélo, en fait environ 1,3 fois. On marche à 80 m par minute et on roule à environ 15 km/h.
 */
object VelovDistances {
    private const val DETOUR = 1.3
    private const val WALK_METERS_PER_MINUTE = 80.0
    private const val RIDE_METERS_PER_MINUTE = 250.0

    /** Au-delà de ce temps de marche, une distance se dit en kilomètres plutôt qu'en minutes. */
    private const val WALK_LIMIT_MINUTES = 20

    /** Minutes de marche, jamais moins d'une. */
    fun walkMinutes(meters: Double): Int = max(1, (meters * DETOUR / WALK_METERS_PER_MINUTE).roundToInt())

    /** Minutes à vélo, jamais moins d'une. */
    fun rideMinutes(meters: Double): Int = max(1, (meters * DETOUR / RIDE_METERS_PER_MINUTE).roundToInt())

    /** « 6 min à pied » */
    fun walk(meters: Double): String = "${walkMinutes(meters)} min à pied"

    /** « 6 min à pied » tant que la marche reste courte, la distance au-delà : « 2,8 km ». */
    fun away(meters: Double): String =
        if (walkMinutes(meters) <= WALK_LIMIT_MINUTES) walk(meters) else distance(meters)

    /** « 650 m », « 2,8 km » : à vol d'oiseau, arrondie à 50 m puis à 100 m dès le kilomètre. */
    fun distance(meters: Double): String {
        val rounded = (meters / 50).roundToInt() * 50
        if (rounded < 1000) return "${max(50, rounded)} m"
        val tenths = (meters / 100).roundToInt()
        return if (tenths % 10 == 0) "${tenths / 10} km" else "${tenths / 10},${tenths % 10} km"
    }

    /** La longueur d'un trajet à vélo : « 3,1 km », détour compris. */
    fun ride(meters: Double): String = distance(meters * DETOUR)
}
