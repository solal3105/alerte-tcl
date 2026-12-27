package com.alertetcl.shared.design

import com.alertetcl.shared.models.TransportMode
import kotlin.math.log2
import kotlin.math.pow

/** Style des tracés de lignes sur la carte, identique sur iOS et Android. */
object MapStyle {
    // ── Grille de zoom (niveaux de carte, identiques sur les deux plateformes) ──
    /** À partir de ce zoom, un chantier montre son emprise (sur iOS, l'écran compte trois kilomètres de haut). */
    const val ZOOM_WORK_AREAS = 13.0
    /** En dessous, chaque véhicule n'est qu'un point coloré ; au-dessus, un disque avec le numéro de ligne et sa flèche. */
    const val ZOOM_VEHICLE_BODY = 13.5
    /** À partir de ce zoom, les arrêts (et, dans l'onglet Parkings, les stations) apparaissent. */
    const val ZOOM_STOPS = 14.5
    /** À partir de ce zoom, les arrêts portent les badges de leurs lignes. */
    const val ZOOM_STOP_BADGES = 16.0
    /** À partir de ce zoom, la carte montre les rues : les véhicules de l'écran les suivent. */
    const val ZOOM_STREETS = 16.0

    /** Niveau de zoom d'une carte iOS : largeur visible en degrés de longitude pour [widthPoints] points d'écran. */
    fun zoomLevel(longitudeDelta: Double, widthPoints: Double): Double =
        log2(360.0 * widthPoints / (256.0 * longitudeDelta))

    /**
     * Le temps, en secondes, entre deux pas des véhicules : de près dix par seconde ; de loin, où ils avancent de moins d'un
     * demi-point par pas et où toute la ville est à l'écran, moins souvent.
     */
    fun vehicleStep(zoom: Double): Double = (0.1 * 2.0.pow(ZOOM_VEHICLE_BODY - zoom)).coerceIn(0.1, 0.5)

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
    /**
     * Ligne coupée en ce moment : des points à sa couleur, de l'épaisseur de son tracé, au lieu du trait
     * plein. Motif en épaisseurs du tracé : un trait presque nul (aux bouts ronds, un point ; MapLibre ne
     * dessine pas un trait de longueur nulle), puis un vide jusqu'au point suivant (MapLibre compte ainsi ;
     * iOS multiplie par l'épaisseur).
     */
    val CUT_DOT_PATTERN: List<Double> = listOf(0.05, 2.2)

    /** Signe d'une coupure posé sur le badge d'une ligne de côté [badge] (points iOS, dp Android) : son diamètre. */
    fun cutSignDiameter(badge: Double): Double = badge * 0.3 + 5.0
    /** Liseré autour de ce signe. */
    const val CUT_SIGN_RING = 2.0
}
