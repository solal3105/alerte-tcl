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
        if (!isOnNetwork(place) || shown?.let { isInView(it, place) } == true) return false
        shown = place
        return true
    }

    companion object {
        /** Le milieu de la ville, pour qui n'a pas donné sa position ou prépare de loin son voyage. */
        val CITY = LatLng(45.764043, 4.835659)

        /** Une position plus vieille peut être celle d'un autre endroit. */
        const val RECENT_SECONDS = 120.0

        /** Autour de quoi prendre une image de la ville, quand le téléphone nous sait à [here] : là, ou le milieu de la ville. */
        fun pictureCenter(here: LatLng?): LatLng = here?.takeIf(::isOnNetwork) ?: CITY

        /** Une image prise autour de [center] sert encore ; sinon, on a changé de quartier depuis. */
        fun stillShows(center: LatLng, here: LatLng?): Boolean = isInView(center, pictureCenter(here))

        /** Le réseau va jusqu'à Roanne, à 68 km. Au-delà, la carte serait vide. */
        private fun isOnNetwork(place: LatLng) = fastDistance2D(CITY, place) <= 80_000.0

        /** À cette distance, on se voit déjà sur la carte : elle ne bouge plus. */
        private fun isInView(center: LatLng, place: LatLng) = fastDistance2D(center, place) < 250.0
    }
}
