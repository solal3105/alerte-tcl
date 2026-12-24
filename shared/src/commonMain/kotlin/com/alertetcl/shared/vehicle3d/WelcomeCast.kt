package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.models.IntroVehicle
import com.alertetcl.shared.vehicle3d.WelcomeVehicle.Entrance

/** Les véhicules à l'écran pendant l'accueil : un seul, plus celui qui s'en va quand un autre arrive. */
data class WelcomeCast(val members: List<Member>) {
    data class Member(val id: Int, val vehicle: IntroVehicle, val entrance: Entrance, val isLeaving: Boolean = false)

    constructor(vehicle: IntroVehicle, entrance: Entrance) : this(listOf(Member(0, vehicle, entrance)))

    /** Fait venir [vehicle] ; si celui qui est là est du même modèle, il reste et change de girouette. */
    fun bringing(vehicle: IntroVehicle): WelcomeCast {
        val present = members.last()
        if (present.vehicle.model == vehicle.model) return WelcomeCast(members.dropLast(1) + present.copy(vehicle = vehicle))
        return WelcomeCast(listOf(present.copy(isLeaving = true), Member(present.id + 1, vehicle, Entrance.ROAD)))
    }

    /** Tous s'en vont : l'accueil est fini. */
    fun leaving() = WelcomeCast(members.map { it.copy(isLeaving = true) })

    fun without(id: Int) = WelcomeCast(members.filter { it.id != id })
}
