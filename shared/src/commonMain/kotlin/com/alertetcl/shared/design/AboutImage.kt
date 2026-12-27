package com.alertetcl.shared.design

/**
 * Les images de la page « À propos », dans le dossier `apropos/` que les deux applications embarquent. Celles des projets sont
 * leurs vraies images ; les signes des réseaux sont des formes que la page colore.
 */
enum class AboutImage(val file: String) {
    /** La photo de Solal, plus haute que large, le visage en haut. Elle est de Marie Allenou, pour Rue89Lyon. */
    PORTRAIT("portrait.webp"),
    LINKEDIN("linkedin.webp"),
    INSTAGRAM("instagram.webp"),
    BLUESKY("bluesky.webp"),
    X("x.webp"),

    /** Le plan de Lyon derrière le réseau de « Prochaine ligne », et son signe. */
    NETWORK_MAP("lyon.webp"),
    PROCHAINE_LIGNE("prochaine-ligne.webp"),
    PART_DIEU("part-dieu.webp"),
    OPEN_PROJETS("open-projets.webp"),
    NADIR("nadir.webp")
}
