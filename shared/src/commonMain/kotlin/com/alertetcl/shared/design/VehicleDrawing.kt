package com.alertetcl.shared.design

import com.alertetcl.shared.models.VehicleModel
import kotlin.math.min

/**
 * Les dessins des véhicules ([VehicleModel]) dans l'interface. De trois quarts,
 * tous sont à la même échelle et posés sur la même ligne de sol : un trambus reste plus long qu'un bus, et une
 * colonne de dessins s'aligne. L'unité est la largeur d'un véhicule (2,55 m).
 */
object VehicleDrawing {
    /** L'image entière, ombre et lueur des phares comprises. */
    const val WIDTH = 4.0
    const val HEIGHT = 2.8
    /** Hauteur de la ligne de sol au-dessus du bas de l'image. */
    const val GROUND = 0.425
    /** Hauteur de la vue où le véhicule de la fiche s'anime en 3D, posée sur le bas du dessin : il lui faut de quoi sauter. */
    const val LIVE_HEIGHT = 3.4

    /**
     * La place d'un dessin de trois quarts : le véhicule y est centré, posé sur le bas. L'ombre et les phares débordent autour, les perches
     * aussi, sauf dans sa fiche : il s'y tient tout entier, sous le texte.
     */
    enum class Place(val width: Int, private val tallest: Int, private val largest: Int) {
        BANNER(84, 58, 33),
        SHEET(264, 170, 88),
        FILTER(54, 38, 17),
        LINE_FAMILY(60, 42, 20),
        LINE_PAGE(124, 86, 48);

        /** Les deux grandes places prennent l'image détaillée. */
        val isLarge: Boolean get() = this == SHEET || this == LINE_PAGE

        /** Points par unité. */
        fun scale(model: VehicleModel): Double = if (this == SHEET) min(largest.toDouble(), tallest / model.height) else largest.toDouble()

        /** Hauteur réservée, en points. */
        fun height(model: VehicleModel): Double = if (this == SHEET) model.height * scale(model) else tallest.toDouble()
    }
}
