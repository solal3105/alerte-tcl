package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.design.MapMiniature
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

    /** L'appareil photo qui le voit ainsi sur une image de [pixels] points de côté, le sol à la place voulue par [MapMiniature]. */
    fun camera(pixels: Int, middle: Double) = Camera3D(
        azimuth = direction - 180, elevation = elevation, distance = 24.0, target = Vec3(0.0, middle, 0.0),
        scale = pixels / MapMiniature.SIDE, x = pixels / 2.0, y = pixels * MapMiniature.GROUND, slant = slant
    )
}

/**
 * Comment penche l'image d'un objet vu sur le côté de l'écran, autour du point où il est posé : le point (x, y), y vers le haut,
 * va en (a·x + c·y, b·x + d·y).
 */
internal data class Slant(val a: Double, val b: Double, val c: Double, val d: Double)
