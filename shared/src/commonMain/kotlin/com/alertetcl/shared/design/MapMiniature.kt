package com.alertetcl.shared.design

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Les véhicules de la carte Transport au niveau des rues, à partir de [MapStyle.ZOOM_MINIATURES] : chacun est sa miniature,
 * vue de haut et tournée vers où il va, le numéro de sa ligne à ses pieds.
 */
object MapMiniature {
    /** Le côté d'une image, en largeurs de véhicule, et la hauteur où se tient le véhicule, en part de ce côté depuis le haut. */
    const val SIDE = 4.5
    const val GROUND = 0.62

    /** D'où on les voit, en degrés au-dessus du sol. */
    internal const val ELEVATION = 45.0

    /** Écart entre les pieds du véhicule et le numéro de sa ligne, en points. */
    const val LABEL_GAP = 4.0

    /** Le temps, en secondes, où les modèles restent prêts quand la carte quitte les rues : on y revient souvent d'un geste. */
    const val KEPT_FOR = 10.0

    /** Le côté de l'image à ce zoom, en points : elle grandit moins vite que les rues, pour rester un repère. */
    fun side(zoom: Double): Double = (62 * 1.27.pow(zoom - MapStyle.ZOOM_MINIATURES)).coerceIn(30.0, 112.0) * SIDE / LENGTH

    /** La netteté de l'image, en points de l'écran : elle ne se repeint pas à chaque cran de zoom. */
    fun pixels(side: Double, density: Double): Int = ceil(side * density / 100).toInt() * 100

    /** L'image à montrer pour ce cap. Elle ne change qu'une fois le cap franchement tourné : elle ne tremble pas entre deux. */
    fun direction(bearing: Double, shown: Int?): Int {
        if (shown != null && abs((bearing - bearing(shown)).mod(360.0).let { minOf(it, 360 - it) }) < 0.8 * STEP) return shown
        return (bearing / STEP).roundToInt().mod(DIRECTIONS)
    }

    /** Le cap de cette image, en degrés depuis le nord. */
    fun bearing(direction: Int): Double = direction * STEP

    /** Où s'arrêtent les pieds du véhicule dans cette image, en part de son côté depuis le haut. */
    fun foot(direction: Int): Double {
        val angle = bearing(direction) * PI / 180
        return GROUND + (LENGTH * abs(cos(angle)) + abs(sin(angle))) / 2 * sin(ELEVATION * PI / 180) / SIDE
    }

    /** Une image tous les cinq degrés. */
    private const val DIRECTIONS = 72
    private const val STEP = 360.0 / DIRECTIONS

    /** Celle du plus long, le trolleybus, en largeurs de véhicule. */
    private const val LENGTH = 3.05
}
