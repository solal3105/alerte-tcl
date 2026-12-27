package com.alertetcl.shared.design

import com.alertetcl.shared.models.VehicleJourney
import kotlin.math.min

/**
 * La ligne sur laquelle le véhicule d'une fiche est posé, d'un bord à l'autre d'un écran large de [width] points : l'arrêt derrière lui à gauche,
 * celui où il va à droite. [slide] va de 1 à 0 quand il vient de passer un arrêt : sous lui, la ligne avance d'un intervalle.
 */
class JourneyTrack(width: Double, journey: VehicleJourney, slide: Double) {
    /** Les bords de la ligne : ceux de l'écran, ou le départ et le terminus de la course. */
    val start: Double
    val end: Double

    /** On ne sait pas où il va : la ligne s'efface devant lui. */
    val fadesAhead: Boolean = journey.next == null

    /** Les arrêts, à leur place du moment. */
    val rings: List<TrackRing>

    init {
        val behind = MARGIN + TrackStop.BEHIND.size / 2
        val interval = width - MARGIN - TrackStop.AHEAD.size / 2 - behind
        val last = behind + slide * interval
        val next = last + interval
        start = if (journey.isLeaving) last else 0.0
        end = if (journey.isLastLeg) next else width
        rings = listOfNotNull(
            TrackRing(last - interval, 0.0).takeIf { slide > 0 },
            TrackRing(last, slide).takeIf { journey.last != null },
            TrackRing(next, 1.0).takeIf { journey.next != null }
        )
    }

    companion object {
        /** L'épaisseur de la ligne, et de combien le véhicule s'y enfonce. */
        const val RAIL = 7.0
        const val SUNK = 5.0

        /** De quoi séparer le véhicule du texte au-dessus, et la ligne du nom des arrêts en dessous. */
        const val ABOVE = 12.0
        const val BELOW = 11.0

        /** Du bord de la fiche à celui d'un arrêt. */
        const val MARGIN = 22.0

        /** Ce qui est derrière le véhicule s'efface. */
        const val PASSED = 0.34

        /** Le temps que met la ligne à avancer d'un intervalle, en secondes. */
        const val SLIDE_SECONDS = 0.9
    }
}

/** Un arrêt sur cette ligne, son milieu à [x] points du bord : [nearness] vaut 1 devant le véhicule, 0 derrière lui. */
class TrackRing internal constructor(val x: Double, nearness: Double) {
    val size: Double = between(TrackStop.BEHIND.size, TrackStop.AHEAD.size, nearness)
    val border: Double = between(TrackStop.BEHIND.border, TrackStop.AHEAD.border, nearness)
    val opacity: Double = between(JourneyTrack.PASSED, 1.0, nearness)

    private fun between(behind: Double, ahead: Double, nearness: Double) = behind + (ahead - behind) * nearness
}

/** Un arrêt dessiné sur une ligne : un anneau de [size] points, son trait de [border] ; plein quand le trait va jusqu'au milieu. */
enum class TrackStop(val size: Double, val border: Double) {
    /** Dans la fiche d'un véhicule, celui où il va et celui qu'il a quitté. */
    AHEAD(23.0, 6.0),
    BEHIND(16.0, 4.0),

    /** Dans la fiche d'un arrêt, cet arrêt et ceux d'avant. */
    YOURS(20.0, 5.5),
    BEFORE_YOURS(11.0, 2.5),

    /** Dans une liste d'arrêts : l'un d'eux, un bout de la ligne, celui de l'usager. */
    LISTED(12.0, 3.0),
    LISTED_END(13.0, 6.5),
    LISTED_YOURS(17.0, 8.5);

    companion object {
        /** L'épaisseur de la ligne dans une liste, la place qu'elle y prend, et la hauteur d'une rangée. */
        const val LIST_RAIL = 4.0
        const val LIST_WIDTH = 20.0
        const val LIST_ROW = 44.0

        fun listed(isEnd: Boolean, isYours: Boolean): TrackStop = if (isYours) LISTED_YOURS else if (isEnd) LISTED_END else LISTED
    }
}

/**
 * Où en est un véhicule qui vient à un arrêt, sur une voie large de [width] points dont cet arrêt est le bout. L'échelle est la même pour toutes
 * les lignes, un intervalle par arrêt : d'une carte à l'autre, le plus à droite est le plus proche. [stopsBefore] : les arrêts qu'il fera avant.
 */
class ApproachTrack(width: Double, stopsBefore: Int) {
    private val segment = (width - TrackStop.YOURS.size / 2 - VEHICLE_WIDTH) / (MAX_STOPS + LEAD)

    /** Le milieu de l'arrêt de l'usager. */
    val yours: Double = width - TrackStop.YOURS.size / 2

    /** Ceux d'avant, de gauche à droite. */
    val stops: List<Double> = (MAX_STOPS downTo 1).map { yours - it * segment }

    /** L'avant du véhicule : entre le dernier arrêt atteint et le prochain. */
    val front: Double = yours - (min(stopsBefore, MAX_STOPS) + LEAD) * segment

    /** Il lui reste plus d'arrêts qu'on n'en dessine : la voie est en pointillés devant lui, jusqu'au premier. */
    val isCut: Boolean = stopsBefore > MAX_STOPS

    companion object {
        const val RAIL = 5.0

        /** Le véhicule, de profil, posé sur la voie. */
        const val VEHICLE_WIDTH = 54.0
        const val VEHICLE_HEIGHT = 34.0

        /** Depuis le bas du dessin : le milieu de la voie, les roues, et le haut de tout. */
        const val AXIS = 10.0
        const val WHEELS = 8.5
        const val HEIGHT = WHEELS + VEHICLE_HEIGHT

        /** La voie paraît peu à peu, à gauche. */
        const val FADE_IN = 30.0

        /** Les arrêts dessinés avant celui de l'usager, et la part d'intervalle qui sépare le véhicule du prochain. */
        private const val MAX_STOPS = 4
        private const val LEAD = 0.35
    }
}
