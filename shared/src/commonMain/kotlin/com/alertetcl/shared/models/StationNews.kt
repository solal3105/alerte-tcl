package com.alertetcl.shared.models

import com.alertetcl.shared.util.LYON_TIME
import com.alertetcl.shared.util.parsePassageEpoch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable

/** Les ascenseurs et les escaliers mécaniques que TCL dit indisponibles, tels que le relais les donne (`/equipements`). */
@Serializable
data class StationOutagesFile(
    val format: Int,
    /** Quand TCL a mis cette liste à jour, à l'heure de Lyon ; null quand elle est vide. */
    val updated: String? = null,
    val outages: List<StationOutage> = emptyList()
)

@Serializable
data class StationOutage(
    val type: String,
    /** Le nom que ce flux donne à la station, souvent différent de celui de ses arrêts (« Flachet » / « Flachet - Alain Gilles »). */
    val station: String,
    /** Les quais de la station ; vide pour celles du tram, que Grand Lyon ne relie pas à leurs quais. */
    val quays: List<Int> = emptyList(),
    /** Ce que l'équipement relie : « du quai direction Perrache jusqu'à la sortie cours Emile Zola ». */
    val place: String = "",
    val cause: String = "",
    /** Le retour annoncé, à l'heure de Lyon. */
    val end: String? = null,
    /** Comment faire sans lui. TCL écrit « . » quand elle n'a rien à dire. */
    val advice: String = ""
) {
    internal val isLift: Boolean get() = type == "ASCENSEUR"
}

/** Un équipement indisponible, tel qu'il s'écrit. */
data class EquipmentNotice(
    val isLift: Boolean,
    val title: String,
    /** Ce qu'il relie. */
    val place: String?,
    /** Quand TCL annonce son retour ; null quand l'heure annoncée est passée. */
    val back: String?,
    /** Le conseil de TCL pour s'en passer. */
    val advice: String?
)

/** Ce que la fiche d'un arrêt dit de ses équipements. [title] manque quand aucun n'est signalé, [allClear] quand on ne peut pas l'affirmer. */
data class StopEquipment(val title: String?, val notices: List<EquipmentNotice>, val allClear: String?)

/** Une station d'une ligne où des ascenseurs sont indisponibles. */
data class StationLifts(val station: String, val notices: List<EquipmentNotice>)

/**
 * Les équipements indisponibles des stations, et quand on l'a appris. Grand Lyon ne publie que ceux qui ne marchent pas, jamais la liste de
 * tous : l'application ne dit donc pas qu'une station a un ascenseur, seulement qu'aucune panne n'y est signalée.
 */
class StationNews internal constructor(file: StationOutagesFile, stops: List<TransitStop>, private val readAtEpoch: Long) {
    /** Un équipement et les quais de sa station. */
    private class Located(val outage: StationOutage, val stationName: String, val quays: Set<Int>, val lines: Set<String>)

    private val updatedEpoch = parsePassageEpoch(file.updated)

    /** Les ascenseurs d'abord : ce sont eux qui ferment une station à un fauteuil roulant. */
    private val located: List<Located> = run {
        val railStops = stops.filter { stop -> TransitStop.linesOf(stop.desserte).any { TransportMode.detectFromLine(it) in STATION_MODES } }
        file.outages.sortedBy { !it.isLift }.map { outage ->
            val quays = railStops.filter { it.id in outage.quays }
                .ifEmpty { railStops.filter { DirectionMatching.sameName(it.nom, outage.station) } }
            Located(
                outage, quays.firstOrNull()?.nom ?: outage.station,
                quays = quays.mapTo(HashSet()) { it.id }, lines = quays.flatMapTo(HashSet()) { TransitStop.linesOf(it.desserte) }
            )
        }
    }

    /** Vrai s'il est temps de la redemander. */
    internal fun isOutdated(nowEpoch: Long): Boolean = nowEpoch - readAtEpoch >= REFRESH_SECONDS

