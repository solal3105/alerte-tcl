package com.alertetcl.shared.design

/**
 * Les miniatures qui restent à peindre, la plus attendue d'abord. La carte redit à chaque passage celles qui lui manquent : pendant
 * qu'elle tourne, le peintre ne perd pas son temps sur des vues déjà dépassées, et chaque véhicule a la sienne à son tour.
 */
class MiniatureOrders {
    private val wanted = mutableMapOf<MiniaturePicture, Double>()
    private val started = mutableSetOf<MiniaturePicture>()
    private val impossible = mutableSetOf<MiniaturePicture>()

    /** Un nouveau passage commence : ce qui n'est pas redemandé ne sert plus. */
    fun renew() = wanted.clear()

    /** @param gap de combien se trompe l'image qu'on montre en attendant ([MiniatureView.gap]) ; rien si on n'en montre aucune. */
    fun ask(picture: MiniaturePicture, gap: Double?) {
        if (picture !in started && picture !in impossible) wanted[picture] = maxOf(gap ?: NOTHING_SHOWN, wanted[picture] ?: 0.0)
    }

    /** La prochaine à peindre ; rien si tout l'est, ou si le peintre a déjà de quoi faire. */
    fun next(): MiniaturePicture? {
        if (started.size >= AT_ONCE) return null
        val next = wanted.maxByOrNull { it.value }?.key ?: return null
        wanted -= next
        started += next
        return next
    }

    /** Le peintre en a fini avec celle-ci ; s'il n'y est pas arrivé, il ne la recommence pas sans fin. */
    fun finish(picture: MiniaturePicture, isPainted: Boolean) {
        started -= picture
        if (!isPainted) impossible += picture
    }

    private companion object {
        /** Une en cours, une prête à suivre. */
        const val AT_ONCE = 2
        const val NOTHING_SHOWN = 360.0
    }
}
