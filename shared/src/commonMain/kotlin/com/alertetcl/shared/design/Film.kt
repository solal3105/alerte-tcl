package com.alertetcl.shared.design

/**
 * Un petit film de la mascotte sur fond transparent, qui part d'une image fixe et y revient. C'est une vidéo : le téléphone la
 * lit de lui-même, et l'application ne calcule rien. Chaque plateforme a la sienne, de jour et de nuit, au nom [key].
 *
 * @param pixelWidth sa largeur sur [pixelHeight], en pixels ; elle se montre à [DENSITY] pixels par point.
 * @param loopsFrom quand il recommence, il repart de cet instant, en secondes.
 * @param answersFrom quand on le touche, il repart de cet instant ; nul : il ne réagit pas.
 * @param hasNight faux quand il est le même de jour et de nuit.
 */
enum class Film(
    val key: String, private val pixelWidth: Int, private val pixelHeight: Int,
    val loopsFrom: Double = 0.0, val answersFrom: Double? = null, val hasNight: Boolean = true
) {
    /**
     * Le tram de l'icône se réveille, en bondit et nous salue, puis il attend : seule cette attente recommence. L'image fixe
     * est celle de l'icône, de jour ; la scène de l'accueil le place ([WelcomePicture]).
     */
    WELCOME("accueil", 1152, 1152, loopsFrom = 6.3),

    /**
     * En haut de la page « À propos » ([AboutOpening]), le tram de l'icône se réveille et nous salue, puis il attend. Il fait
     * toujours jour dans l'icône.
     */
    ABOUT("apropos", 1040, 880, loopsFrom = 4.75, answersFrom = 0.6, hasNight = false),

    /** Il se gare en marche arrière et frôle le panneau, qui fait un tour sur lui-même. */
    PARKING("parking", 416, 304),

    /** Le vélo se cabre, il veut faire pareil et retombe lourdement. */
    BIKE("velos", 416, 304),

    /** Le scooter démarre, il lui répond, et ils prennent les virages ensemble. */
    SCOOTER("deuxroues", 384, 288),

    /** Le cône saute, et son casque de chantier reste en l'air avant de retomber de travers. */
    ROADWORKS("travaux", 384, 288),

    /** Il pousse la cloche de l'épaule, et elle sonne. */
    BELL("cloche", 352, 288),

    /** Il se penche d'un côté, puis de l'autre, et ne trouve rien. */
    SEARCHING("recherche", 768, 496),

    /** Embêté : le pantographe tombe, les phares vacillent. */
    LOST("panne", 704, 464),

    /** Il dort en respirant, son bonnet de nuit sur la tête. */
    ASLEEP("nuit", 608, 432);

    /** Longueurs en points. */
    val width: Double get() = pixelWidth / DENSITY
    val height: Double get() = pixelHeight / DENSITY

    private companion object {
        const val DENSITY = 3.0
    }
}
