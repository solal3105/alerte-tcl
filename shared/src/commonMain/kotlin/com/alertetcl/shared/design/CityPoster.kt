package com.alertetcl.shared.design

import kotlin.math.pow

/** L'affiche d'Open Projets, sur la page « À propos » : la Part-Dieu en 3D, qu'on voit de plus en plus largement. */
object CityPoster {
    const val BACKGROUND = "#FFFFFF"
    const val TEXT = "#111113"

    /** Au bout de ce temps, en secondes depuis qu'elle est à l'écran, plus rien ne bouge. */
    const val DURATION = 2.6

    /** L'échelle de l'image à l'instant [t]. */
    fun zoom(t: Double): Double = 1 + 0.14 * (1 - (t / DURATION).coerceIn(0.0, 1.0)).pow(4)
}
