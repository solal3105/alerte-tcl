package com.alertetcl.shared.design

import com.alertetcl.shared.geo.turn
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.RADIANS
import com.alertetcl.shared.vehicle3d.Sight
import com.alertetcl.shared.vehicle3d.Slant
import com.alertetcl.shared.vehicle3d.StageLight
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * D'où l'on regarde les miniatures ([MapMiniature]). Sur une carte à plat, on les voit toutes du même angle. Inclinée, la carte
 * montre chacune de là où elle est à l'écran, comme un objet posé sur la chaussée : au fond, plus petite et de plus bas ; devant,
 * plus grande et de plus haut.
 *
 * @param heading le haut de l'écran, en degrés depuis le nord.
 * @param pitch l'inclinaison de la carte, en degrés ; 0 vue d'aplomb.
 * @param shrink de combien le sol rapetisse à chaque point d'écran vers le haut, sa taille au milieu valant 1 ; 0 à plat.
 */
class MiniatureCamera(private val heading: Double, pitch: Double, private val shrink: Double) {
    // Au milieu de l'écran, on les voit d'aussi haut que le sol, sans jamais dépasser la hauteur d'une carte à plat
    private val elevation = -SOFTNESS * ln(exp(-MapMiniature.ELEVATION / SOFTNESS) + exp((pitch - 90) / SOFTNESS))
    private val down = sin(elevation * RADIANS)
    private val level = cos(elevation * RADIANS)

    /**
     * Le véhicule qui va vers [bearing], en degrés depuis le nord.
     *
     * @param right sa place à l'écran, depuis le milieu et dans l'unité de [shrink] ; [up] de même, vers le haut. Là où la carte ne
     * sait pas la dire, derrière nous par exemple, on le voit comme au milieu.
     */
    fun view(bearing: Double, right: Double, up: Double): MiniatureView {
        if (!right.isFinite() || !up.isFinite()) return view(bearing, right = 0.0, up = 0.0)
        val size = (1 - up * shrink).coerceIn(SMALLEST, LARGEST)
        val sideways = right * shrink * down / level
        val away = level + (1 - size) * down * down / level
        val sin = sin((bearing - heading) * RADIANS)
        val cos = cos((bearing - heading) * RADIANS)
        val flatness = size * down
        val level3D = hypot(sideways, away)
        val length = hypot(flatness, level3D)
        val sight = Sight(
            direction = bearing - heading - atan2(sideways, away) / RADIANS, elevation = atan2(flatness, level3D) / RADIANS,
            slant = Slant(
                a = (away + sideways * sideways * level) / level3D, b = -flatness * sideways / level3D,
                c = sideways * down * length / level3D, d = away * length / level3D
            )
        )
        return MiniatureView(
            sight = sight,
            direction = sight.direction,
            elevation = sight.elevation,
            size = size, flatness = flatness,
            ahead = Axis(size * (sin - sideways * level * cos), size * flatness * cos),
            aside = Axis(size * (cos + sideways * level * sin), -size * flatness * sin),
            above = Axis(size * sideways * down, size * away)
        )
    }

    private companion object {
        /** Le passage de la vue à plat à celle du sol se fait en douceur, sur quelques degrés. */
        const val SOFTNESS = 4.0

        /** Tout au fond, un véhicule reste reconnaissable ; tout devant, il ne cache pas la rue. */
        const val SMALLEST = 0.35
        const val LARGEST = 1.8
    }
}

/** Une longueur du véhicule telle qu'on la voit : vers la droite et vers le haut de l'écran, en largeurs de véhicule. */
internal class Axis(val x: Double, val y: Double) {
    operator fun plus(other: Axis) = Axis(x + other.x, y + other.y)
    operator fun times(factor: Double) = Axis(x * factor, y * factor)
}

