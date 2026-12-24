package com.alertetcl.shared.design

import com.alertetcl.shared.models.TransportMode
import kotlin.math.log2

/** Style des tracés de lignes sur la carte, identique sur iOS et Android. */
object MapStyle {
    // ── Grille de zoom (niveaux de carte, identiques sur les deux plateformes) ──
    /** En dessous, chaque véhicule n'est qu'un point coloré ; au-dessus, un disque avec le numéro de ligne et sa flèche. */
    const val ZOOM_VEHICLE_BODY = 13.5
    /** À partir de ce zoom, les arrêts (et, dans l'onglet Parkings, les stations) apparaissent. */
    const val ZOOM_STOPS = 14.5
    /** À partir de ce zoom, les arrêts portent les badges de leurs lignes. */
    const val ZOOM_STOP_BADGES = 16.0
    /** À partir de ce zoom, la carte montre les rues et chaque véhicule devient sa miniature en 3D ([MapMiniature]). */
    const val ZOOM_MINIATURES = 16.0

    /** Niveau de zoom d'une carte iOS : largeur visible en degrés de longitude pour [widthPoints] points d'écran. */
    fun zoomLevel(longitudeDelta: Double, widthPoints: Double): Double =
        log2(360.0 * widthPoints / (256.0 * longitudeDelta))

    /** Épaisseur du tracé selon le mode (points iOS, pixels indépendants de la densité sur Android). */
    fun routeWidth(mode: TransportMode): Double = when (mode) {
        TransportMode.METRO -> 4.0
        TransportMode.TRAMWAY -> 3.5
        TransportMode.FUNICULAR -> 3.0
        TransportMode.BUS_C -> 2.5
        TransportMode.BUS, TransportMode.NAVIGONE -> 2.0
    }

    fun routeWidth(line: String): Double = routeWidth(TransportMode.detectFromLine(line))

    /** Opacité des tracés : la carte reste lisible dessous. */
    val routeOpacity: Double = 0.9

    /** Liseré clair sous le tracé, pour le détacher du fond de carte. */
    val routeCasingExtraWidth: Double = 2.0
    val routeCasingOpacity: Double = 0.6

    // ── Coupures du réseau (règles dans DESIGN.md, « Coupures du réseau ») ──
    /** Fond posé sur la ligne coupée : sa couleur disparaît sous le pointillé. */
    const val CUT_CASING_WIDTH = 7.0
    /** Coupé : points gris (trait d'épaisseur [CUT_DOT_WIDTH], bouts ronds, quasi nul puis un vide). */
    const val CUT_DOT_WIDTH = 3.5
    val CUT_DOT_PATTERN: List<Double> = listOf(0.1, 7.0)
    /** Coupé plus tard aujourd'hui : tirets à la couleur de la ligne. */
    const val SOON_DASH_WIDTH = 4.0
    val SOON_DASH_PATTERN: List<Double> = listOf(7.0, 6.0)

    /** Repère d'une coupure : badge carré de la ligne, de cette hauteur (points iOS, dp Android). */
    const val CUT_MARKER_BADGE = 24.0
    /** Liseré autour du badge (ou des badges d'un repère groupé) et autour du signe. */
    const val CUT_MARKER_RING = 2.0
    /** Diamètre du signe posé en haut à droite du repère, et son débord au-delà du liseré. */
    const val CUT_MARKER_SIGN = 13.0
    const val CUT_MARKER_SIGN_OVERFLOW = 5.0

    /** Largeur du badge d'un repère : carré jusqu'à trois caractères, un peu plus large au-delà (« C20EX »). */
    fun cutMarkerBadgeWidth(line: String, height: Double): Double =
        if (line.length <= 3) height else height * (1 + 0.16 * (line.length - 3))

    /** Taille du numéro dans ce badge, en fraction de sa hauteur. */
    fun cutMarkerFontScale(line: String): Double = when (line.length) {
        0, 1, 2 -> 0.5
        3 -> 0.42
        4 -> 0.34
        else -> 0.29
    }
}
