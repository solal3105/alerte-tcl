package com.alertetcl.shared.models

import com.alertetcl.shared.design.WelcomePicture

/**
 * Les véhicules de l'accueil : celui qui est là, celui qui s'en va et celui qui va venir. Celui qui est là ne part qu'une fois
 * peintes les images du suivant : même sur un téléphone lent, la scène n'est jamais vide.
 */
data class WelcomeCast(val members: List<Member>) {
    /** Il sort de l'icône de l'application, ou arrive en roulant. */
    enum class Entrance { ICON, ROAD }

    /** Ses images ne sont pas encore peintes, il est là, ou il s'en va. */
    enum class Role { EXPECTED, PRESENT, LEAVING }

    data class Member(val id: Int, val vehicle: IntroVehicle, val entrance: Entrance, val role: Role) {
        /** Ce qu'on en montre ; avec « Réduire les animations » ([isStill]), il n'y a pas de film. */
        fun picture(isStill: Boolean): WelcomePicture = if (entrance == Entrance.ICON && !isStill) WelcomePicture.FILM else WelcomePicture.DRAWING
    }

    constructor(vehicle: IntroVehicle) : this(listOf(Member(0, vehicle, Entrance.ICON, Role.PRESENT)))

    /** Celui qui est là ou, quand l'accueil finit, le dernier à partir : le repère de position se tient à côté de lui. */
    val leader: Member? get() = members.lastOrNull { it.role != Role.EXPECTED }

    /** Fait venir [vehicle] ; si celui qui est là, ou qui allait venir, est du même modèle, il change seulement de girouette. */
    fun bringing(vehicle: IntroVehicle): WelcomeCast {
        val (expected, here) = members.partition { it.role == Role.EXPECTED }
        val leader = here.last()
        if (leader.vehicle.model == vehicle.model) return WelcomeCast(here.dropLast(1) + leader.copy(vehicle = vehicle))
        val next = expected.find { it.vehicle.model == vehicle.model } ?: Member(members.last().id + 1, vehicle, Entrance.ROAD, Role.EXPECTED)
        return WelcomeCast(here + next.copy(vehicle = vehicle))
    }

    /** Les images de celui qui allait venir sont peintes : il prend la place de celui qui est là. */
    fun welcoming(id: Int): WelcomeCast {
        if (members.none { it.id == id && it.role == Role.EXPECTED }) return this
        return WelcomeCast(members.map { it.copy(role = if (it.id == id) Role.PRESENT else Role.LEAVING) })
    }

    /** L'accueil est fini : plus personne ne vient, celui qui est là reste. */
    fun closed() = WelcomeCast(members.filter { it.role != Role.EXPECTED })

    /** L'accueil est fini : tous s'en vont. */
    fun leaving() = WelcomeCast(closed().members.map { it.copy(role = Role.LEAVING) })

    fun without(id: Int) = WelcomeCast(members.filter { it.id != id })
}
