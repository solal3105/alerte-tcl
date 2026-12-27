package com.alertetcl.shared.models

/**
 * Un écran de l'accueil : un titre, un texte et un bouton. [later] est ce qu'on y touche pour ne pas répondre maintenant.
 */
enum class IntroStep(val title: String, val body: String, val button: String, val later: String? = null) {
    WELCOME(
        title = "Bienvenue dans Lyon Pocket",
        body = "Les bus et les trams de Lyon avancent sur la carte, et chaque arrêt vous donne l'heure des prochains passages.",
        button = "Commencer"
    ),

    /** Chaque ligne touchée est suivie aussitôt. */
    LINES(
        title = "Quelles lignes prenez-vous ?",
        body = "Elles seront en tête de votre liste, et l'application vous préviendra quand elles seront perturbées.",
        button = "Continuer",
        later = "Choisir plus tard"
    ),
    POSITION(
        title = "Où êtes-vous ?",
        body = "Avec votre position, la carte s'ouvre sur les arrêts autour de vous. Elle n'est ni enregistrée, ni envoyée à Lyon Pocket.",
        button = "Utiliser ma position",
        later = "Plus tard"
    ),

    /** Pour qui avait déjà l'application : ce que la mise à jour change. */
    NEWS(
        title = "Le trafic et les horaires ont changé de place",
        body = "Ils sont réunis dans « Lignes et horaires », en bas à gauche de la carte. Les coupures s'y voient " +
            "maintenant sur les rues, et les Vélo'v ont leur onglet.",
        button = "Voir la carte"
    );

    /** Le bouton principal : aux lignes, il attend qu'une ligne soit suivie. */
    fun main(followsLines: Boolean): String? = button.takeIf { this != LINES || followsLines }

    /** Le bouton discret : aux lignes, il laisse la place au principal dès qu'une ligne est suivie. */
    fun skip(followsLines: Boolean): String? = later.takeIf { this != LINES || !followsLines }
}

/** Le véhicule en scène pendant l'accueil : ce que porte sa girouette, son numéro puis sa destination. */
data class IntroVehicle(val model: VehicleModel, val line: String = "", val destination: String? = null)

/**
 * L'accueil des deux applications : les mêmes écrans, les mêmes textes. Un nouveau venu choisit ses lignes et dit s'il
 * donne sa position ; qui avait déjà l'application voit une seule page, une fois par mise à jour qui change [REVISION].
 * Chaque plateforme retient la révision vue (iOS `UserDefaults`, Android `FavoritesStore`).
 */
object Intro {
    /** Révision du contenu : l'augmenter présente une fois [IntroStep.NEWS] à qui avait déjà l'application. */
    const val REVISION = 3

    /** Révision enregistrée tant que l'accueil n'a jamais été vu. */
    const val NEVER_SEEN = 0

    /** À la place des lignes, sans réseau ; on peut réessayer ou choisir plus tard. */
    const val LINES_UNAVAILABLE = "La liste des lignes n'a pas pu être chargée."

    /**
     * Les écrans à montrer au lancement, dans l'ordre ; aucun si [seenRevision] est la dernière. [asksPosition] est faux
     * quand la personne a déjà répondu au téléphone sur sa position.
     */
    fun steps(seenRevision: Int, asksPosition: Boolean): List<IntroStep> = when {
        seenRevision >= REVISION -> emptyList()
        seenRevision > NEVER_SEEN -> listOf(IntroStep.NEWS)
        else -> listOfNotNull(IntroStep.WELCOME, IntroStep.LINES, IntroStep.POSITION.takeIf { asksPosition })
    }

    /** Un seul véhicule à la fois : celui de la dernière ligne choisie, sinon le tram de l'icône. */
    fun vehicle(chosen: List<String>, index: TimetableIndex?): IntroVehicle {
        val line = chosen.lastOrNull() ?: return IntroVehicle(VehicleModel.TRAM)
        return IntroVehicle(VehicleModel.ofLine(line), line, index?.line(line)?.directions?.firstOrNull()?.headsign?.takeIf { it.isNotBlank() })
    }
}
