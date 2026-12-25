package com.alertetcl.shared.design

import com.alertetcl.shared.vehicle3d.RADIANS
import kotlin.math.cos
import kotlin.math.sin

/**
 * Le haut de la page « À propos », large de [width] : le tram de l'icône de l'application, en grand, sur le vert et le bleu de
 * l'icône. Les longueurs sont en points, comptées depuis le bord gauche de la page et le bas de la barre d'état.
 */
class AboutOpening(width: Double) {
    /** Le côté de l'icône, si on la voyait en entier, et son centre. */
    private val icon = minOf(400.0, 0.93 * width)
    private val centerX = 0.537 * width
    private val centerY = 0.387 * icon

    /** La hauteur gardée pour le tram ; le nom de l'application vient dessous. */
    val height: Double = 0.79 * icon

    /**
     * Le film du tram ([Film.ABOUT]) : l'icône où il commence se superpose à celle-ci. Il dépasse au-dessus, pour que le tram
     * puisse sauter, et en dessous, pour son ombre.
     */
    val filmWidth: Double = 1.0833 * icon
    val filmLeft: Double = centerX - 0.6 * icon
    val filmTop: Double = centerY - 0.45 * icon

    /** Le secteur bleu : sa pointe derrière le tram, puis ses deux bords, qui sortent loin de la page. */
    val sector: List<DrawnPoint> = DrawnPoint(centerX - 0.1125 * icon, centerY + 0.0525 * icon).let { tip ->
        listOf(tip) + listOf(20.9, 107.5).map { rise -> DrawnPoint(tip.x + FAR * cos(rise * RADIANS), tip.y - FAR * sin(rise * RADIANS)) }
    }

    private companion object {
        const val FAR = 4000.0
    }
}
