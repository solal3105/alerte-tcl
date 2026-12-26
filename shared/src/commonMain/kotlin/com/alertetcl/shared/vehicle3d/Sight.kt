package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.geo.turn

/**
 * D'où l'on voit un véhicule de la carte.
 *
 * @param direction vers où il va, en degrés depuis le haut de l'image.
 * @param elevation de combien on le regarde de haut, en degrés.
 */
internal data class Sight(val direction: Double, val elevation: Double, val slant: Slant) {
    /** Entre cette vue et [goal], à la part [k] du chemin, en tournant du côté le plus court. */
    fun toward(goal: Sight, k: Double): Sight {
        if (k >= 1) return goal
        return Sight(
            direction + turn(from = direction, to = goal.direction) * k, mix(elevation, goal.elevation, k),
            Slant(mix(slant.a, goal.slant.a, k), mix(slant.b, goal.slant.b, k), mix(slant.c, goal.slant.c, k), mix(slant.d, goal.slant.d, k))
        )
    }
}

/**
 * Comment penche l'image d'un objet vu sur le côté de l'écran, autour du point où il est posé : le point (x, y), y vers le haut,
 * va en (a·x + c·y, b·x + d·y).
 */
internal data class Slant(val a: Double, val b: Double, val c: Double, val d: Double)