/** Un véhicule de la carte vu de [MiniatureCamera]. */
class MiniatureView internal constructor(
    /** D'où on le voit, pour le peindre. */
    internal val sight: Sight,
    /** Vers où il va, et de combien on le regarde de haut, en degrés. */
    private val direction: Double,
    private val elevation: Double,
    /** Sa taille, comparée à celle qu'il aurait au milieu de l'écran. */
    val size: Double,
    /** De combien la chaussée est aplatie sous lui : un cercle au sol est tant de fois moins haut que large. */
    val flatness: Double,
    /** Ses trois longueurs : vers l'avant, vers sa droite et vers son toit. */
    private val ahead: Axis,
    private val aside: Axis,
    private val above: Axis,
) {
    /** De son milieu à ses pieds, là où se pose le numéro de sa ligne, en part du côté de l'image. */
    val foot: Double = (MapMiniature.LENGTH * abs(ahead.y) + abs(aside.y)) / 2 / MapMiniature.SIDE

    /**
     * L'image à montrer : la plus proche de cette vue parmi celles qui se peignent. Celle qu'il montre ([shown]) reste tant
     * qu'elle convient encore : elle ne tremble pas entre deux.
     *
     * @param side le côté de l'image au milieu de l'écran, en points ([MapMiniature.side]).
     */
    fun picture(model: VehicleModel, light: StageLight, side: Double, density: Double, shown: MiniaturePicture?): MiniaturePicture {
        val kept = shown?.takeIf { gap(it) < 0.8 * STEP }
        return MiniaturePicture(
            model, light, MapMiniature.pixels(side * size, density),
            direction = kept?.direction ?: ((direction / STEP).roundToInt() * STEP).mod(360),
            elevation = kept?.elevation ?: ((elevation / STEP).roundToInt() * STEP).coerceIn(LOWEST, HIGHEST)
        )
    }

    /** De combien cette image se trompe de vue, en degrés. */
    fun gap(picture: MiniaturePicture): Double =
        max(abs(turn(picture)), abs(elevation.coerceIn(LOWEST.toDouble(), HIGHEST.toDouble()) - picture.elevation))

    /** De combien il a tourné depuis cette image, en degrés. */
    private fun turn(picture: MiniaturePicture): Double = turn(from = picture.direction.toDouble(), to = direction)

    /**
     * Ce qui redresse [picture] pour qu'elle montre exactement cette vue : ses trois longueurs y tombent là où on les voit, au plus
     * juste pour celles qui comptent le plus. Entre deux images, le véhicule tourne et s'incline ainsi sans à-coups. Une image
     * tournée de trop deviendrait une lame : au-delà de [FURTHEST], il attend la suivante.
     */
    fun stretch(picture: MiniaturePicture): Stretch {
        val sin = sin(picture.direction * RADIANS)
        val cos = cos(picture.direction * RADIANS)
        val down = sin(picture.elevation * RADIANS)
        val turn = turn(picture)
        val late = (turn - turn.coerceIn(-FURTHEST, FURTHEST)) * RADIANS
        val fit = Fit()
        fit.add(Axis(sin, cos * down), ahead * cos(late) + aside * -sin(late), MapMiniature.LENGTH / 2)
        fit.add(Axis(cos, -sin * down), aside * cos(late) + ahead * sin(late), 0.5)
        fit.add(Axis(0.0, cos(picture.elevation * RADIANS)), above, HEIGHT)
        return fit.stretch()
    }

    /** Cherche la déformation qui envoie au mieux des longueurs de l'image sur celles qu'on veut voir (moindres carrés). */
    private class Fit {
        private var xx = 0.0
        private var xy = 0.0
        private var yy = 0.0
        private var rightX = 0.0
        private var rightY = 0.0
        private var upX = 0.0
        private var upY = 0.0

        /** @param reach jusqu'où va le véhicule dans ce sens : une erreur s'y voit d'autant plus. */
        fun add(drawn: Axis, seen: Axis, reach: Double) {
            val weight = reach * reach
            xx += weight * drawn.x * drawn.x
            xy += weight * drawn.x * drawn.y
            yy += weight * drawn.y * drawn.y
            rightX += weight * seen.x * drawn.x
            rightY += weight * seen.x * drawn.y
            upX += weight * seen.y * drawn.x
            upY += weight * seen.y * drawn.y
        }

        fun stretch(): Stretch {
            val area = xx * yy - xy * xy
            return Stretch(
                a = (rightX * yy - rightY * xy) / area, b = (upY * xy - upX * yy) / area,
                c = (rightX * xy - rightY * xx) / area, d = (upY * xx - upX * xy) / area
            )
        }
    }

    private companion object {
        /** Les images se peignent tous les cinq degrés, en tournant comme en s'inclinant. */
        const val STEP = 5
        const val LOWEST = 10
        const val HIGHEST = 65

        /** De combien de degrés une image peut tourner en restant jolie. */
        const val FURTHEST = 25.0

        /** La hauteur d'un véhicule, en largeurs de véhicule. */
        const val HEIGHT = 1.2
    }
}

/**
 * Une miniature à peindre : [model] tourné vers [direction] et vu de [elevation], en degrés, sur [pixels] points de côté.
 *
 * @param isRough vrai pour une ébauche, à montrer en attendant mieux : petite, elle se garde sans peser.
 */
data class MiniaturePicture(
    val model: VehicleModel, val light: StageLight, val pixels: Int, val direction: Int, val elevation: Int, val isRough: Boolean = false,
) {
    /** L'ébauche la plus proche de cette vue, parmi celles qui font le tour du véhicule ([around]). */
    internal val rough: MiniaturePicture
        get() = copy(
            pixels = ROUGH_PIXELS, direction = ((direction.toDouble() / ROUGH_STEP).roundToInt() * ROUGH_STEP).mod(360),
            elevation = if (elevation < (LOW + HIGH) / 2) LOW else HIGH, isRough = true
        )

    /** Les ébauches qui font le tour du véhicule : avec elles, il n'est jamais loin d'une image, aussi vite que la carte tourne. */
    internal val around: List<MiniaturePicture> get() = rough.let { rough -> (0 until 360 step ROUGH_STEP).map { rough.copy(direction = it) } }

    private companion object {
        const val ROUGH_PIXELS = 200
        const val ROUGH_STEP = 15

        /** Carte inclinée, et carte à plat. */
        const val LOW = 25
        const val HIGH = 45
    }
}

/**
 * Une image étirée, penchée ou tournée autour du véhicule, y vers le bas : le point (x, y) va en (a·x + c·y, b·x + d·y).
 */
class Stretch internal constructor(val a: Double, val b: Double, val c: Double, val d: Double) {
    /**
     * Au plus proche, pour une carte qui ne sait pas déformer une image : de combien de degrés la tourner, dans le sens des
     * aiguilles d'une montre, et de combien l'agrandir.
     */
    val turn: Double = atan2(b - c, a + d) / RADIANS
    val scale: Double = hypot(a + d, b - c) / 2
}
