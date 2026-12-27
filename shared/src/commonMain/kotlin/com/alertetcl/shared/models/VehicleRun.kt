package com.alertetcl.shared.models

import kotlinx.datetime.LocalDate
import kotlin.math.abs

/**
 * La course que fait un véhicule, reconnue dans la fiche horaire de son sens à l'heure prévue de l'arrêt que TCL donne pour lui. Rien n'est
 * extrapolé depuis sa position : l'heure d'un arrêt est l'horaire prévu, corrigé du retard constaté à la dernière position transmise.
 */
internal class VehicleRun private constructor(
    vehicle: Vehicle,
    private val known: StopInfo,
    /** L'heure prévue du véhicule à l'arrêt que TCL donne (epoch, secondes). */
    private val aimedEpoch: Long,
    /** La place de cet arrêt dans la course. */
    private val at: TimetableCall,
    /** Tous les arrêts de la course, dans l'ordre. */
    val calls: List<TimetableCall>
) {
    /** L'arrêt que TCL donne est celui d'où part la course : le véhicule y attend, ou vient d'en partir. */
    val isAtStart: Boolean get() = at.position == 0

    /** Le rang du premier arrêt où le véhicule peut encore prendre quelqu'un. */
    val next: Int get() = known.nextFrom(at.position)

    /** Le rang de l'arrêt où il va : au départ, c'est le deuxième, même s'il peut encore y prendre quelqu'un. */
    val ahead: Int get() = next.coerceAtLeast(1)

    /** Garé au départ, un véhicule en avance ne part pas pour autant avant l'heure. */
    private val lateness: Int = if (isAtStart) vehicle.delay.coerceAtLeast(0) else vehicle.delay

    /** Quand le véhicule devrait être à cet arrêt (epoch, secondes). */
    fun arrivalAt(call: TimetableCall): Long = aimedEpoch + (call.minutes - at.minutes) * 60L + lateness

    companion object {
        /** Les courses de [timetable] qui passent à l'arrêt que TCL donne à l'heure prévue, à une minute près : la plus juste d'abord. */
        fun candidates(vehicle: Vehicle, known: StopInfo, timetable: LineTimetable, serviceDate: LocalDate): Sequence<VehicleRun> {
            val aimedEpoch = known.aimedTimeEpoch ?: return emptySequence()
            val aimedMinutes = TimetableTime.serviceMinutes(aimedEpoch * 1000)
            return timetable.departures(timetable.indexesOf(known), serviceDate)
                .filter { abs(it.minutes - aimedMinutes) <= 1 }
                .sortedBy { abs(it.minutes - aimedMinutes) }
                .asSequence()
                .mapNotNull { departure ->
                    val calls = timetable.calls(departure.tripIndex, departure.shiftMinutes)
                    val at = calls.firstOrNull { it.stopIndex == departure.stopIndex && it.minutes == departure.minutes }
                    at?.let { VehicleRun(vehicle, known, aimedEpoch, it, calls) }
                }
        }
    }
}

/** Les rangs, dans cette fiche, de l'arrêt que TCL donne pour un véhicule. */
internal fun LineTimetable.indexesOf(known: StopInfo): List<Int> = stops.indices.filter { stops[it].id == known.numericId }
