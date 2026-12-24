package com.alertetcl.shared.design

/**
 * Les dessins des véhicules ([com.alertetcl.shared.models.VehicleModel]) dans l'interface. De trois quarts,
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
     * La place d'un dessin de trois quarts : [width] sur [height] points réservés au véhicule, posé sur le bas et
     * centré, à [scale] points par unité. L'ombre, les phares et les perches débordent autour.
     */
    enum class Place(val width: Int, val height: Int, val scale: Int) {
        BANNER(84, 58, 33),
        SHEET(264, 166, 92),
        FILTER(54, 38, 17),
        LINE_FAMILY(60, 42, 20),
        LINE_PAGE(124, 86, 48),

        /** Celle de la mascotte, toujours en 3D, sur un écran qui n'a rien à montrer. */
        EMPTY_SCREEN(172, 108, 60);

        /** Les deux grandes places prennent l'image détaillée. */
        val isLarge: Boolean get() = this == SHEET || this == LINE_PAGE
    }
}
