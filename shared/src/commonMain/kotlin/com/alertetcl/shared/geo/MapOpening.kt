package com.alertetcl.shared.geo

/**
 * Où s'ouvre une carte : d'un coup là où le téléphone nous savait en dernier, même si cela date, puis là où l'on est vraiment si c'est
 * ailleurs. En attendant de le savoir, elle dessinait toute la ville, puis plongeait sur nous au moment où le téléphone a le plus à faire.
 */
class MapOpening {
    private var shown: LatLng? = null

    /** Vrai dès qu'on sait où l'on est : la carte ne nous suit pas ensuite. */
    var isSettled = false
        private set

    /** Vrai si la carte doit aller à cette position, connue depuis [ageSeconds]. */
    fun goesTo(place: LatLng, ageSeconds: Double): Boolean {
        if (isSettled) return false
        isSettled = ageSeconds < RECENT_SECONDS
        if (fastDistance2D(CITY, place) > NETWORK_METERS) return false
        if (shown?.let { fastDistance2D(it, place) < IN_VIEW_METERS } == true) return false
        shown = place
        return true
    }

    companion object {
        /** Le milieu de la ville, pour qui n'a pas donné sa position ou prépare de loin son voyage. */
        val CITY = LatLng(45.764043, 4.835659)

        /** Une position plus vieille peut être celle d'un autre endroit. */
        const val RECENT_SECONDS = 120.0

        /** À cette distance, on se voit déjà sur la carte : elle ne bouge plus. */
        private const val IN_VIEW_METERS = 250.0

        /** Le réseau va jusqu'à Roanne, à 68 km. Au-delà, la carte serait vide. */
        private const val NETWORK_METERS = 80_000.0
    }
}
