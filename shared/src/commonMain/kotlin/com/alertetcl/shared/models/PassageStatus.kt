package com.alertetcl.shared.models

import kotlin.math.max

/**
 * Où en est un passage à un arrêt. Un seul état, calculé par [StopBoard], que lisent la liste des
 * prochains passages, la grille horaire et la carte : un bus à un arrêt de l'usager est « À l'approche »
 * partout, jamais « 3 min » à un endroit et « 22:54 » à un autre.
 */
enum class PassagePhase {
    /** Horaire prévu (fiche horaire ou passage théorique TCL), sans suivi en direct. */
    SCHEDULED,
    /** Suivi en direct, à plus d'une minute. */
    LIVE,
    /** Moins d'une minute, ou l'arrêt de l'usager est le prochain du véhicule, qui y est attendu sous trois minutes. */
    APPROACHING;

    val isLive: Boolean get() = this == LIVE || this == APPROACHING
}

/** Un passage à venir et ce qu'on en sait. */
data class PassageStatus(
    val phase: PassagePhase,
    /**
     * Arrivée retenue (epoch, secondes) : l'estimation tirée de la position du véhicule quand il est
     * reconnu (flux le plus frais), sinon l'annonce TCL, sinon la fiche horaire.
     */
    val arrivalEpoch: Long,
    /** Heure prévue de la course à cet arrêt (minutes de la journée de service) : relie le passage à la grille. */
    val scheduledMinutes: Int?,
    /** Véhicule reconnu pour ce passage, avec sa distance en arrêts. */
    val approach: ApproachingVehicle?,
    /** Destination d'une course qui ne va pas au terminus de la carte (« Debourg », ou une autre branche). */
    val shortDestination: String?,
    /** Départ de la journée de service suivante (fiche horaire, la nuit). */
    val isTomorrow: Boolean = false,
    /** [shortDestination] est le terminus d'une autre branche de la ligne, pas un arrêt en route. */
    val isBranch: Boolean = false
) {
    private fun remainingSeconds(nowEpochMs: Long): Long = arrivalEpoch - nowEpochMs / 1000

    /** Heure exacte « HH:mm ». */
    fun time(): String = TimetableTime.format(TimetableTime.serviceMinutes(arrivalEpoch * 1000))

    /** Vrai quand le gros texte est une heure (départ lointain ou du lendemain) plutôt qu'un délai ou un mot. */
    fun headlineIsTime(nowEpochMs: Long): Boolean =
        (phase == PassagePhase.LIVE || phase == PassagePhase.SCHEDULED) &&
            (isTomorrow || remainingSeconds(nowEpochMs) >= PassageTexts.MINUTES_UNTIL_SECONDS)

    /**
     * Le gros texte : un délai (« 4 min »), un mot (« À l'approche ») ou, pour un départ
     * à plus d'une heure, l'heure. Jamais une heure passée. « ~ » quand la position du véhicule date.
     */
    fun headline(nowEpochMs: Long): String = when (phase) {
        PassagePhase.APPROACHING -> PassageTexts.APPROACHING
        PassagePhase.LIVE, PassagePhase.SCHEDULED -> if (headlineIsTime(nowEpochMs)) time() else {
            val approximate = approach?.vehicle?.positionFreshness(nowEpochMs) == PositionFreshness.AGING
            "${if (approximate) "~" else ""}${max(1L, remainingSeconds(nowEpochMs) / 60)} min"
        }
    }

    /**
     * Ce qui accompagne le gros texte : l'heure exacte quand elle est à venir (« 22:54 », « prévu
     * 23:33 »), « demain » ou « prévu » quand le gros texte est déjà une heure, rien sinon.
     */
    fun caption(nowEpochMs: Long): String? = when {
        headlineIsTime(nowEpochMs) -> if (isTomorrow) PassageTexts.TOMORROW else if (phase == PassagePhase.SCHEDULED) PassageTexts.SCHEDULED else null
        remainingSeconds(nowEpochMs) < 0 -> null
        phase == PassagePhase.SCHEDULED -> "${PassageTexts.SCHEDULED} ${time()}"
        else -> time()
    }

    /** « jusqu'à Debourg » pour une course qui s'arrête avant le terminus, « vers St Germain Gare » pour une course de l'autre branche. */
    val destinationNote: String? get() = shortDestination?.let { if (isBranch) "vers $it" else "jusqu'à $it" }

    /**
     * Où est le véhicule par rapport à l'arrêt de l'usager, compté depuis le dernier arrêt qu'il a
     * atteint : « Dernier arrêt atteint : Génovéfains, votre arrêt est le suivant », « Dernier arrêt atteint :
     * Choulans, encore 2 arrêts avant le vôtre ». Null sans véhicule reconnu.
     */
    val location: String? get() = approach?.run {
        lastStopName?.let { name -> "${VehicleTexts.LAST_STOP} : $name, ${remaining.replaceFirstChar { it.lowercase() }}" } ?: remaining
    }
}

/** Les mots des passages, identiques sur les deux plateformes. */
object PassageTexts {
    /** Au-delà d'une heure, un départ s'écrit à l'heure plutôt qu'en minutes. */
    const val MINUTES_UNTIL_SECONDS = 3600L

    const val APPROACHING = "À l'approche"
    const val SCHEDULED = "prévu"
    const val TOMORROW = "demain"
    const val READING_TIMETABLE = "Chargement des horaires…"
    const val NONE_ANNOUNCED = "Aucun passage annoncé pour l'instant."
    const val NONE_PLANNED = "Aucun passage prévu aujourd'hui ni demain."

    /** Un passage de la liste « En direct » d'une fiche horaire : l'heure exacte, où va la course si elle ne va pas au terminus, où est le véhicule. */
    fun rowDetail(status: PassageStatus, nowEpochMs: Long): String? = joined(status.caption(nowEpochMs), status.destinationNote, status.location)

    /** Sur une ligne ou deux : avec une espace insécable, le point ne commence jamais la seconde. */
    private fun joined(vararg parts: String?): String? = parts.filterNotNull().joinToString("\u00A0· ").ifEmpty { null }

    /** Les heures d'un sens, dans l'ordre et en une phrase, sous son terminus : « Prévu 14:34, puis 14:40 et 14:46 ». Null quand il n'y a rien. */
    fun hours(board: LineBoard, nowEpochMs: Long): String? =
        listOfNotNull(board.first?.caption(nowEpochMs), afterwards(board)).joinToString().ifEmpty { null }?.replaceFirstChar { it.uppercase() }

    /**
     * Ce qui vient après le premier passage : « puis 23:20 et 23:35 », « puis 23:35, dernier à 00:12 », « dernier passage, puis demain 05:12 et
     * 05:30 ». Null quand il n'y a rien.
     */
    fun afterwards(board: LineBoard): String? {
        val last = board.lastDeparture?.let { "dernier à ${it.time()}" }
        val next = board.following.take(if (last == null) 2 else 1)
        // « demain » ne s'écrit que devant le premier passage du lendemain
        val tomorrow = next.firstOrNull { it.isTomorrow }.takeIf { board.first?.isTomorrow != true }
        val times = next.map { if (it === tomorrow) "$TOMORROW ${it.time()}" else it.time() }
        return listOfNotNull(
            "dernier passage".takeIf { board.firstIsLast },
            times.ifEmpty { null }?.joinToString(" et ", prefix = "puis "),
            last
        ).joinToString().ifEmpty { null }
    }
}
