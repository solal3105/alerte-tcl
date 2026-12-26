package com.alertetcl.shared.models

/**
 * La barre d'heure de la carte des stations Vélo'v : une seule ligne, l'heure choisie à gauche, la piste
 * au milieu, une croix à droite qui ramène à « Maintenant » quand on l'a quitté. Le curseur va de
 * l'échéance 0, « Maintenant » (l'état réel), à 96, dans 24 h, où les marqueurs deviennent des
 * [VelovForecastMarker]. La barre n'existe que si une prévision est disponible.
 */
data class VelovForecastMapPanel(
    /** « Maintenant », « 23 h », « 8 h 30 » */
    val time: String,
    /** « aujourd'hui » ou « demain » sous l'heure ; null à « Maintenant ». */
    val day: String?,
    /** Ce que lisent les lecteurs d'écran : « Maintenant », « Aujourd'hui à 19 h 45 ». */
    val spoken: String,
    /** Les traits de la piste, de 0 à 1 : les heures rondes toutes les 6 h, sans heure écrite. */
    val marks: List<Double>
) {
    /** Vrai hors de « Maintenant » : la croix qui y ramène s'affiche. */
    val canReset: Boolean get() = day != null

    companion object {
        private const val MARK_HOURS = 6

        /** La barre pour des stations relevées à [originEpochMs], curseur sur [step] (ramené entre 0 et 96). */
        fun at(originEpochMs: Long, step: Int): VelovForecastMapPanel {
            val timeline = VelovForecastTimeline(originEpochMs)
            val shown = VelovForecastTimeline.bounded(step)
            val marks = timeline.ticks(MARK_HOURS).map { it.position }
            if (shown == 0) return VelovForecastMapPanel(VelovForecastTimeline.NOW, null, VelovForecastTimeline.NOW, marks)
            val day = if (timeline.isNextDay(shown)) "demain" else "aujourd'hui"
            val clock = timeline.clock(shown)
            return VelovForecastMapPanel(clock, day, "${day.replaceFirstChar { it.uppercase() }} à $clock", marks)
        }
    }
}
