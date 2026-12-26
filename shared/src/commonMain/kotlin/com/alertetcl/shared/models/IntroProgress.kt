package com.alertetcl.shared.models

import com.alertetcl.shared.design.StageArea
import com.alertetcl.shared.design.StageShot

/** Comment l'accueil finit : ses véhicules s'en vont, ou celui qui est là fête la position que l'on vient de donner. */
enum class IntroEnding { AWAY, LOCATED }

/**
 * Où en est l'accueil ([Intro]) : l'écran montré, les lignes choisies dans l'ordre, les véhicules en scène, et comment il
 * finit ([ending], nul avant la fin). Chaque geste en rend un nouveau, que les deux plateformes ne font que dessiner.
 */
data class IntroProgress(val steps: List<IntroStep>, val index: Int, val chosen: List<String>, val cast: WelcomeCast, val ending: IntroEnding?) {
    constructor(steps: List<IntroStep>) : this(steps, 0, emptyList(), WelcomeCast(Intro.vehicle(emptyList(), null)), ending = null)

    val step: IntroStep get() = steps[index]
    val canGoBack: Boolean get() = index > 0 && !isOver
    val isLast: Boolean get() = index == steps.lastIndex
    val isOver: Boolean get() = ending != null

    fun next() = copy(index = index + 1)

    fun back() = copy(index = index - 1)

    /** Une ligne vient d'être choisie, ou ne l'est plus : le véhicule de la dernière choisie est en scène. */
    fun choosing(line: String, isChosen: Boolean, network: TimetableIndex?): IntroProgress {
        val chosen = if (isChosen) chosen + line else chosen - line
        return copy(chosen = chosen, cast = cast.bringing(Intro.vehicle(chosen, network)))
    }

    /** L'accueil est fini : le véhicule s'en va, ou reste fêter la position si l'on vient de la donner ([isLocated]). */
    fun ending(isLocated: Boolean) =
        if (isLocated && step == IntroStep.POSITION) copy(ending = IntroEnding.LOCATED, cast = cast.closed()) else copy(ending = IntroEnding.AWAY, cast = cast.leaving())

    /** Les images du véhicule [id] sont peintes. */
    fun welcoming(id: Int) = copy(cast = cast.welcoming(id))

    /** Le véhicule [id] est sorti de l'image. */
    fun without(id: Int) = copy(cast = cast.without(id))

    /**
     * Ce que montre la scène sur un écran de [width] sur [height] points : les véhicules sont sous la barre d'état, au-dessus
     * de la carte du bas, haute de [card]. [mapCenter] est la hauteur où la vraie carte met notre position.
     */
    fun shot(width: Double, height: Double, statusBar: Double, card: Double, mapCenter: Double) =
        StageShot(step, StageArea(width, height, top = statusBar + if (index > 0) BACK_BUTTON else 0.0, bottom = height - card, mapCenter), ending)

    companion object {
        /** Ce que le bouton de retour prend en haut de l'écran : les véhicules passent à côté de lui, pas dessous. */
        private const val BACK_BUTTON = 26.0

        /** La hauteur de la carte du bas à l'étape des lignes, dont la liste défile. */
        fun linesCardHeight(screenHeight: Double): Double = minOf(maxOf(0.60 * screenHeight, 430.0), 580.0, tallestCard(screenHeight))

        /** La plus grande hauteur d'une carte : au-delà, son texte défile et le véhicule reste visible. */
        fun tallestCard(screenHeight: Double): Double = screenHeight - 170
    }
}
