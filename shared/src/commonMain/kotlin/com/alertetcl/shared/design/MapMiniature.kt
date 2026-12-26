package com.alertetcl.shared.design

import com.alertetcl.shared.models.VehicleModel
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

    /** Le fichier de son modèle, allégé : à cette taille, on ne voit pas la différence avec celui des fiches. */
    fun file(model: VehicleModel): String = "${model.key}-carte"

    /** Le côté de l'image à ce zoom, en points : on reconnaît le véhicule de loin, et il grandit moins vite que les rues. */
    fun side(zoom: Double): Double = (66 * 1.27.pow(zoom - MapStyle.ZOOM_MINIATURES)).coerceIn(56.0, 112.0) * SIDE / LENGTH

    /** La netteté d'une image de ce côté, en points de l'écran : elle ne se repeint pas à chaque cran de zoom. */
    fun pixels(side: Double, density: Double): Int = (ceil(side * density / 100).toInt() * 100).coerceAtMost(SHARPEST)

    private const val SHARPEST = 600
}
