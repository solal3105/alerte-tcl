package com.alertetcl.shared.models

import com.alertetcl.shared.geo.LatLng
import kotlinx.serialization.Serializable

@Serializable
enum class VehicleType(val iconKey: String, val sortOrder: Int) {
    METRO("metro", 0),
    FUNICULAR("funicular", 1),
    TRAM("tram", 2),
    /** Les trambus TB11 et TB12 ; les autres trolleybus roulent sur des lignes C, de type [BUS]. */
    TROLLEY("trolley", 3),
    NAVIGONE("navigone", 4),
    BUS("bus", 5);
}

/** L'arrêt que TCL donne pour un véhicule ([StopFinder.stop]). Sa position date : rien ne dit s'il y est encore, ni quand il y sera. */
@Serializable
data class StopInfo(
    /** « ActIV:StopArea:SP:11518:SYTRAL ». */
    val stopRef: String,
    /** Null tant qu'il est inconnu. */
    val stopName: String? = null,
    /** L'heure prévue du véhicule à cet arrêt (epoch, secondes). */
    val aimedTimeEpoch: Long? = null,
    /** Le véhicule y va ; sinon, c'est le dernier qu'il a atteint. */
    val isAhead: Boolean = false
) {
    /** Identifiant TCL de l'arrêt, commun au GeoServer et aux fiches horaires. */
    val numericId: Int? get() = idOf(stopRef)

    /** Ce qu'il est pour le véhicule : « Dernier arrêt atteint » ou « Prochain arrêt ». */
    val title: String get() = if (isAhead) VehicleTexts.NEXT_STOP else VehicleTexts.LAST_STOP

    /** Le rang du premier arrêt où le véhicule peut encore prendre quelqu'un, quand celui-ci est au rang [known] de son trajet. */
    internal fun nextFrom(known: Int): Int = if (isAhead) known else known + 1

    /** Où est le véhicule, en une phrase : « Dernier arrêt atteint : Bellecour ». Null sans nom d'arrêt. */
    val line: String? get() = stopName?.let { "$title : $it" }

    internal companion object {
        /** « ActIV:StopArea:SP:11518:SYTRAL » → 11518. */
        fun idOf(stopRef: String): Int? = stopRef.split(":").getOrNull(3)?.toIntOrNull()
    }
}

@Serializable
data class Vehicle(
    val id: String,
    val latitude: Double,
    val longitude: Double,
    /** Vers où il va, en degrés depuis le nord ; 0 si on ne le sait pas. */
    val bearing: Double,
    val lineRef: String,
    val lineName: String,
    val vehicleType: VehicleType,
    /** Le terminus de sa course ; null tant qu'il est inconnu ([StopFinder]). */
    val destination: String?,
    /** Sens SIRI normalisé : "A" aller, "R" retour, "" inconnu (cf. DirectionMatching). */
    val direction: String = "",
    val delay: Int,
    val recordedAtEpoch: Long? = null,
    val knownStop: StopInfo? = null
) {
    val coordinate: LatLng get() = LatLng(latitude, longitude)

    /** Numéro de parc extrait du VehicleRef SIRI (ex. "ActIV:Vehicle:Bus:1512:LOC" → "1512"). */
    val fleetNumber: String? get() = id.split(":").getOrNull(3)?.takeIf { it.isNotEmpty() }

    /** Ponctualité en une phrase (« 2 min de retard », « À l'heure »), cf. [VehicleTexts]. */
    val delayText: String get() = VehicleTexts.punctuality(delay)

    /** Retard ou avance d'au moins une minute : la ponctualité s'écrit alors en orange. */
    val isOffSchedule: Boolean get() = VehicleTexts.isOffSchedule(delay)

    /** Son heure à cet arrêt (epoch, secondes) : l'horaire prévu corrigé du retard constaté. Null quand TCL ne donne pas d'horaire. */
    val knownStopTimeEpoch: Long? get() = knownStop?.aimedTimeEpoch?.plus(delay)

    /** Âge de la dernière position transmise par TCL (RecordedAtTime SIRI), en secondes. */
    fun positionAgeSeconds(nowEpochMs: Long): Long? =
        recordedAtEpoch?.let { (nowEpochMs / 1000 - it).coerceAtLeast(0) }

    /**
     * Fraîcheur de la position, pour l'affichage (couleur de l'étiquette et de la fiche).
     * Le flux SIRI TCL republie chaque véhicule toutes les ~15-60 s ; passé
     * [HIDE_AFTER_SECONDS] sans nouvelle position, elle est obsolète : le véhicule
     * quitte la carte et sa fiche, si elle est ouverte, le signale.
     */
    fun positionFreshness(nowEpochMs: Long): PositionFreshness {
        val age = positionAgeSeconds(nowEpochMs) ?: return PositionFreshness.FRESH
        return when {
            age < 45                 -> PositionFreshness.FRESH
            age < HIDE_AFTER_SECONDS -> PositionFreshness.AGING
            else                     -> PositionFreshness.STALE
        }
    }

    /** L'âge de la position : « position d'il y a 1 min 10 ». Null quand TCL ne le donne pas. */
    fun ageLine(nowEpochMs: Long): String? = positionAgeSeconds(nowEpochMs)?.let { "position d'il y a ${formattedAge(it)}" }

    /** Le même, seulement quand elle n'est plus fraîche : ailleurs que dans la fiche du véhicule, une position récente ne mérite pas d'être rappelée. */
    fun stalenessLine(nowEpochMs: Long): String? = ageLine(nowEpochMs)?.takeIf { positionFreshness(nowEpochMs) != PositionFreshness.FRESH }

    /** False dès que la position est obsolète : le véhicule n'est plus dessiné sur la carte. */
    fun isShownOnMap(nowEpochMs: Long): Boolean = positionFreshness(nowEpochMs) != PositionFreshness.STALE

    companion object {
        /** Délai sans nouvelle position transmise par TCL au-delà duquel un véhicule disparaît de la carte. */
        const val HIDE_AFTER_SECONDS = 90L

        /** Formate un âge en texte court ("12 s", "1 min 30", "4 min"). */
        fun formattedAge(seconds: Long): String {
            if (seconds < 60) return "$seconds s"
            val m = seconds / 60
            val r = seconds % 60
            if (m >= 5 || r == 0L) return "$m min"
            return "$m min ${r.toString().padStart(2, '0')}"
        }
    }
}

enum class PositionFreshness {
    FRESH, AGING, STALE;

    /** Couleur d'état associée (jetons partagés, variantes claire et sombre). */
    val color: com.alertetcl.shared.design.ThemedColor get() = when (this) {
        FRESH -> com.alertetcl.shared.design.AppColors.fresh
        AGING -> com.alertetcl.shared.design.AppColors.aging
        STALE -> com.alertetcl.shared.design.AppColors.stale
    }
}
