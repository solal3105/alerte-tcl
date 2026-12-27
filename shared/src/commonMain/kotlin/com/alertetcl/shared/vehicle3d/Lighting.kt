package com.alertetcl.shared.vehicle3d

/** Le thème de l'écran où se tient un véhicule. */
enum class StageLight { DAY, NIGHT }

/** La lumière d'une scène. */
internal class Lighting(
    /** De 0, en plein jour, à 1, la nuit noire. */
    val night: Double,
    /** Combien l'ombre du véhicule assombrit le sol. */
    val shadow: Double,
    /** Combien le contour de la carrosserie s'assombrit, pour se détacher d'un fond clair. */
    val edge: Double,
    /** Ce que le sol renvoie dessous. */
    val ground: Vec3,
)