    fun atStop(stop: MergedStop, nowEpoch: Long): StopEquipment {
        val here = if (isKnown(nowEpoch)) located.filter { item -> stop.stops.any { it.id in item.quays } }.map { it.outage } else emptyList()
        val lifts = here.count { it.isLift }
        val counts = listOfNotNull(count(lifts, "ascenseur", "ascenseurs"), count(here.size - lifts, "escalier mécanique", "escaliers mécaniques"))
        return StopEquipment(
            title = if (counts.isEmpty()) null else "${counts.joinToString(" et ")} hors service",
            notices = here.map { notice(it, nowEpoch) },
            allClear = "Aucune panne d'ascenseur signalée par TCL".takeIf { lifts == 0 && stop.pmr && isUpToDate(nowEpoch) && stop.isUnderground }
        )
    }

    /** Les stations de cette ligne dont un ascenseur est indisponible. */
    fun liftsOn(line: String, nowEpoch: Long): List<StationLifts> {
        if (!isKnown(nowEpoch)) return emptyList()
        return located.filter { it.outage.isLift && line in it.lines }
            .groupBy({ it.stationName }) { notice(it.outage, nowEpoch) }
            .map { (station, notices) -> StationLifts(station, notices) }
            .sortedBy { DirectionMatching.normalize(it.station) }
    }

    private fun isKnown(nowEpoch: Long): Boolean = nowEpoch - readAtEpoch < KNOWN_SECONDS

    /** Rassurer demande plus que prévenir : il faut que TCL tienne sa liste à jour. */
    private fun isUpToDate(nowEpoch: Long): Boolean = isKnown(nowEpoch) && updatedEpoch != null && nowEpoch - updatedEpoch < UPDATED_SECONDS

    /** Le métro et le funiculaire : la plupart des arrêts de tram sont dans la rue, sans ascenseur dont parler. */
    private val MergedStop.isUnderground: Boolean
        get() = allLines.any { TransportMode.detectFromLine(it).run { this == TransportMode.METRO || this == TransportMode.FUNICULAR } }

    companion object {
        /** Le titre des ascenseurs indisponibles sur la page d'une ligne. */
        const val LINE_TITLE = "Ascenseurs hors service"

        private val STATION_MODES = setOf(TransportMode.METRO, TransportMode.FUNICULAR, TransportMode.TRAMWAY)
        private const val REFRESH_SECONDS = 5 * 60L

        /** Comme les alertes : sans nouvelle lecture depuis une heure, on n'en sait plus rien. */
        private const val KNOWN_SECONDS = 60 * 60L
        private const val UPDATED_SECONDS = 3 * 60 * 60L

        private fun count(number: Int, one: String, several: String): String? = when (number) {
            0 -> null
            1 -> "1 $one"
            else -> "$number $several"
        }

        private fun notice(outage: StationOutage, nowEpoch: Long): EquipmentNotice {
            val state = when {
                outage.cause.startsWith("Panne") -> "en panne"
                outage.cause.startsWith("Entretien") -> "en entretien"
                else -> "hors service"
            }
            return EquipmentNotice(
                isLift = outage.isLift,
                title = (if (outage.isLift) "Ascenseur " else "Escalier mécanique ") + state,
                place = sentence(outage.place),
                back = back(parsePassageEpoch(outage.end), nowEpoch),
                advice = sentence(outage.advice)
            )
        }

        /** Le texte de TCL, sans ses espaces en double et avec sa majuscule ; null s'il ne contient aucun mot. */
        private fun sentence(text: String): String? =
            text.trim().replace(Regex("\\s+"), " ").takeIf { words -> words.any { it.isLetter() } }?.replaceFirstChar { it.uppercase() }

        /** « Retour annoncé aujourd'hui à 14 h 30 », « Retour annoncé le 31 janvier 2027 ». */
        private fun back(end: Long?, nowEpoch: Long): String? {
            if (end == null) return "Aucune date de retour annoncée"
            if (end <= nowEpoch) return null
            val day = Instant.fromEpochSeconds(end).toLocalDateTime(LYON_TIME).date
            val today = Instant.fromEpochSeconds(nowEpoch).toLocalDateTime(LYON_TIME).date
            return "Retour annoncé " + when (day) {
                today -> "aujourd'hui à ${NetworkCuts.hour(end)}"
                today.plus(1, DateTimeUnit.DAY) -> "demain à ${NetworkCuts.hour(end)}"
                else -> "le ${NetworkCuts.dayMonth(day)}" + if (day.year == today.year) "" else " ${day.year}"
            }
        }
    }
}
