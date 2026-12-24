package com.alertetcl.shared.vehicle3d

/** Une bouche : le mélange de sept formes modelées. Un poids négatif exagère les autres. */
internal class Mouth(val weights: DoubleArray) {
    constructor(
        smile: Double = 0.0, big: Double = 0.0, round: Double = 0.0, sad: Double = 0.0,
        flat: Double = 0.0, small: Double = 0.0, smirk: Double = 0.0,
    ) : this(doubleArrayOf(smile, big, round, sad, flat, small, smirk))

    companion object {
        /** Les noms des formes dans les fichiers 3D, dans l'ordre des poids. */
        val SHAPES = listOf("sourire", "grand", "o", "triste", "plat", "petit", "coin")
    }
}
