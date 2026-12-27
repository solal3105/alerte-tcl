package com.alertetcl.shared.geo

/**
 * Vers où sont tournés les véhicules dont TCL ne dit pas le cap ([com.alertetcl.shared.models.StopFinder.stop]) : dans le sens où ils ont
 * avancé depuis leur position précédente, qu'ils gardent à l'arrêt. Un véhicule qu'on voit pour la première fois est tourné vers là où il va.
 *
 * Il lit un relevé de positions à la fois : rien n'y est prévu pour deux lectures en même temps.
 */
class Headings {
    private class Sight(val place: Flat, val bearing: Double)

    private val sights = HashMap<String, Sight>()

    /**
     * Le cap du véhicule [id], en degrés depuis le nord ; 0 si rien ne le dit.
     *
     * @param goals où il va, du plus proche au plus lointain : son prochain arrêt, puis son terminus, vers lequel il est tourné quand il
     * attend à son premier arrêt.
     */
    fun of(id: String, place: LatLng, goals: List<LatLng>): Double {
        val here = flat(place)
        val last = sights[id]?.takeIf { it.place.distanceTo(here) < LOST }
        if (last != null && last.place.distanceTo(here) < STILL) return last.bearing
        val way = if (last != null) here - last.place else goals.map(::flat).firstOrNull { it.distanceTo(here) > AT_STOP }?.minus(here)
        // Sans cap, il reste à voir pour la première fois
        val bearing = way?.bearing ?: return 0.0
        sights[id] = Sight(here, bearing)
        return bearing
    }

    companion object {
        /** En deçà, en mètres, il n'a pas avancé : c'est le bruit du GPS. */
        private const val STILL = 20.0

        /** Au-delà, sa position précédente date d'une autre course, ou d'avant une longue pause de l'application. */
        private const val LOST = 1000.0

        /** En deçà, il est à cet arrêt. */
        private const val AT_STOP = 60.0

        /**
         * Un cap que l'on connaît, de 0 exclu à 360 : partout dans l'application, 0 est celui qu'on ne connaît pas, alors que TCL écrit
         * ainsi le plein nord, vers où va un véhicule sur soixante.
         */
        fun known(degrees: Double): Double = degrees.mod(360.0).let { if (it == 0.0) 360.0 else it }
    }
}
