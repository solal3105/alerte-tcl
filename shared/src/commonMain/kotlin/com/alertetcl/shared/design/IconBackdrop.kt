package com.alertetcl.shared.design

import com.alertetcl.shared.vehicle3d.mix
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Le décor de l'icône de l'application, dessiné en grand au premier lancement : un disque vert bordé d'un anneau, avec un
 * secteur bleu. Quand l'accueil commence, le disque s'ouvre jusqu'à remplir l'écran, et la pointe du secteur reste derrière
 * le véhicule. Longueurs en points, sur un écran de [width] sur [height].
 */
class IconBackdrop(private val width: Double, private val height: Double) {
    /** L'icône est un carré de ce côté, centré en ([centerX], [centerY]). */
    val size: Double = minOf(300.0, 0.72 * width, 0.40 * height)
    val centerX: Double = width / 2
    val centerY: Double = 0.44 * height

    /** Où le film du tram ([Film.WELCOME]) se superpose à celui de l'icône, mesuré sur elle. */
    val tram: Placement get() = Placement(centerX + 0.03137 * size, centerY + 0.40268 * size, scale = 0.36690 * size)

    /**
     * Le disque et la pointe de son secteur bleu. L'anneau est un voile blanc sur le bord du disque, de [radius] à
     * [ringRadius]. [shadow] est l'opacité de l'ombre peinte sous le tram de l'icône.
     */
    data class Disc(val x: Double, val y: Double, val radius: Double, val ringRadius: Double, val tipX: Double, val tipY: Double, val shadow: Double) {
        /** L'arc du secteur bleu sur le bord de l'anneau : où il commence, en degrés depuis la droite et vers le bas, et sa longueur. */
        val sectorStart: Double get() = edge(SECTOR_TO)
        val sectorSweep: Double get() = edge(SECTOR_FROM) - sectorStart

        /** Où le bord de l'anneau est coupé par le trait qui part de la pointe, à [rise] degrés au-dessus de l'horizontale. */
        private fun edge(rise: Double): Double {
            val dx = cos(rise * PI / 180)
            val dy = -sin(rise * PI / 180)
            val along = (tipX - x) * dx + (tipY - y) * dy
            val reach = -along + sqrt(along * along + ringRadius * ringRadius - (tipX - x) * (tipX - x) - (tipY - y) * (tipY - y))
            return atan2(tipY - y + reach * dy, tipX - x + reach * dx) * 180 / PI
        }
    }

    /** Le disque ouvert de [opening], de 0 (l'icône) à 1 (tout l'écran) ; la pointe finit à la hauteur [tipY]. */
    fun disc(opening: Double, tipY: Double): Disc {
        val closed = size / SIDE
        val tipX = 0.52 * width
        val open = maxOf(closed, listOf(0.0, width).maxOf { x -> listOf(0.0, height).maxOf { y -> scaleReaching(tipX - x, tipY - y) } })
        val scale = closed * (open / closed).pow(opening)
        val x = mix(centerX - TIP_LEFT * closed, tipX, opening)
        val y = mix(centerY + TIP_DOWN * closed, tipY, opening)
        return Disc(x + TIP_LEFT * scale, y - TIP_DOWN * scale, RADIUS * scale, RING_RADIUS * scale, x, y, 1 - groundShadow(opening))
    }

    /** L'échelle à partir de laquelle le disque couvre un coin, d'où la pointe est à ([dx], [dy]). */
    private fun scaleReaching(dx: Double, dy: Double): Double {
        val along = dx * TIP_LEFT - dy * TIP_DOWN
        val reach = COVERING_RADIUS * COVERING_RADIUS - TIP_LEFT * TIP_LEFT - TIP_DOWN * TIP_DOWN
        return (along + sqrt(along * along + reach * (dx * dx + dy * dy))) / reach
    }

    companion object {
        /** Les deux bords du secteur bleu, en degrés depuis l'horizontale, vers la droite et vers le haut. */
        private const val SECTOR_FROM = 20.9
        private const val SECTOR_TO = 67.9

        // Mesuré sur l'icône, un carré de 1024 points de côté
        private const val SIDE = 1024.0
        private const val RADIUS = 432.0
        private const val RING_RADIUS = 465.0
        /** Où est la pointe du secteur bleu, à gauche et en dessous du centre du disque. */
        private const val TIP_LEFT = 105.5
        private const val TIP_DOWN = 85.5
        /** Un peu moins que le rayon : à l'écran, le bord du disque ne doit pas se voir. */
        private const val COVERING_RADIUS = 428.0

        /** L'ombre du véhicule sur le sol, de 0 à 1 : elle remplace celle de l'icône dès que le disque commence à s'ouvrir. */
        private fun groundShadow(opening: Double): Double = (opening / 0.2).coerceIn(0.0, 1.0)
    }
}
