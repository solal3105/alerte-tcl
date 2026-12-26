package com.alertetcl.shared.vehicle3d

import kotlinx.serialization.Serializable

/** Les cotes d'un modèle dont les gestes et le dessin ont besoin, dans l'unité du modèle. */
@Serializable
internal class ModelSizes(
    /** Hauteur du sol sous le modèle. */
    val ground: Double,
    val eye: Double,
    val lamp: Double,
    /** Rayon d'une roue, sa distance au milieu du véhicule et la hauteur de son essieu. */
    val wheel: Double,
    val wheelX: Double,
    val axleZ: Double,
    /** Rayons de la calotte d'une paupière, dehors et dedans. */
    val lidOuter: Double = 0.0,
    val lidInner: Double = 0.0,
)
