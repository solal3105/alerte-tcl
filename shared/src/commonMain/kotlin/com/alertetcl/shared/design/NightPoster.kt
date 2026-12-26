package com.alertetcl.shared.design

import com.alertetcl.shared.vehicle3d.smooth

/**
 * L'affiche de Nadir, sur la page « À propos » : la température dehors et celle du logement, une nuit de juillet à Lyon, et les
 * heures où ouvrir les fenêtres. Les instants sont en secondes depuis qu'elle est à l'écran, les longueurs dans l'unité du
 * dessin, large de [WIDTH].
 */
object NightPoster {
    val background = ThemedColor("#000000", "#0E0E10")
    const val OUTSIDE = "#8E8E93"
    const val INSIDE = "#3EA6FF"
    const val OPEN = "#5AD17A"

    const val WIDTH = 390.0
    /** Le bas du dessin ; les heures sont écrites dessous. */
    const val FLOOR = 294.0
    /** Entre ces deux heures, il fait plus frais dehors : une bande verte, légère. */
    const val OPENS = 101.0
    const val CLOSES = 208.0
    const val OPEN_OPACITY = 0.17

    const val OUTSIDE_STROKE = 2.0
    const val INSIDE_STROKE = 5.0
    /** Le voile bleu sous la courbe du logement. */
    const val INSIDE_OPACITY = 0.13

    /** Un texte du dessin, écrit sur la ligne [y] : une heure est centrée sur [x] et en gras, un nom de courbe finit à [x]. */
    class Label internal constructor(val text: String, val x: Double, val y: Double, val color: String, val isHour: Boolean)

    val labels = listOf(
        Label("dehors", 288.0, 42.0, "#A8A8AD", isHour = false),
        Label("chez vous", 380.0, 176.0, INSIDE, isHour = false),
        Label("01h", OPENS, 315.0, OPEN, isHour = true),
        Label("09h", CLOSES, 315.0, OPEN, isHour = true)
    )

    /** Au bout de ce temps, plus rien ne bouge. */
    const val DURATION = 2.5

    val outside: List<DrawnPoint> = rounded(DrawnPoint.list(OUTSIDE_CURVE))
    val inside: List<DrawnPoint> = rounded(DrawnPoint.list(INSIDE_CURVE))

    /**
     * De 0 à 1, ce qui est dessiné de la courbe du logement, puis la hauteur de la bande verte, et l'opacité des textes et du
     * voile. La courbe du dehors, elle, est là d'emblée : l'affiche qui arrive en bas de l'écran n'est jamais un bloc vide.
     */
    fun insideDrawn(t: Double): Double = smooth((t - 0.2) / 1.7)
    fun openHours(t: Double): Double = smooth((t - 1.7) / 0.7)
    fun captions(t: Double): Double = ((t - 2.0) / 0.5).coerceIn(0.0, 1.0)

    /** La courbe qui passe par ces points sans angle (Catmull-Rom), en petits traits droits. */
    private fun rounded(points: List<DrawnPoint>): List<DrawnPoint> = points.indices.drop(1).flatMap { i ->
        val from = points[i - 1]
        val to = points[i]
        val before = points.getOrElse(i - 2) { from }
        val after = points.getOrElse(i + 1) { to }
        List(STEPS) { step ->
            val u = step.toDouble() / STEPS
            fun at(value: (DrawnPoint) -> Double): Double {
                val (a, b, c, d) = listOf(before, from, to, after).map(value)
                return b + u * ((c - a) + u * ((2 * a - 5 * b + 4 * c - d) + u * (3 * b - a - 3 * c + d))) / 2
            }
            DrawnPoint(at { it.x }, at { it.y })
        }
    } + points.last()

    private const val STEPS = 6
}

private const val OUTSIDE_CURVE =
    "0,52 13,55 27,63 40,76 54,94 67,114 81,135 94,156 108,180 121,203 134,223 148,238 161,247 175,250 188,246 202,233 " +
        "215,212 229,187 242,158 256,128 269,99 282,74 296,53 309,40 323,36 336,39 350,48 363,63 377,83 390,106"

private const val INSIDE_CURVE =
    "0,178 13,171 27,165 40,160 54,156 67,154 81,153 94,153 108,154 121,164 134,175 148,186 161,195 175,203 188,208 202,210 " +
        "215,206 229,193 242,185 256,174 269,162 282,150 296,140 309,132 323,126 336,121 350,116 363,113 377,111 390,111"
