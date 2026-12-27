package com.alertetcl.shared.models

import kotlinx.datetime.LocalDate
import kotlin.math.abs

/** Un véhicule qui n'a pas encore atteint l'arrêt demandé, avec ce qu'on sait de son arrivée. */
data class ApproachingVehicle(
    val vehicle: Vehicle,
    /** Arrêts entre le dernier atteint et l'arrêt demandé (0 : l'arrêt demandé est le suivant). */
    val stopsBefore: Int,
    /** Le dernier arrêt atteint (nom de la fiche horaire), null s'il est inconnu. */
    val lastStopName: String?,
    /** Heure prévue de passage à l'arrêt pour la course identifiée (minutes de la journée de service), null sans course identifiée. */
    val scheduledMinutes: Int?,
    /**
     * Arrivée estimée (epoch, secondes) : l'horaire prévu de la course corrigé du retard constaté par TCL
     * à la dernière position transmise. Null quand la course n'a pas pu être identifiée.
     */
    val estimatedArrivalEpoch: Long?,
    /**
     * Encore au point de départ de sa course (bus garé au terminus) : il n'est pas parti, rien ne dit
     * encore à quelle heure il passera. [StopBoard] ne le rattache à aucun passage.
     */
    val waitingAtStart: Boolean = false
)

/**
 * Où est mon bus : croise les positions SIRI (un arrêt, son horaire prévu, le retard) avec la fiche horaire
 * d'un sens pour dire, à un arrêt, combien d'arrêts il reste à chaque véhicule qui y vient et quand il
 * devrait y arriver. L'arrêt donné est le dernier que le véhicule a atteint : on compte depuis le suivant, et
 * celui dont c'est l'arrêt demandé y est déjà passé. Pour d'autres, c'est celui où il va
 * ([StopInfo.isAhead]) : le dernier atteint est alors celui d'avant. Rien n'est extrapolé depuis la position
 * elle-même : l'estimation est l'horaire prévu de la course corrigé du retard constaté par TCL. [StopBoard]
 * ne la montre que rattachée à un passage annoncé.
 */
object StopApproach {
    /**
     * Un véhicule dont l'arrêt connu est prévu dans plus d'une heure n'est pas en route : sa course n'a
     * pas commencé (dépôt) ou ses horaires sont incohérents, comme ce bus à trois arrêts annoncé deux
     * heures plus tard.
     */
    const val KNOWN_STOP_HORIZON_SECONDS = 3600L

    /**
     * Véhicules de la ligne et du sens de [timetable] qui vont encore desservir l'arrêt ([stopIds] :
     * identifiants GeoServer de l'arrêt physique, [stopName] en secours), les plus proches d'abord. Celui
     * dont la course finit à l'arrêt n'en est pas : personne n'y monte.
     */
    fun approaching(
        vehicles: List<Vehicle>,
        timetable: LineTimetable,
        stopIds: List<Int>,
        stopName: String,
        nowEpochMs: Long,
        limit: Int = 3
    ): List<ApproachingVehicle> {
        val targets = timetable.stopIndexes(stopIds.toSet(), stopName).toSet()
        if (targets.isEmpty()) return emptyList()
        val serviceDate = TimetableTime.serviceDate(nowEpochMs)
        val nowSec = nowEpochMs / 1000
        val result = ArrayList<ApproachingVehicle>()
        for (vehicle in vehicles) {
            if (TimetableKeys.keyFor(vehicle.lineName) != timetable.key) continue
            if (vehicle.direction.isNotEmpty() && vehicle.direction != timetable.dir) continue
            if ((vehicle.knownStopTimeEpoch ?: nowSec) - nowSec > KNOWN_STOP_HORIZON_SECONDS) continue
            val known = vehicle.knownStop ?: continue
            val knownId = known.numericId ?: continue
            val knownIndexes = timetable.stops.indices.filter { timetable.stops[it].id == knownId }
            if (knownIndexes.isEmpty()) continue
            val approach = fromIdentifiedTrip(vehicle, known, knownIndexes, targets, timetable, serviceDate)
                ?: fromStopOrder(vehicle, known, knownIndexes, targets, timetable)
                ?: continue
            result.add(approach)
        }
        result.sortWith(compareBy({ it.stopsBefore }, { it.estimatedArrivalEpoch ?: Long.MAX_VALUE }))
        return result.take(limit)
    }

    /** Le rang du premier arrêt où le véhicule peut encore prendre quelqu'un, quand celui que donne TCL est au rang [known]. */
    private fun StopInfo.nextFrom(known: Int): Int = if (isAhead) known else known + 1

    /** Course reconnue par l'heure prévue à l'arrêt donné : nombre d'arrêts et estimation d'arrivée. */
    private fun fromIdentifiedTrip(
        vehicle: Vehicle,
        known: StopInfo,
        knownIndexes: List<Int>,
        targets: Set<Int>,
        timetable: LineTimetable,
        serviceDate: LocalDate
    ): ApproachingVehicle? {
        val aimedEpoch = known.aimedTimeEpoch ?: return null
        val aimedMinutes = TimetableTime.serviceMinutes(aimedEpoch * 1000)
        val candidates = timetable.departures(knownIndexes, serviceDate).filter { abs(it.minutes - aimedMinutes) <= 1 }
        for (departure in candidates) {
            val calls = timetable.calls(departure.tripIndex, departure.shiftMinutes)
            val call = calls.firstOrNull { it.stopIndex == departure.stopIndex && it.minutes == departure.minutes } ?: continue
            val next = known.nextFrom(call.position)
            val target = calls.drop(next).dropLast(1).firstOrNull { it.stopIndex in targets } ?: continue
            val eta = aimedEpoch + (target.minutes - call.minutes) * 60L + vehicle.delay
            return ApproachingVehicle(vehicle, target.position - next, calls.getOrNull(next - 1)?.stop?.name, target.minutes, eta, waitingAtStart = call.position == 0)
        }
        return null
    }

    /**
     * Course inconnue : on compte les arrêts sur l'ordre du sens (quais regroupés), sans heure. Seulement
     * quand toutes les courses passant par l'arrêt donné repartent ensuite de l'arrêt demandé : sur une
     * ligne à branches (121), un bus de l'autre branche n'y viendra pas.
     */
    private fun fromStopOrder(
        vehicle: Vehicle,
        known: StopInfo,
        knownIndexes: List<Int>,
        targets: Set<Int>,
        timetable: LineTimetable
    ): ApproachingVehicle? {
        val groups = timetable.stopGroups
        val knownGroup = groups.indexOfFirst { group -> group.stopIndexes.any { it in knownIndexes } }
        val targetGroup = groups.indexOfFirst { group -> group.stopIndexes.any { it in targets } }
        val next = known.nextFrom(knownGroup)
        if (knownGroup < 0 || targetGroup < next) return null
        val serving = timetable.patterns.filter { pattern -> pattern.any { it in knownIndexes } }
        val allReach = serving.all { pattern ->
            pattern.drop(known.nextFrom(pattern.indexOfFirst { it in knownIndexes })).dropLast(1).any { it in targets }
        }
        if (!allReach) return null
        // Celui d'avant dépend de la branche d'où vient le véhicule
        val lastName = if (known.isAhead) null else groups[knownGroup].name
        return ApproachingVehicle(vehicle, targetGroup - next, lastName, null, null, waitingAtStart = timetable.isDepartureOnly(knownIndexes))
    }
}
