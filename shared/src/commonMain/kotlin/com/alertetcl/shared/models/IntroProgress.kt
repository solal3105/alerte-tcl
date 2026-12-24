package com.alertetcl.shared.models

import com.alertetcl.shared.vehicle3d.StageArea
import com.alertetcl.shared.vehicle3d.WelcomeCast
import com.alertetcl.shared.vehicle3d.WelcomeVehicle

/**
 * Où en est l'accueil ([Intro]) : l'écran montré, les lignes choisies dans l'ordre, et les véhicules en scène. Chaque geste
 * en rend un nouveau, que les deux plateformes ne font que dessiner.
 */
data class IntroProgress(val steps: List<IntroStep>, val index: Int, val chosen: List<String>, val cast: WelcomeCast) {
    constructor(steps: List<IntroStep>) :
        this(steps, 0, emptyList(), WelcomeCast(Intro.vehicle(emptyList(), null), WelcomeVehicle.Entrance.ICON))

    val step: IntroStep get() = steps[index]
    val canGoBack: Boolean get() = index > 0
    val isLast: Boolean get() = index == steps.lastIndex

    fun next() = copy(index = index + 1)

    fun back() = copy(index = index - 1)

    /** Une ligne vient d'être choisie, ou ne l'est plus : le véhicule de la dernière choisie est en scène. */
    fun choosing(line: String, isChosen: Boolean, network: TimetableIndex?): IntroProgress {
        val chosen = if (isChosen) chosen + line else chosen - line
        return copy(chosen = chosen, cast = cast.bringing(Intro.vehicle(chosen, network)))
    }

    /** L'accueil est fini : la scène se vide. */
    fun leaving() = copy(cast = cast.leaving())

    fun without(id: Int) = copy(cast = cast.without(id))

    /** La place des véhicules sur un écran de [width] sur [height] points : sous la barre d'état, au-dessus de la carte haute de [card]. */
    fun area(width: Double, height: Double, statusBar: Double, card: Double) =
        StageArea(width, height, top = statusBar + if (canGoBack) BACK_BUTTON else 0.0, bottom = height - card)

    companion object {
        /** Ce que le bouton de retour prend en haut de l'écran : les véhicules passent à côté de lui, pas dessous. */
        private const val BACK_BUTTON = 26.0

        /** La hauteur de la carte du bas à l'étape des lignes, dont la liste défile. */
        fun linesCardHeight(screenHeight: Double): Double = minOf(maxOf(0.60 * screenHeight, 430.0), 580.0, tallestCard(screenHeight))

        /** La plus grande hauteur d'une carte : au-delà, son texte défile et le véhicule reste visible. */
        fun tallestCard(screenHeight: Double): Double = screenHeight - 170
    }
}
