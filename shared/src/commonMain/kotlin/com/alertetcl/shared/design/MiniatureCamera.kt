package com.alertetcl.shared.design

import com.alertetcl.shared.vehicle3d.RADIANS
import com.alertetcl.shared.vehicle3d.Sight
import com.alertetcl.shared.vehicle3d.Slant
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin

/**
 * D'où l'on regarde la miniature du véhicule suivi ([MapMiniature]). Sur une carte à plat, on la voit du même angle où qu'elle soit.
 * Inclinée, la carte la montre de là où elle est à l'écran, comme un objet posé sur la chaussée : au fond, plus petite et de plus
 * bas ; devant, plus grande et de plus haut.
 *
 * @param heading le haut de l'écran, en degrés depuis le nord.
 * @param pitch l'inclinaison de la carte, en degrés ; 0 vue d'aplomb.
 * @param shrink de combien le sol rapetisse à chaque point d'écran vers le haut, sa taille au milieu valant 1 ; 0 à plat.
 */
class MiniatureCamera(private val heading: Double, pitch: Double, private val shrink: Double) {
    // Au milieu de l'écran, on la voit d'aussi haut que le sol, sans jamais dépasser la hauteur d'une carte à plat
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
        val flatness = size * down
        val distance = hypot(sideways, away)
        val length = hypot(flatness, distance)
        val direction = bearing - heading
        return MiniatureView(
            sight = Sight(
                direction = direction - atan2(sideways, away) / RADIANS, elevation = atan2(flatness, distance) / RADIANS,
                slant = Slant(
                    a = (away + sideways * sideways * level) / distance, b = -flatness * sideways / distance,
                    c = sideways * down * length / distance, d = away * length / distance
                )
            ),
            size = size, flatness = flatness,
            foot = size * flatness * (MapMiniature.LENGTH * abs(cos(direction * RADIANS)) + abs(sin(direction * RADIANS))) / 2 / MapMiniature.SIDE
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

/** Le véhicule suivi tel que le voit [MiniatureCamera]. */
class MiniatureView internal constructor(
    /** D'où on le voit, pour le peindre. */
    internal val sight: Sight,
    /** Sa taille, comparée à celle qu'il aurait au milieu de l'écran. */
    val size: Double,
    /** De combien la chaussée est aplatie sous lui : un cercle au sol est tant de fois moins haut que large. */
    val flatness: Double,
    /** De son milieu à ses pieds, là où se pose le numéro de sa ligne, en part du côté de l'image au milieu de l'écran. */
    val foot: Double,
)
