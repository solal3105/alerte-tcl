package com.alertetcl.shared.design

/**
 * Les miniatures de la carte : laquelle montrer, et lesquelles peindre, la plus attendue d'abord. La carte redit à chaque passage ce
 * qu'elle voudrait montrer : pendant qu'elle tourne, le peintre ne perd pas son temps sur des vues déjà dépassées, et chaque
 * véhicule a la sienne à son tour. Quand il n'a plus rien à faire, il fait le tour de chaque modèle : la carte peut alors tourner
 * plus vite que lui, elle trouve toujours une image proche.
 *
 * @param isPainted vrai si cette image est en mémoire.
 */
class MiniatureOrders(private val isPainted: (MiniaturePicture) -> Boolean) {
    private val wanted = mutableMapOf<MiniaturePicture, Double>()
    private val ahead = linkedSetOf<MiniaturePicture>()
    private val surrounded = mutableSetOf<MiniaturePicture>()
    private val started = mutableSetOf<MiniaturePicture>()
    private val impossible = mutableSetOf<MiniaturePicture>()

    /** Un nouveau passage commence : ce qui n'est pas redemandé ne sert plus. */
    fun renew() = wanted.clear()

    /**
     * Ce que montre un véhicule qui voudrait [picture] : elle-même, ou en attendant qu'elle soit peinte la plus proche de [view] entre
     * son ébauche et celle qu'il montre déjà ([shown]) ; rien s'il n'y a ni l'une ni l'autre.
     */
    fun choose(view: MiniatureView, picture: MiniaturePicture, shown: MiniaturePicture?): MiniaturePicture? {
        surround(picture)
        if (picture == shown || isPainted(picture)) return picture
        val gap = shown?.let(view::gap) ?: NOTHING_SHOWN
        val rough = picture.rough
        val isRoughCloser = view.gap(rough) < gap - MARGIN
        if (isRoughCloser && isPainted(rough)) {
            ask(picture, view.gap(rough))
            return rough
        }
        ask(picture, gap)
        // Pendant que la carte tourne, l'ébauche d'abord : elle servira plus longtemps, et à tous ceux du même modèle
        if (isRoughCloser && shown != null) ask(rough, gap + 1)
        return shown
    }

    /** La prochaine à peindre ; rien si tout l'est, ou si le peintre a déjà de quoi faire. */
    fun next(): MiniaturePicture? {
        if (started.size >= AT_ONCE) return null
        val next = wanted.maxByOrNull { it.value }?.key ?: ahead.firstOrNull() ?: return null
        wanted -= next
        ahead -= next
        started += next
        return next
    }

    /** Le peintre en a fini avec celle-ci ; s'il n'y est pas arrivé, il ne la recommence pas sans fin. */
    fun finish(picture: MiniaturePicture, isPainted: Boolean) {
        started -= picture
        if (!isPainted) impossible += picture
    }

    /** Le peintre s'arrête : ce qu'il n'a pas rendu ne viendra plus, tout est à redemander. */
    fun afresh() = MiniatureOrders(isPainted)

    private fun ask(picture: MiniaturePicture, gap: Double) {
        if (picture !in started && picture !in impossible) wanted[picture] = maxOf(gap, wanted[picture] ?: 0.0)
    }

    private fun surround(picture: MiniaturePicture) {
        if (surrounded.add(picture.rough.copy(direction = 0))) ahead += picture.around.filterNot(isPainted)
    }

    private companion object {
        /** Une en cours, une prête à suivre. */
        const val AT_ONCE = 2
        const val NOTHING_SHOWN = 360.0

        /** De combien de degrés une ébauche doit être plus proche pour prendre la place d'une image. */
        const val MARGIN = 5.0
    }
}
