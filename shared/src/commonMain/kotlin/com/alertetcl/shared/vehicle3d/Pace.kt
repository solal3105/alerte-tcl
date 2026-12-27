package com.alertetcl.shared.vehicle3d

/**
 * Dit si le téléphone suit, d'après le temps qu'il met à peindre chaque image d'un véhicule. S'il est trop lent, l'image se peint avec
 * moins de points, deux fois au plus : un peu plus douce vaut mieux que saccadée. S'il ne suivait pas même ainsi, la 3D s'arrête :
 * elle ferait attendre toute l'interface, et Android ferme une application qui ne répond plus au doigt. Celui qui peint trois images
 * de suite en plus d'un quart de seconde n'a pas de carte graphique : il s'arrête là, sans qu'on le mesure davantage.
 */
class Pace {
    enum class Advice {
        KEEP,

        /** Peindre avec moitié moins de points. */
        LIGHTEN,

        /** Laisser le dessin à la place de la 3D. */
        STOP
    }

    private var images = 0
    private var spent = 0.0
    private var isWarm = false
    private var reductions = 0

    /** Combien d'images de suite ont duré plus de [LONGEST]. */
    private var endless = 0

    /** Que faire, après une image peinte en [seconds] ? */
    fun after(seconds: Double): Advice {
        endless = if (seconds > LONGEST) endless + 1 else 0
        if (endless == ENDLESS) return Advice.STOP
        images++
        spent += minOf(seconds, LONGEST)
        // Un téléphone lent se reconnaît sans attendre toutes les images de la mesure
        if (images < MEASURED && spent < MEASURED * SLOW) return Advice.KEEP
        val average = spent / images
        images = 0
        spent = 0.0
        if (!isWarm) {
            // Les premières images attendent encore que la carte graphique soit prête : cette mesure ne compte pas
            isWarm = true
            return Advice.KEEP
        }
        val lightest = average / (1 shl (REDUCTIONS - reductions))
        return when {
            lightest > HOPELESS -> Advice.STOP
            average > SLOW && reductions < REDUCTIONS -> {
                reductions++
                isWarm = false
                Advice.LIGHTEN
            }
            else -> Advice.KEEP
        }
    }

    private companion object {
        const val MEASURED = 30
        const val REDUCTIONS = 2

        /** Moins de quarante images par seconde. */
        const val SLOW = 0.025

        /** Moins de vingt images par seconde, une fois allégées autant qu'on le peut. */
        const val HOPELESS = 0.05

        /** Une image ne compte pas pour plus : l'application a pu quitter l'écran pendant qu'elle se peignait. */
        const val LONGEST = 0.25

        /** Les deux premières images peuvent durer autant pendant que la carte graphique se prépare, pas la troisième. */
        const val ENDLESS = 3
    }
}
