package com.alertetcl.shared.design

import kotlin.math.ceil
import kotlin.math.pow

/**
 * Les véhicules de la carte Transport au niveau des rues, à partir de [MapStyle.ZOOM_MINIATURES] : chacun est sa miniature,
 * vue de haut et tournée vers où il va, le numéro de sa ligne à ses pieds. Quand la carte s'incline ou tourne, elles la suivent
 * ([MiniatureCamera]).
 */
object MapMiniature {
    /** Le côté d'une image, en largeurs de véhicule, et la hauteur où se tient le véhicule, en part de ce côté depuis le haut. */
    const val SIDE = 4.5
    const val GROUND = 0.62

    /** D'où on les voit sur une carte à plat, en degrés au-dessus du sol. */
    internal const val ELEVATION = 45.0

    /** La longueur du plus long, le trolleybus, en largeurs de véhicule. */
    internal const val LENGTH = 3.05

    /** Écart entre les pieds du véhicule et le numéro de sa ligne, en points. */
    const val LABEL_GAP = 4.0

    /** La largeur du cercle posé sous le véhicule sélectionné, en part du côté de l'image. */
    const val HALO = 0.8

    /** Le temps, en secondes, où les modèles restent prêts quand la carte quitte les rues : on y revient souvent d'un geste. */
    const val KEPT_FOR = 10.0

    /** Le côté de l'image à ce zoom, en points : elle grandit moins vite que les rues, pour rester un repère. */
    fun side(zoom: Double): Double = (62 * 1.27.pow(zoom - MapStyle.ZOOM_MINIATURES)).coerceIn(30.0, 112.0) * SIDE / LENGTH

    /** La netteté d'une image de ce côté, en points de l'écran : elle ne se repeint pas à chaque cran de zoom. */
    internal fun pixels(side: Double, density: Double): Int = (ceil(side * density / 100).toInt() * 100).coerceAtMost(SHARPEST)

    private const val SHARPEST = 600
}
