package com.alertetcl.shared.models

import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.fastDistance2D

/**
 * La fiche compacte d'une station Vélo'v, posée en bas de la carte au toucher, la carte restant visible
 * au-dessus : le nom, la marche depuis la position et la taille de la station, puis l'état du moment, ou,
 * quand la barre d'heure de la carte est ailleurs, la fourchette prévue à cette heure-là
 * ([VelovForecastSheet.readout]) ; ensuite les 24 heures en bande colorée et la période à risque
 * ([VelovForecastSheet.panel]). « Détails » ouvre la fiche complète, « Partir d'ici » un trajet qui part
 * de la station.
 */
object VelovStationCard {
    const val NEXT_HOURS = "Les prochaines 24 heures"
    const val DETAILS = "Détails"
    const val WALK = "À pied"
    const val START_HERE = "Partir d'ici"
    const val CLOSE = "Fermer"

    /** « 3 min à pied · 24 bornes » ; sans position connue, « 24 bornes » seul. */
    fun subtitle(station: VelovStation, from: LatLng?): String =
        listOfNotNull(from?.let { VelovDistances.away(fastDistance2D(it, station.coordinate)) }, capacity(station)).joinToString(" · ")

    /** « 24 bornes », « 1 borne » ; null quand l'exploitant ne donne pas la taille de la station. */
    fun capacity(station: VelovStation): String? =
        station.capacity.takeIf { it > 0 }?.let { if (it > 1) "$it bornes" else "1 borne" }
}
