package com.alertetcl.shared.models

import com.alertetcl.shared.design.Film

/**
 * Les tuiles de l'accueil de l'onglet « Autour de moi », dans l'ordre d'affichage : trois types de
 * stationnement et les chantiers. Les Vélo'v ont leur propre onglet. Les textes et les films sont ceux des
 * deux applications.
 */
enum class CityTile(val title: String, val subtitle: String, val parkingType: ParkingType?, val film: Film) {
    PARKING_CAR("Parkings voiture", "Places libres en direct et parcs relais TCL", ParkingType.CAR, Film.PARKING),
    BIKE_RACKS("Arceaux vélos", "Où attacher votre vélo dans la rue", ParkingType.BIKE, Film.BIKE),
    MOTO("Places deux-roues motorisés", "Emplacements réservés aux motos et scooters", ParkingType.MOTORIZED_2W, Film.SCOOTER),
    TRAVAUX("Travaux", "Chantiers en cours sur la voirie et le réseau", null, Film.ROADWORKS);

    /** Celle dont le film passe après le sien : un seul bouge à la fois. */
    val next: CityTile get() = all[(ordinal + 1) % all.size]

    companion object {
        /** Liste ordonnée, exposée telle quelle à Swift. */
        val all: List<CityTile> = entries
    }
}

