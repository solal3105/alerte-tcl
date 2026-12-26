package com.alertetcl.shared.design

/**
 * Les miniatures de la carte : laquelle montrer, et lesquelles peindre, la plus attendue d'abord. La carte redit à chaque passage ce
 * qu'elle voudrait montrer : pendant qu'elle tourne, le peintre ne perd pas son temps sur des vues déjà dépassées, et chaque
 * véhicule a la sienne à son tour.
 *
 * @param turns vrai si la carte se tourne du doigt. Quand le peintre n'a plus rien à faire, il fait alors le tour de chaque modèle :
 * elle peut tourner plus vite que lui, chaque véhicule trouve toujours une image proche.
 * @param isPainted vrai si cette image est en mémoire.
 */
class MiniatureOrders(private val turns: Boolean, private val isPainted: (MiniaturePicture) -> Boolean) {
    private val wanted = mutableMapOf<MiniaturePicture, Double>()
    private val ahead = linkedSetOf<MiniaturePicture>()
    private val surrounded = mutableSetOf<MiniaturePicture>()
    private val started = mutableSetOf<MiniaturePicture>()
    private val impossible = mutableSetOf<MiniaturePicture>()

    /** Un nouveau passage commence : ce qui n'est pas redemandé ne sert plus. */
    fun renew() = wanted.clear()

    /**
     * Ce que montre un véhicule qui voudrait [picture] : elle-même, ou en attendant qu'elle soit peinte la meilleure des deux entre
     * son ébauche et celle qu'il montre déjà ([shown]) ; rien s'il n'y a ni l'une ni l'autre.
     */
    fun choose(view: MiniatureView, picture: MiniaturePicture, shown: MiniaturePicture?): MiniaturePicture? {
        surround(picture)
        if (picture == shown || isPainted(picture)) return picture
        val flaw = shown?.let { flaw(it, view) } ?: NOTHING_SHOWN
        val rough = picture.rough
        val isRoughBetter = flaw(rough, view) < flaw - MARGIN
        if (isRoughBetter && isPainted(rough)) {
            ask(picture, flaw(rough, view))
            return rough
        }
        ask(picture, flaw)
        // Pendant que la carte tourne, l'ébauche d'abord : elle servira plus longtemps, et à tous ceux du même modèle
        if (isRoughBetter && shown != null) ask(rough, flaw + 1)
        return shown
    }

    /** Ce qu'on reproche à une image, en degrés : de se tromper de vue, et d'être floue. */
    private fun flaw(picture: MiniaturePicture, view: MiniatureView): Double = view.gap(picture) + if (picture.isRough) BLUR else 0.0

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
    fun afresh() = MiniatureOrders(turns, isPainted)

    private fun ask(picture: MiniaturePicture, flaw: Double) {
        if (picture !in started && picture !in impossible) wanted[picture] = maxOf(flaw, wanted[picture] ?: 0.0)
    }

    private fun surround(picture: MiniaturePicture) {
        if (turns && surrounded.add(picture.rough.copy(direction = 0))) ahead += picture.around.filterNot(isPainted)
    }

    private companion object {
        /** Une en cours, une prête à suivre. */
        const val AT_ONCE = 2
        const val NOTHING_SHOWN = 360.0

        /** Une image nette reste préférée à une ébauche qui montre le véhicule un peu mieux tourné. */
        const val BLUR = 5.0

        /** De combien une image doit être meilleure pour prendre la place de celle qu'il montre : il n'hésite pas entre deux. */
        const val MARGIN = 3.0
    }
}
